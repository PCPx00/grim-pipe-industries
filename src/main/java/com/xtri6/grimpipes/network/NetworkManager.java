package com.xtri6.grimpipes.network;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.pipe.PipeKey;
import com.xtri6.grimpipes.pipe.PipeType;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Owns every pipe network in one level and is the only thing that ticks.
 *
 * <p>Why it stays lag-free:</p>
 * <ul>
 *     <li>Pipe blocks never tick. Work scales with the number of pipe <em>ends</em>, not pipe blocks.</li>
 *     <li>Networks are built once and cached. A change only tears down the networks it touches, and they
 *         are rebuilt lazily on the next tick, all edits in that tick batched together.</li>
 *     <li>Neighbor capabilities are cached with NeoForge's {@code BlockCapabilityCache}.</li>
 *     <li>Idle ends back off (see {@code performance.idleBackoffMaxTicks}).</li>
 *     <li>Nothing here ever loads a chunk.</li>
 * </ul>
 */
public final class NetworkManager {
    private static final Map<ServerLevel, NetworkManager> MANAGERS = Collections.synchronizedMap(new IdentityHashMap<>());

    private final ServerLevel level;
    private final Long2ObjectOpenHashMap<PipeNetwork[]> byPos = new Long2ObjectOpenHashMap<>();
    private final Set<PipeNetwork> networks = Collections.newSetFromMap(new IdentityHashMap<>());
    private final LongOpenHashSet refreshQueue = new LongOpenHashSet();
    private final LongOpenHashSet rebuildQueue = new LongOpenHashSet();
    private boolean ticking;

    private NetworkManager(ServerLevel level) {
        this.level = level;
    }

    public static NetworkManager get(ServerLevel level) {
        return MANAGERS.computeIfAbsent(level, NetworkManager::new);
    }

    @Nullable
    public static NetworkManager getIfPresent(ServerLevel level) {
        return MANAGERS.get(level);
    }

    public static void remove(ServerLevel level) {
        NetworkManager m = MANAGERS.remove(level);
        if (m != null) {
            m.networks.forEach(PipeNetwork::destroy);
        }
    }

    public static void clearAll() {
        synchronized (MANAGERS) {
            MANAGERS.values().forEach(m -> m.networks.forEach(PipeNetwork::destroy));
            MANAGERS.clear();
        }
    }

    public ServerLevel level() {
        return level;
    }

    /** Goes up whenever any network in any dimension is built or torn down, so linked networks know to look again. */
    private static int topology;

    static int topology() {
        return topology;
    }

    /** The network on the other side of a pipe's link into another dimension, or null while it isn't loaded. */
    @Nullable
    static PipeNetwork acrossGate(PipeBlockEntity gate, PipeType type) {
        if (gate.isRemoved() || !(gate.getLevel() instanceof ServerLevel here)) {
            return null;
        }
        GlobalPos link = gate.link();
        if (link == null || !com.xtri6.grimpipes.Config.CROSS_DIMENSION_LINKS.get()) {
            return null;
        }
        ServerLevel there = here.getServer().getLevel(link.dimension());
        NetworkManager other = there == null ? null : getIfPresent(there);
        PipeBlockEntity partner = other == null ? null : other.pipeAt(link.pos());
        if (partner == null || !GlobalPos.of(here.dimension(), gate.getBlockPos()).equals(partner.link())) {
            return null;
        }
        return other.networkAt(link.pos(), type.ordinal());
    }

    // ---- Who moved how much (for advancements) ----

    private final java.util.Map<java.util.UUID, Long> moved = new java.util.HashMap<>();

    void credit(@Nullable java.util.UUID owner, long items) {
        if (owner != null) {
            moved.merge(owner, items, Long::sum);
        }
    }

    // ---- Change notifications ----

    /** A pipe just loaded: re-check its neighbors next tick, then (re)join a network. */
    public void queueRefresh(BlockPos pos) {
        refreshQueue.add(pos.asLong());
        rebuildQueue.add(pos.asLong());
    }

    /** Something about this pipe changed: drop every network it was part of, rebuild next tick. */
    public void invalidate(BlockPos pos) {
        long p = pos.asLong();
        PipeNetwork[] nets = byPos.get(p);
        if (nets != null) {
            for (PipeNetwork n : nets) {
                if (n != null) {
                    destroy(n);
                }
            }
        }
        rebuildQueue.add(p);
        for (Direction d : Direction.values()) {
            rebuildQueue.add(BlockPos.offset(p, d));
        }
    }

    private void destroy(PipeNetwork net) {
        if (net.isDestroyed()) {
            return;
        }
        net.destroy();
        topology++;
        networks.remove(net);
        int t = net.type().ordinal();
        LongIterator it = net.members().iterator();
        while (it.hasNext()) {
            long m = it.nextLong();
            PipeNetwork[] arr = byPos.get(m);
            if (arr != null && arr[t] == net) {
                arr[t] = null;
                if (isEmpty(arr)) {
                    byPos.remove(m);
                }
            }
            rebuildQueue.add(m);
        }
    }

