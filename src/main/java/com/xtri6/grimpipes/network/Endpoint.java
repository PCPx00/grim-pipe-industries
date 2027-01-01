package com.xtri6.grimpipes.network;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.Config;
import com.xtri6.grimpipes.block.EndConfig;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.pipe.Distribution;
import com.xtri6.grimpipes.pipe.PipeTier;
import com.xtri6.grimpipes.pipe.ResourceKind;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * One pipe end touching a non-pipe block. Holds lazily-created capability caches for the block it
 * touches, round-robin cursors, idle backoff and per-tick budgets for things pushed into the pipe.
 */
public final class Endpoint {
    /** Longest wait, in ticks, before an idle end checks for fluid, energy or chemicals again. */
    private static final int FAST_RETRY = 5;
    private static final int KINDS = ResourceKind.values().length;

    private final PipeNetwork network;
    private final PipeBlockEntity pipe;
    private final int type;
    private final Direction side;
    private final BlockPos target;
    private final boolean input;

    private BlockCapabilityCache<IItemHandler, Direction> itemCache;
    private BlockCapabilityCache<IFluidHandler, Direction> fluidCache;
    private BlockCapabilityCache<IEnergyStorage, Direction> energyCache;
    /** Owned by the chemical bridge (a Mekanism capability cache when Mekanism is installed). */
    public Object chemicalCache;

