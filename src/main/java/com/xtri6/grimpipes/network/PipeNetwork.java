package com.xtri6.grimpipes.network;

import java.util.ArrayList;
import java.util.List;

import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.compat.Chemicals;
import com.xtri6.grimpipes.pipe.PipeType;
import com.xtri6.grimpipes.pipe.ResourceKind;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.server.level.ServerLevel;

/** One connected run of a single strand type, with its cached ends. */
public final class PipeNetwork {
    private final NetworkManager manager;
    private final PipeType type;
    private final LongOpenHashSet members = new LongOpenHashSet();
    private final List<Endpoint> inputs = new ArrayList<>();
    private final List<Endpoint> ownOutputs = new ArrayList<>();
    /** Everything this network can send to: its own outputs, plus those reached through links into other dimensions. */
    private List<Endpoint> outputs = List.of();
    private boolean destroyed;

    /** Round-robin cursors for things pushed into the network (per resource kind). */
    final int[] pushCursor = new int[ResourceKind.values().length];

    PipeNetwork(NetworkManager manager, PipeType type) {
        this.manager = manager;
        this.type = type;
    }

    public PipeType type() {
        return type;
    }

    public ServerLevel level() {
        return manager.level();
    }

    public LongOpenHashSet members() {
        return members;
    }

    public List<Endpoint> inputs() {
        return inputs;
    }

    public List<Endpoint> outputs() {
        return outputs;
    }

    /** Outputs on this side only, without those reached through a link into another dimension. */
    public List<Endpoint> ownOutputs() {
        return ownOutputs;
    }

    public boolean isDestroyed() {
        return destroyed;
    }

    void destroy() {
        destroyed = true;
    }

    // ---- Flow animation state ----

    /** Last game time anything moved through this network. */
    long lastMoved = Long.MIN_VALUE / 2;
    /** Whether the pipes currently show the flow animation. */
    boolean shownFlow;

    void markMoved(long time) {
        lastMoved = time;
    }

    /** Pipe distance (in blocks) from one pipe to every pipe of this network. */
    public it.unimi.dsi.fastutil.longs.Long2IntMap distancesFrom(com.xtri6.grimpipes.block.PipeBlockEntity pipe) {
        return manager.distances(this, pipe);
    }

    /** Output priority groups: start index and size in {@link #outputs()}, highest priority first. */
    private int[] groupStart = new int[0];
    private int[] groupSize = new int[0];

    void addEndpoint(Endpoint e) {
        (e.isInput() ? inputs : ownOutputs).add(e);
    }

    /** Sorts outputs by priority (highest first) once the network is built. */
    void finish() {
        setOutputs(new ArrayList<>(ownOutputs));
    }