    private static boolean isEmpty(PipeNetwork[] arr) {
        for (PipeNetwork n : arr) {
            if (n != null) {
                return false;
            }
        }
        return true;
    }

    @Nullable
    public PipeNetwork networkAt(BlockPos pos, int type) {
        PipeNetwork[] arr = byPos.get(pos.asLong());
        return arr == null ? null : arr[type];
    }

    // ---- Tick ----

    /** Total time spent in pipe logic for this level, for the debug/performance check. */
    private long profiledNanos;
    private long profiledTicks;

    public long averageTickNanos() {
        return profiledTicks == 0 ? 0 : profiledNanos / profiledTicks;
    }

    public void resetProfile() {
        profiledNanos = 0;
        profiledTicks = 0;
    }

    public void tick() {
        if (ticking) {
            return;
        }
        ticking = true;
        long start = System.nanoTime();
        try {
            processQueues();
            long time = level.getGameTime();
            if (time % 20 == 0) {
                updateFlow(time);
            }
            if (time % 100 == 0 && !moved.isEmpty()) {
                PipeStats.add(level.getServer(), moved);
                moved.clear();
            }
            // Copy so a transfer that changes the world (and invalidates a network) can't break iteration.
            rounds = ROUNDS_PER_TICK;
            ArrayList<PipeNetwork> order = new ArrayList<>(networks);
            if (order.size() > 1) {
                java.util.Collections.rotate(order, (int) (time % order.size())); // nobody is always last in line
            }
            for (PipeNetwork net : order) {
                if (!net.isDestroyed()) {
                    net.tick(time);
                }
            }
        } finally {
            ticking = false;
            profiledNanos += System.nanoTime() - start;
            profiledTicks++;
        }
    }

    /** Extra asks all ends of this level share each tick, so slow machines can't eat the whole tick between them. */
    private static final int ROUNDS_PER_TICK = 8192;
    private int rounds = ROUNDS_PER_TICK;

    boolean takeRound() {
        return rounds-- > 0;
    }

    private void processQueues() {
        if (!refreshQueue.isEmpty()) {
            long[] refresh = refreshQueue.toLongArray();
            refreshQueue.clear();
            for (long p : refresh) {
                PipeBlockEntity be = pipeAt(BlockPos.of(p));
                if (be != null) {
                    be.refreshConnections();
                    dropStaleLink(be);
                }
            }
        }
        if (!rebuildQueue.isEmpty()) {
            long[] rebuild = rebuildQueue.toLongArray();
            rebuildQueue.clear();
            for (long p : rebuild) {
                PipeBlockEntity be = pipeAt(BlockPos.of(p));
                if (be == null) {
                    continue;
                }
                PipeNetwork[] arr = byPos.get(p);
                for (PipeType t : PipeType.VALUES) {
                    if (be.has(t) && (arr == null || arr[t.ordinal()] == null)) {
                        build(be, t);
                        arr = byPos.get(p);
                    }
                }
            }
        }
    }

    /** A pipe that just loaded forgets its link when the other end was broken or linked elsewhere in the meantime. */
    private void dropStaleLink(PipeBlockEntity be) {
        GlobalPos link = be.link();
        ServerLevel there = link == null ? null : level.getServer().getLevel(link.dimension());
        if (there == null || !there.isLoaded(link.pos())) {
            return;
        }
        if (!(there.getBlockEntity(link.pos()) instanceof PipeBlockEntity partner)
                || !GlobalPos.of(level.dimension(), be.getBlockPos()).equals(partner.link())) {
            be.setLink(null);
        }
    }