    private Guarded.Items safeItems;
    private Guarded.Fluids safeFluids;
    private Guarded.Energy safeEnergy;
    private long faultUntil = Long.MIN_VALUE;
    private static final java.util.Set<String> FAULTS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** The touched block threw an error: leave it alone for ten seconds, and say so in the log once per kind of block. */
    public void fault(Throwable e) {
        faultUntil = level().getGameTime() + 200;
        String block = String.valueOf(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level().getBlockState(target).getBlock()));
        if (FAULTS.add(block)) {
            com.xtri6.grimpipes.GrimPipes.LOGGER.error("{} at {} failed while a pipe was using it. Skipping it for 10 seconds at a time.", block, target.toShortString(), e);
        }
    }

    int cursor;
    int slotCursor;
    /** Outputs ordered by priority, then by pipe distance from this end (built on first use). */
    private Endpoint[] nearest;
    private int nearestVersion = -1;
    /** Amount moved in the current second and in the one before it, per resource kind (for the network screen). */
    private final long[] rateSecond = new long[KINDS];
    private final long[] rateNow = new long[KINDS];
    private final long[] rateLast = new long[KINDS];
    private final long[] nextRun = new long[KINDS];
    private final int[] backoff = new int[KINDS];
    private final long[] budgetWindow = new long[KINDS];
    private final long[] budgetUsed = new long[KINDS];

    Endpoint(PipeNetwork network, PipeBlockEntity pipe, int type, Direction side, boolean input) {
        this.network = network;
        this.pipe = pipe;
        this.type = type;
        this.side = side;
        this.target = pipe.getBlockPos().relative(side);
        this.input = input;
        for (int i = 0; i < KINDS; i++) {
            budgetWindow[i] = -1;
        }
    }

    public PipeNetwork network() {
        return network;
    }

    public PipeBlockEntity pipe() {
        return pipe;
    }

    public int type() {
        return type;
    }

    /** Direction from the pipe to the block it touches. */
    public Direction side() {
        return side;
    }

    public BlockPos target() {
        return target;
    }

    /** Whether both ends touch the same block (linked networks can reach into other dimensions). */
    public boolean sameTarget(Endpoint other) {
        return target.equals(other.target) && level() == other.level();
    }

    /** Input ends: how many of each item (or buckets of each fluid) must stay in the source. */
    public int reserve() {
        EndConfig cfg = config();
        return cfg == null ? 0 : cfg.reserve();
    }

    // ---- What moved lately ----

    /** Counts something that just moved through this end. */
    public void record(ResourceKind kind, long amount) {
        if (amount <= 0) {
            return;
        }
        long time = level().getGameTime();
        network.markMoved(time);
        int k = kind.ordinal();
        roll(k, time / 20);
        rateNow[k] += amount;
        if (input && kind == ResourceKind.ITEM) {
            network.credit(pipe.owner(), amount);
        }
    }

    private void roll(int k, long second) {
        if (rateSecond[k] != second) {
            rateLast[k] = rateSecond[k] == second - 1 ? rateNow[k] : 0;
            rateNow[k] = 0;
            rateSecond[k] = second;
        }
    }

    /** Amount moved during the last full second. */
    public long rate(ResourceKind kind) {
        int k = kind.ordinal();
        roll(k, level().getGameTime() / 20);
        return rateLast[k];
    }

    public boolean isInput() {
        return input;
    }

    /** Tier of this end's own speed card (Hollow without one). */
    public PipeTier tier() {
        return pipe.endTier(type, side);
    }

    /** Input ends: whether redstone currently lets this end run. */
    public boolean active() {
        EndConfig cfg = config();
        return cfg == null || cfg.redstone().allows(pipe.isPowered());
    }

    /** Output ends: higher priority is filled first. */
    public int priority() {
        EndConfig cfg = config();
        return cfg == null ? 0 : cfg.priority();
    }

    /** Output ends: whether this end's filter takes the item. */
    public boolean accepts(net.minecraft.world.item.ItemStack stack) {
        EndConfig cfg = config();
        return cfg == null || cfg.accepts(stack);
    }

    /**
     * Output ends with a stock limit: how many more of this item the target may get before it holds the limit.
     * Without a limit, the whole stack.
     */
    public int itemRoom(net.neoforged.neoforge.items.IItemHandler to, net.minecraft.world.item.ItemStack stack) {
        EndConfig cfg = config();
        if (cfg == null || cfg.stock() == 0) {
            return stack.getCount();
        }
        long have = 0;
        for (int s = 0; s < to.getSlots(); s++) {
            net.minecraft.world.item.ItemStack in = to.getStackInSlot(s);
            if (net.minecraft.world.item.ItemStack.isSameItemSameComponents(in, stack)) {
                have += in.getCount();
            }
        }
        return (int) Math.max(0, Math.min(stack.getCount(), cfg.stock() - have));
    }

    /** Same as {@link #itemRoom} for fluids; the limit counts buckets (1000 mB). */
    public int fluidRoom(net.neoforged.neoforge.fluids.capability.IFluidHandler to, net.neoforged.neoforge.fluids.FluidStack fluid) {
        EndConfig cfg = config();
        if (cfg == null || cfg.stock() == 0) {
            return fluid.getAmount();
        }
        long have = 0;
        for (int t = 0; t < to.getTanks(); t++) {
            net.neoforged.neoforge.fluids.FluidStack in = to.getFluidInTank(t);
            if (net.neoforged.neoforge.fluids.FluidStack.isSameFluidSameComponents(in, fluid)) {
                have += in.getAmount();
            }
        }
        return (int) Math.max(0, Math.min(fluid.getAmount(), cfg.stock() * 1000L - have));
    }

    /** Output ends: whether this end's filter takes the fluid. */
    public boolean accepts(net.neoforged.neoforge.fluids.FluidStack fluid) {
        EndConfig cfg = config();
        return cfg == null || cfg.accepts(fluid);
    }

    /** Input ends: how pulled things are spread over outputs with the same priority. */
    public Distribution distribution() {
        EndConfig cfg = config();
        return cfg == null ? Distribution.ROUND_ROBIN : cfg.distribution();
    }

    /** The i-th output to try for something this end pulled, honoring priority and distribution. */
    public Endpoint dest(int i) {
        if (distribution() == Distribution.NEAREST) {
            return nearest()[i];
        }
        return network.outputAt(cursor, i);
    }

    /** Output {@code i} of priority group {@code g}, in this end's distribution order. */
    public Endpoint groupDest(int g, int i) {
        if (distribution() == Distribution.NEAREST) {
            return nearest()[network.groupStart(g) + i];
        }
        return network.groupOutput(g, cursor, i);
    }

    /** Moves on to the next output after an operation. */
    public void advance() {
        switch (distribution()) {
            case ROUND_ROBIN -> cursor++;
            case RANDOM -> cursor = java.util.concurrent.ThreadLocalRandom.current().nextInt(1 << 20);
            case NEAREST -> {
            }
        }
    }

    private Endpoint[] nearest() {
        if (nearest == null || nearestVersion != network.outputsVersion()) {
            nearestVersion = network.outputsVersion();
            it.unimi.dsi.fastutil.longs.Long2IntMap dist = network.distancesFrom(pipe);
            Endpoint[] arr = network.outputs().toArray(new Endpoint[0]);
            // Stable sort keeps the priority-group order the network already sorted by.
            java.util.Arrays.sort(arr, (a, b) -> {
                int p = Integer.compare(b.priority(), a.priority());
                if (p != 0) {
                    return p;
                }
                return Integer.compare(distanceTo(a, dist), distanceTo(b, dist));
            });
            nearest = arr;
        }
        return nearest;
    }

    /** Ends in another dimension always count as the furthest away. */
    private int distanceTo(Endpoint other, it.unimi.dsi.fastutil.longs.Long2IntMap dist) {
        return other.network != network ? Integer.MAX_VALUE
                : dist.getOrDefault(other.pipe.getBlockPos().asLong(), Integer.MAX_VALUE - 1);
    }

    /** This end's filter and card, or null if never configured (pulls everything). */
    @Nullable
    public EndConfig config() {
        return pipe.endConfigOrNull(type, side);
    }

    // ---- Machines that push ----
    // They ask "how much would fit?" first and may treat the answer as settled, so it has to hold up: whatever was
    // promised is accepted, and what the outputs then won't take stays in the pipe's hands for the next tick.

    /** Most we promise, learned from outputs that took less than they said. Grows again while they keep up. */
    private final long[] trust = new long[KINDS];
    private final long[] promiseTime = new long[KINDS];
    private final long[] promise = new long[KINDS];

    /** One kind of resource, as {@link #push} sees it. */
    public interface Goods {
        long held();

        void setHeld(long amount);

        /** How much of this amount the outputs say they would take this tick. */
        long room(long amount);

        /** Delivers up to this amount; returns how much went. */
        long route(long amount);
    }

    /** Takes up to {@code allowed} from a pushing machine; returns how much was (or would be) accepted. */
    public long push(ResourceKind kind, long allowed, boolean simulate, Goods goods) {
        int k = kind.ordinal();
        if (allowed <= 0 || !network.enter(kind)) {
            return 0; // or it's our own stuff coming back round through a relay
        }
        try {
            long time = level().getGameTime() + 1; // 0 means never
            long held = goods.held();
            if (simulate) {
                long fits = goods.room(held + allowed);
                if (trust[k] > 0) {
                    fits = Math.min(fits, kind == ResourceKind.FLUID ? buckets(trust[k]) : trust[k]);
                }
                fits -= held;
                if (kind == ResourceKind.FLUID && held % BUCKET != 0) {
                    fits = Math.max(fits, BUCKET - held % BUCKET); // some tanks only take whole buckets
                }
                fits = Math.max(0, Math.min(allowed, fits));
                promiseTime[k] = time;
                promise[k] = fits;
                return fits;
            }
            long promised = promiseTime[k] == time ? Math.min(allowed, promise[k]) : 0;
            long went = goods.route(held + (promised > 0 ? promised : allowed));
            // Without a promise to keep, only what really went is accepted.
            long accepted = promised > 0 ? promised : Math.max(0, went - held);
            long left = held + accepted - went;
            goods.setHeld(left);
            if (kind == ResourceKind.FLUID) {
                heldWasPushed = left > 0;
            }
            if (left > 0) {
                nextRun[k] = 0;
                backoff[k] = 0;
            }
            promise[k] -= promised;
            if (left > 0 && !(kind == ResourceKind.FLUID && left < BUCKET)) { // part of a bucket left over is no surprise
                trust[k] = Math.max(BUCKET, went);
            } else if (trust[k] > 0 && went >= trust[k]) {
                trust[k] = trust[k] > Long.MAX_VALUE / 4 ? 0 : trust[k] * 2;
            }
            return accepted;
        } finally {
            network.leave(kind);
        }
    }

    /** What this end took and couldn't deliver, or null. */
    @Nullable
    public com.xtri6.grimpipes.block.HeldGoods held() {
        return pipe.held(type, side);
    }

    public boolean holds(ResourceKind kind) {
        var held = held();
        return held != null && held.has(kind);
    }

    /** Same, made if there is none yet. Call {@link #heldChanged} after changing it. */
    public com.xtri6.grimpipes.block.HeldGoods hold() {
        return pipe.holdAt(type, side);
    }

    public void heldChanged() {
        pipe.heldChanged(type, side);
    }

    /** Power this end took but couldn't deliver or hand back. */
    int heldEnergy() {
        return pipe.heldEnergy(type, side);
    }

    void holdEnergy(int amount) {
        pipe.holdEnergy(type, side, amount);
    }

    public ServerLevel level() {
        return network.level();
    }

    /** Whether the touched block can be used right now: loaded, and not skipped after an error. */
    public boolean targetLoaded() {
        return level().getGameTime() >= faultUntil && level().isLoaded(target);
    }

    // ---- Capabilities of the touched block ----

    @Nullable
    public IItemHandler items() {
        if (!targetLoaded()) {
            return null;
        }
        if (itemCache == null) {
            itemCache = BlockCapabilityCache.create(Capabilities.ItemHandler.BLOCK, level(), target, side.getOpposite());
        }
        IItemHandler now = itemCache.getCapability();
        if (now == null) {
            return null;
        }
        if (safeItems == null || safeItems.in != now) {
            safeItems = new Guarded.Items(now, this);
        }
        return safeItems;
    }

    @Nullable
    public IFluidHandler fluids() {
        if (!targetLoaded()) {
            return null;
        }
        if (fluidCache == null) {
            fluidCache = BlockCapabilityCache.create(Capabilities.FluidHandler.BLOCK, level(), target, side.getOpposite());
        }
        IFluidHandler now = fluidCache.getCapability();
        if (now == null) {
            return null;
        }
        if (safeFluids == null || safeFluids.in != now) {
            safeFluids = new Guarded.Fluids(now, this);
        }
        return safeFluids;
    }

    @Nullable
    public IEnergyStorage energy() {
        if (!targetLoaded()) {
            return null;
        }
        if (energyCache == null) {
            energyCache = BlockCapabilityCache.create(Capabilities.EnergyStorage.BLOCK, level(), target, side.getOpposite());
        }
        IEnergyStorage now = energyCache.getCapability();
        if (now == null) {
            return null;
        }
        if (safeEnergy == null || safeEnergy.in != now) {
            safeEnergy = new Guarded.Energy(now, this);
        }
        return safeEnergy;
    }

    // ---- Scheduling with idle backoff ----

    boolean ready(ResourceKind kind, long time) {
        return time >= nextRun[kind.ordinal()];
    }

    void finish(ResourceKind kind, long time, long moved, int interval) {
        int k = kind.ordinal();
        if (moved > 0) {
            if (kind != ResourceKind.FLUID || moved > 1) {
                record(kind, moved);
            }
            backoff[k] = 0;
            nextRun[k] = time + interval;
        } else {
            // Checking an empty tank or battery is cheap, so those look again sooner than inventories do.
            int cap = kind == ResourceKind.ITEM ? Config.IDLE_BACKOFF_MAX.get() : Math.min(FAST_RETRY, Config.IDLE_BACKOFF_MAX.get());
            int max = Math.max(interval, cap);
            // While something is still in hand, keep trying every time.
            backoff[k] = backoff[k] == 0 || holds(kind) ? interval : Math.min(max, backoff[k] * 2);
            nextRun[k] = time + backoff[k];
        }
    }

    /** Wakes this end up immediately (its card or filter just changed). */
    public void wake() {
        java.util.Arrays.fill(nextRun, 0);
        java.util.Arrays.fill(backoff, 0);
    }

    // ---- Budgets for things pushed into the pipe ----

    /** How much more of {@code kind} may be pushed in during the current window. */
    long budgetLeft(ResourceKind kind, long time, int windowTicks, long perWindow) {
        int k = kind.ordinal();
        long window = time / Math.max(1, windowTicks);
        if (budgetWindow[k] != window) {
            // Anything over the limit (a whole bucket through a slow end) is worked off first.
            long passed = budgetWindow[k] < 0 ? Long.MAX_VALUE / perWindow : window - budgetWindow[k];
            budgetUsed[k] = passed < 0 || passed >= budgetUsed[k] / perWindow + 1 ? 0 : budgetUsed[k] - passed * perWindow;
            budgetWindow[k] = window;
        }
        long left = Math.max(0, perWindow - budgetUsed[k]);
        return kind == ResourceKind.FLUID && left > 0 ? buckets(left) : left;
    }

    /** Many tanks only deal in whole buckets, so an end may always move one and then wait until it has earned it. */
    static final int BUCKET = 1000;

    private static long buckets(long amount) {
        return amount > Long.MAX_VALUE / 2 ? amount : (amount + BUCKET - 1) / BUCKET * BUCKET;
    }

    /** What this end holds came from a machine that pushed it in. */
    boolean heldWasPushed;
    /** Fluid pulled ahead of this end's rate. */
    long fluidDebt;

    void spend(ResourceKind kind, long amount) {
        budgetUsed[kind.ordinal()] += amount;
        record(kind, amount);
    }
}
