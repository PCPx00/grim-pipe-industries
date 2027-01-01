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

    /** What the outputs really took in a tick when they last fell short of our promise, and how long to go by that. */
    int provenRate;
    long provenUntil;
    private long promiseTime = -1;
    private int promise;

    void promise(long time, int amount) {
        promiseTime = time;
        promise = amount;
    }

    int promised(long time) {
        return promiseTime == time ? promise : 0;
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

    public boolean targetLoaded() {
        return level().isLoaded(target);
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
        return itemCache.getCapability();
    }

    @Nullable
    public IFluidHandler fluids() {
        if (!targetLoaded()) {
            return null;
        }
        if (fluidCache == null) {
            fluidCache = BlockCapabilityCache.create(Capabilities.FluidHandler.BLOCK, level(), target, side.getOpposite());
        }
        return fluidCache.getCapability();
    }

    @Nullable
    public IEnergyStorage energy() {
        if (!targetLoaded()) {
            return null;
        }
        if (energyCache == null) {
            energyCache = BlockCapabilityCache.create(Capabilities.EnergyStorage.BLOCK, level(), target, side.getOpposite());
        }
        return energyCache.getCapability();
    }

    // ---- Scheduling with idle backoff ----

    boolean ready(ResourceKind kind, long time) {
        return time >= nextRun[kind.ordinal()];
    }

    void finish(ResourceKind kind, long time, long moved, int interval) {
        int k = kind.ordinal();
        if (moved > 0) {
            record(kind, moved);
            backoff[k] = 0;
            nextRun[k] = time + interval;
        } else {
            // Checking an empty tank or battery is cheap, so those look again sooner than inventories do.
            int cap = kind == ResourceKind.ITEM ? Config.IDLE_BACKOFF_MAX.get() : Math.min(FAST_RETRY, Config.IDLE_BACKOFF_MAX.get());
            int max = Math.max(interval, cap);
            backoff[k] = backoff[k] == 0 ? interval : Math.min(max, backoff[k] * 2);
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
            budgetWindow[k] = window;
            budgetUsed[k] = 0;
        }
        return Math.max(0, perWindow - budgetUsed[k]);
    }

    void spend(ResourceKind kind, long amount) {
        budgetUsed[kind.ordinal()] += amount;
        record(kind, amount);
    }
}