    @Nullable
    private PipeBlockEntity pipeAt(BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return null;
        }
        return level.getBlockEntity(pos) instanceof PipeBlockEntity be && !be.isRemoved() ? be : null;
    }

    /**
     * Pipes this one is joined to for one strand type: neighbors linked arm-to-arm, plus a Soul Link partner.
     * Never looks into unloaded chunks.
     */
    private void forEachLinked(PipeBlockEntity be, int t, java.util.function.Consumer<PipeBlockEntity> visit) {
        BlockPos pos = be.getBlockPos();
        PipeKey key = be.key();
        PipeType type = PipeType.byIndex(t);
        for (Direction d : Direction.values()) {
            if (key.arm(t, d) == PipeKey.ARM_LINK) {
                PipeBlockEntity other = pipeAt(pos.relative(d));
                if (other != null && other.has(type) && other.key().arm(t, d.getOpposite()) == PipeKey.ARM_LINK) {
                    visit.accept(other);
                }
            }
        }
        PipeBlockEntity partner = soulPartner(be);
        if (partner != null && partner.has(type)) {
            visit.accept(partner);
        }
    }

    /** The other end of this pipe's Soul Link, if both ends are loaded and point at each other. */
    @Nullable
    public PipeBlockEntity soulPartner(PipeBlockEntity be) {
        BlockPos link = be.soulLink();
        if (link == null) {
            return null;
        }
        PipeBlockEntity other = pipeAt(link);
        return other != null && be.getBlockPos().equals(other.soulLink()) ? other : null;
    }

    /** Flood-fills one strand type from a starting pipe. Never crosses into unloaded chunks. */
    private void build(PipeBlockEntity start, PipeType type) {
        int t = type.ordinal();
        PipeNetwork net = new PipeNetwork(this, type);
        ArrayDeque<PipeBlockEntity> queue = new ArrayDeque<>();
        queue.add(start);
        net.members().add(start.getBlockPos().asLong());
        boolean flowing = false;
        while (!queue.isEmpty()) {
            PipeBlockEntity be = queue.poll();
            BlockPos pos = be.getBlockPos();
            PipeNetwork[] arr = byPos.computeIfAbsent(pos.asLong(), k -> new PipeNetwork[PipeType.COUNT]);
            if (arr[t] != null && arr[t] != net) {
                destroy(arr[t]); // stale overlap; ours replaces it
                arr = byPos.computeIfAbsent(pos.asLong(), k -> new PipeNetwork[PipeType.COUNT]);
            }
            arr[t] = net;
            flowing |= be.key().flowing(t);

            PipeKey key = be.key();
            for (Direction d : Direction.values()) {
                int arm = key.arm(t, d);
                be.setEndpoint(t, d, null);
                if (arm == PipeKey.ARM_OUTPUT || arm == PipeKey.ARM_INPUT) {
                    Endpoint e = new Endpoint(net, be, t, d, arm == PipeKey.ARM_INPUT);
                    net.addEndpoint(e);
                    be.setEndpoint(t, d, e);
                } else if (arm == PipeKey.ARM_LINK && !level.isLoaded(pos.relative(d))) {
                    net.cutOff = true;
                }
            }
            GlobalPos link = be.link();
            if (link != null) {
                if (link.dimension() != level.dimension()) {
                    net.addGate(be);
                } else if (!level.isLoaded(link.pos())) {
                    net.cutOff = true;
                }
            }
            forEachLinked(be, t, other -> {
                if (net.members().add(other.getBlockPos().asLong())) {
                    queue.add(other);
                }
            });
        }
        net.finish();
        // Pick up where the animation was, so a rebuild doesn't flicker it.
        net.shownFlow = flowing;
        if (flowing) {
            net.lastMoved = level.getGameTime();
        }
        networks.add(net);
        topology++;
        if (net.members().size() >= Deeds.BIG_LINE) {
            Deeds.byOwner(level.getServer(), start.owner(), Deeds.LINE_SIZE, net.members().size());
        }
    }

    /** Breadth-first pipe distance from {@code from} to every member of {@code net} (for nearest-first). */
    public it.unimi.dsi.fastutil.longs.Long2IntMap distances(PipeNetwork net, PipeBlockEntity from) {
        it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap dist = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
        int t = net.type().ordinal();
        ArrayDeque<PipeBlockEntity> queue = new ArrayDeque<>();
        dist.put(from.getBlockPos().asLong(), 0);
        queue.add(from);
        while (!queue.isEmpty()) {
            PipeBlockEntity be = queue.poll();
            int next = dist.get(be.getBlockPos().asLong()) + 1;
            forEachLinked(be, t, other -> {
                long p = other.getBlockPos().asLong();
                if (net.members().contains(p) && !dist.containsKey(p)) {
                    dist.put(p, next);
                    queue.add(other);
                }
            });
        }
        return dist;
    }

    // ---- Flow animation ----

    /** How long a network keeps showing flow after the last thing moved through it. */
    private static final int FLOW_HOLD_TICKS = 40;

    /** Every second: networks that started or stopped moving things switch their pipes' flow animation. */
    private void updateFlow(long time) {
        boolean enabled = com.xtri6.grimpipes.Config.FLOW_ANIMATION.get();
        for (PipeNetwork net : networks) {
            boolean active = enabled && time - net.lastMoved < FLOW_HOLD_TICKS;
            if (active == net.shownFlow) {
                continue;
            }
            net.shownFlow = active;
            int t = net.type().ordinal();
            LongIterator it = net.members().iterator();
            while (it.hasNext()) {
                PipeBlockEntity be = pipeAt(BlockPos.of(it.nextLong()));
                if (be != null) {
                    be.setFlowing(t, active);
                }
            }
        }
    }

    public int networkCount() {
        return networks.size();
    }
}