    private void setOutputs(List<Endpoint> list) {
        list.sort((a, b) -> Integer.compare(b.priority(), a.priority()));
        List<Integer> starts = new ArrayList<>();
        List<Integer> sizes = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            if (i == 0 || list.get(i).priority() != list.get(i - 1).priority()) {
                starts.add(i);
                sizes.add(0);
            }
            sizes.set(sizes.size() - 1, sizes.get(sizes.size() - 1) + 1);
        }
        outputs = list;
        groupStart = starts.stream().mapToInt(Integer::intValue).toArray();
        groupSize = sizes.stream().mapToInt(Integer::intValue).toArray();
        outputsVersion++;
    }

    // ---- Links into other dimensions ----

    /** Pipes of this network whose Abyssal Soul Link leads into another dimension. */
    private final List<PipeBlockEntity> gates = new ArrayList<>();
    private int linkedAt = -1;
    private int outputsVersion;
    /** Part of this line lies in chunks that aren't loaded. */
    boolean cutOff;

    void addGate(PipeBlockEntity pipe) {
        gates.add(pipe);
    }

    public int outputsVersion() {
        return outputsVersion;
    }

    /** This network plus every network it reaches through links into other dimensions (just this one without any). */
    public List<PipeNetwork> linked() {
        if (gates.isEmpty()) {
            return List.of(this);
        }
        java.util.LinkedHashSet<PipeNetwork> seen = new java.util.LinkedHashSet<>();
        java.util.ArrayDeque<PipeNetwork> queue = new java.util.ArrayDeque<>();
        seen.add(this);
        queue.add(this);
        while (!queue.isEmpty()) {
            PipeNetwork net = queue.poll();
            for (PipeBlockEntity gate : net.gates) {
                PipeNetwork other = NetworkManager.acrossGate(gate, type);
                if (other != null && seen.add(other)) {
                    queue.add(other);
                }
            }
        }
        return new ArrayList<>(seen);
    }

    /** Whether some of the line can't be reached right now because its chunks aren't loaded. */
    public boolean isCutOff() {
        for (PipeNetwork net : linked()) {
            if (net.cutOff) {
                return true;
            }
            for (PipeBlockEntity gate : net.gates) {
                if (NetworkManager.acrossGate(gate, type) == null) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Called before each round of work, never in the middle of one. Networks without a link into another dimension
     * return at once; linked ones collect the other side's outputs again when any network anywhere was rebuilt.
     */
    public void refreshOutputs() {
        if (gates.isEmpty() || linkedAt == NetworkManager.topology()) {
            return;
        }
        linkedAt = NetworkManager.topology();
        List<Endpoint> all = new ArrayList<>();
        for (PipeNetwork net : linked()) {
            all.addAll(net.ownOutputs);
        }
        setOutputs(all);
    }

    void credit(@org.jetbrains.annotations.Nullable java.util.UUID owner, long items) {
        manager.credit(owner, items);
    }

    void tick(long time) {
        if (inputs.isEmpty()) {
            return; // nothing pulls on this network: zero work
        }
        refreshOutputs();
        for (Endpoint src : inputs) {
            if (destroyed) {
                return;
            }
            if (!src.active()) {
                continue; // held off by redstone
            }
            for (ResourceKind kind : type.kinds()) {
                if (!src.ready(kind, time)) {
                    continue;
                }
                long rate = switch (kind) {
                    case ITEM -> src.tier().itemsPerOperation();
                    case FLUID -> src.tier().fluidPerTick();
                    case ENERGY -> src.tier().energyPerTick();
                    case CHEMICAL -> src.tier().chemicalPerTick();
                };
                int interval = kind == ResourceKind.ITEM ? src.tier().itemInterval() : 1;
                if (!enter(kind)) {
                    continue;
                }
                long moved = 0;
                try {
                    moved = kind == ResourceKind.FLUID ? fillFluid(src, rate) : fill(src, kind, rate);
                } catch (RuntimeException | LinkageError | StackOverflowError e) {
                    src.fault(e); // a broken machine must not take the server down with it
                } finally {
                    leave(kind);
                }
                src.finish(kind, time, moved, interval);
            }
        }
    }

    // ---- Pipes feeding pipes ----

    /** Kinds this network is moving at this moment. A relay that hands things straight back would go round forever. */
    private int busy;

    public boolean enter(ResourceKind kind) {
        int bit = 1 << kind.ordinal();
        if ((busy & bit) != 0) {
            return false;
        }
        busy |= bit;
        return true;
    }

    public void leave(ResourceKind kind) {
        busy &= ~(1 << kind.ordinal());
    }

    /** Answer of a pull that got something ready but delivered nothing yet. */
    static final int PROGRESS = -1;
    /** Most times one end asks again in a tick. */
    public static final int MAX_ROUNDS = 4096;
    /** Repeats every end may always do, even when the level's share for this tick is used up. */
    private static final int FREE_ROUNDS = 16;

    /** Whether an end may ask its machines once more this tick. */
    public boolean mayRepeat(int round) {
        return round < FREE_ROUNDS || (round < MAX_ROUNDS && manager.takeRound());
    }

    /**
     * Many machines only hand out or take a set amount each time they are asked (a stack, a bucket, 10k FE), so this
     * keeps asking until the end's rate is used up or nothing moves anymore.
     */
    private long fill(Endpoint src, ResourceKind kind, long rate) {
        long moved = 0;
        int misses = 0;
        for (int round = 0; moved < rate && !destroyed && mayRepeat(round); round++) {
            long m = pull(src, kind, rate - moved);
            if (m > 0) {
                moved += m;
            } else if (m != PROGRESS && (moved == 0 || ++misses > 1)) {
                break; // nothing left, or nobody takes more
            }
        }
        if (src.holds(kind)) {
            switch (kind) {
                case ITEM -> ItemTransport.giveBack(src);
                case FLUID -> FluidTransport.giveBack(src);
                case ENERGY -> EnergyTransport.giveBack(src);
                case CHEMICAL -> Chemicals.bridge().giveBack(src);
            }
        }
        return moved;
    }

    private long pull(Endpoint src, ResourceKind kind, long amount) {
        return switch (kind) {
            case ITEM -> ItemTransport.pull(this, src, (int) Math.min(Integer.MAX_VALUE, amount));
            case FLUID -> FluidTransport.pull(this, src, amount);
            case ENERGY -> EnergyTransport.pull(this, src, amount);
            case CHEMICAL -> Chemicals.bridge() == null ? 0 : Chemicals.bridge().pull(this, src, amount);
        };
    }

    /** Fluids may run up to a bucket ahead, for tanks that only deal in whole buckets; later ticks make up for it. */
    private long fillFluid(Endpoint src, long rate) {
        if (src.heldWasPushed) {
            // Counted against the rate when it was pushed in, so it goes out on the house.
            long out = 0;
            for (int round = 0; src.holds(ResourceKind.FLUID) && mayRepeat(round); round++) {
                long m = pull(src, ResourceKind.FLUID, rate); // only ever hands out what's held
                if (m <= 0) {
                    break;
                }
                out += m;
            }
            src.heldWasPushed = src.holds(ResourceKind.FLUID);
            return out;
        }
        long budget = rate - src.fluidDebt;
        if (budget <= 0) {
            src.fluidDebt -= rate;
            return 1; // not idle, just paying back
        }
        long moved = fill(src, ResourceKind.FLUID, budget);
        long left = budget - moved;
        if (left > 0 && left < Endpoint.BUCKET && !destroyed) {
            moved += fill(src, ResourceKind.FLUID, Endpoint.BUCKET);
        }
        src.fluidDebt = Math.max(0, moved - budget);
        return moved;
    }

    public int groupCount() {
        return groupSize.length;
    }

    public int groupStart(int g) {
        return groupStart[g];
    }

    public int groupSize(int g) {
        return groupSize[g];
    }

    /** Output {@code i} of priority group {@code g}, rotated by {@code cursor}. */
    public Endpoint groupOutput(int g, int cursor, int i) {
        return outputs.get(groupStart[g] + Math.floorMod(cursor + i, groupSize[g]));
    }

    /**
     * The i-th destination to try: highest priority group first, and round-robin (starting at
     * {@code cursor}) among outputs that share a priority. Used by every transport.
     */
    public Endpoint outputAt(int cursor, int i) {
        for (int g = 0; g < groupSize.length; g++) {
            int size = groupSize[g];
            if (i < size) {
                return outputs.get(groupStart[g] + Math.floorMod(cursor + i, size));
            }
            i -= size;
        }
        return outputs.get(Math.floorMod(cursor + i, outputs.size()));
    }
}
