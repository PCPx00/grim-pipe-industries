package com.xtri6.grimpipes.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

import com.xtri6.grimpipes.GrimPipes;
import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.pipe.ConnectionMode;
import com.xtri6.grimpipes.pipe.PipeTier;
import com.xtri6.grimpipes.pipe.PipeType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/**
 * Dev-only (never shipped): how much really arrives per tick, next to other mods' pipes, for different kinds of
 * machines. Other mods' jars go in run-bench/mods. Run with: gradlew runSpeedBench
 */
public final class SpeedBench {
    private static final int WARM = 80, MEASURE = 200;
    private static final BlockPos BASE = new BlockPos(0, 150, 64);

    /** A made-up machine: a buffer that fills or drains by itself, with a limit on each call. */
    static final class Box implements IEnergyStorage, IFluidHandler {
        final long cap, perCall, perTick;
        final int every;
        final boolean source;
        long have, total;
        /** Pushes into the pipe itself, like a generator. */
        boolean push;
        /** Says yes to everything when asked first, like a reactor injector. */
        boolean lies;
        /** What a source lost for good. */
        long gone;

        Box(boolean source, long cap, long perCall, long perTick, int every) {
            this.source = source;
            this.cap = cap;
            this.perCall = perCall;
            this.perTick = perTick;
            this.every = every;
            this.have = source ? cap : 0;
        }

        void tick(long t) {
            if (t % every == 0) {
                have = source ? Math.min(cap, have + perTick) : Math.max(0, have - perTick);
            }
        }

        long in(long n, boolean sim) {
            if (lies && sim) {
                return n;
            }
            long m = source ? 0 : Math.max(0, Math.min(Math.min(n, perCall), cap - have));
            if (!sim) {
                have += m;
                total += m;
            }
            return m;
        }

        long out(long n, boolean sim) {
            long m = source && !push ? Math.max(0, Math.min(Math.min(n, perCall), have)) : 0;
            if (!sim) {
                have -= m;
                total += m;
            }
            return m;
        }

        @Override public int receiveEnergy(int n, boolean sim) { return (int) in(n, sim); }
        @Override public int extractEnergy(int n, boolean sim) { return (int) out(n, sim); }
        @Override public int getEnergyStored() { return (int) Math.min(Integer.MAX_VALUE, have); }
        @Override public int getMaxEnergyStored() { return (int) Math.min(Integer.MAX_VALUE, cap); }
        @Override public boolean canExtract() { return source && !push; }
        @Override public boolean canReceive() { return !source; }
        @Override public int getTanks() { return 1; }
        @Override public FluidStack getFluidInTank(int t) { return have <= 0 ? FluidStack.EMPTY : new FluidStack(Fluids.WATER, getEnergyStored()); }
        @Override public int getTankCapacity(int t) { return getMaxEnergyStored(); }
        @Override public boolean isFluidValid(int t, FluidStack s) { return s.is(Fluids.WATER); }
        @Override public int fill(FluidStack s, FluidAction a) { return s.is(Fluids.WATER) ? (int) in(s.getAmount(), a.simulate()) : 0; }
        @Override public FluidStack drain(FluidStack s, FluidAction a) { return s.is(Fluids.WATER) ? drain(s.getAmount(), a) : FluidStack.EMPTY; }
        @Override public FluidStack drain(int n, FluidAction a) {
            int m = (int) out(n, a.simulate());
            return m <= 0 ? FluidStack.EMPTY : new FluidStack(Fluids.WATER, m);
        }
    }

    private static final Map<BlockPos, Box> BOXES = new HashMap<>();

    record Row(String what, String pipe, LongSupplier count, long[] start, LongSupplier lost) {
    }

    private static final List<Row> ROWS = new ArrayList<>();
    private static int ticks = -1;

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterCapabilitiesEvent e) -> {
            e.registerBlock(Capabilities.EnergyStorage.BLOCK, (l, p, s, b, d) -> BOXES.get(p), Blocks.NETHERITE_BLOCK);
            e.registerBlock(Capabilities.FluidHandler.BLOCK, (l, p, s, b, d) -> BOXES.get(p), Blocks.DIAMOND_BLOCK);
        });
        NeoForge.EVENT_BUS.addListener(SpeedBench::started);
        NeoForge.EVENT_BUS.addListener(SpeedBench::tick);
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
    }

    private static void place(ServerLevel level, BlockPos pos, Block block) {
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        ItemStack stack = new ItemStack(block.asItem());
        block.setPlacedBy(level, pos, level.getBlockState(pos), FakePlayerFactory.getMinecraft(level), stack);
        var be = level.getBlockEntity(pos);
        if (be != null) {
            be.applyComponentsFromItemStack(stack);
            be.setChanged();
        }
    }

    private static void pipes(ServerLevel level, BlockPos o, String pipe, boolean fluid) throws Exception {
        BlockPos a = o.east(1), b = o.east(2);
        if (pipe.startsWith("grim")) {
            PipeType t = pipe.endsWith("omni") ? PipeType.OMNI : fluid ? PipeType.FLUID : PipeType.ENERGY;
            for (BlockPos p : new BlockPos[]{a, b}) {
                level.setBlockAndUpdate(p, Registration.PIPE.get().defaultBlockState());
                ((PipeBlockEntity) level.getBlockEntity(p)).addType(t);
            }
            PipeBlockEntity in = (PipeBlockEntity) level.getBlockEntity(a);
            in.setMode(t.ordinal(), Direction.WEST, ConnectionMode.INPUT);
            in.swapCard(t.ordinal(), Direction.WEST, new ItemStack(Registration.UPGRADES.get(PipeTier.SOULFORGED).get()));
            return;
        }
        if (pipe.startsWith("pipez")) {
            Block pb = block(fluid ? "pipez:fluid_pipe" : "pipez:energy_pipe");
            for (BlockPos p : new BlockPos[]{a, b}) {
                var ctx = new net.minecraft.world.item.context.BlockPlaceContext(level, FakePlayerFactory.getMinecraft(level),
                        net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(pb.asItem()),
                        new net.minecraft.world.phys.BlockHitResult(p.getCenter(), Direction.UP, p, false));
                level.setBlockAndUpdate(p, pb.getStateForPlacement(ctx));
            }
            for (Class<?> c = pb.getClass(); c != null; c = c.getSuperclass()) {
                for (var m : c.getDeclaredMethods()) {
                    if (m.getName().equals("setExtracting") && m.getParameterCount() == 4) {
                        m.setAccessible(true);
                        m.invoke(pb, level, a, Direction.WEST, true);
                    }
                }
            }
            Object be = level.getBlockEntity(a);
            be.getClass().getMethod("setUpgradeItem", Direction.class, ItemStack.class).invoke(be, Direction.WEST,
                    new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("pipez:ultimate_upgrade"))));
            return;
        }
        Block pb = block("oritech:energy_pipe");
        for (BlockPos p : new BlockPos[]{a, b}) {
            var ctx = new net.minecraft.world.item.context.BlockPlaceContext(level, FakePlayerFactory.getMinecraft(level),
                    net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(pb.asItem()),
                    new net.minecraft.world.phys.BlockHitResult(p.getCenter(), Direction.UP, p, false));
            level.setBlockAndUpdate(p, pb.getStateForPlacement(ctx));
        }
    }

    interface Place {
        void at(ServerLevel level, BlockPos pos);
    }

    private static Place box(boolean fluid, boolean source, long cap, long perCall, long perTick, int every) {
        return (l, p) -> {
            BOXES.put(p.immutable(), new Box(source, cap, perCall, perTick, every));
            l.setBlockAndUpdate(p, (fluid ? Blocks.DIAMOND_BLOCK : Blocks.NETHERITE_BLOCK).defaultBlockState());
        };
    }

    private static Place pushing(long perTick) {
        return (l, p) -> {
            box(false, true, perTick, perTick, perTick, 1).at(l, p);
            BOXES.get(p).push = true;
        };
    }

    private static Place liar(long perTick) {
        return (l, p) -> {
            box(false, false, perTick, BIG, perTick, 1).at(l, p);
            BOXES.get(p).lies = true;
        };
    }

    private static Place facing(String id, Direction dir) {
        return (l, p) -> {
            place(l, p, block(id));
            var st = l.getBlockState(p);
            for (var prop : st.getProperties()) {
                if (prop instanceof net.minecraft.world.level.block.state.properties.DirectionProperty d && d.getPossibleValues().contains(dir)) {
                    st = st.setValue(d, dir);
                }
            }
            l.setBlockAndUpdate(p, st);
        };
    }

    private static Object field(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                var f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ignored) {
                // look further up
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static final Map<BlockPos, LongSupplier> COUNTERS = new HashMap<>();

    /** A working tier 1 energy core with a pylon at p (the core sits above it). */
    private static Place pylon(boolean out) {
        return (l, p) -> {
            try {
                BlockPos c = p.above(4);
                place(l, c, block("draconicevolution:energy_core"));
                Object core = l.getBlockEntity(c);
                Object active = field(core, "active");
                for (var m : active.getClass().getMethods()) {
                    if (m.getName().equals("set") && m.getParameterCount() == 1 && m.getParameterTypes()[0] == boolean.class) {
                        m.invoke(active, true);
                    }
                }
                l.setBlockAndUpdate(p.above(), Blocks.GLASS.defaultBlockState());
                place(l, p, block("draconicevolution:energy_pylon"));
                Object py = l.getBlockEntity(p);
                py.getClass().getMethod("validateStructure").invoke(py);
                Object off = field(py, "coreOffset");
                for (var m : off.getClass().getMethods()) {
                    if (m.getName().equals("set") && m.getParameterCount() == 1 && m.getParameterTypes()[0] == BlockPos.class) {
                        m.invoke(off, p.subtract(c));
                    }
                }
                py.getClass().getMethod("getCore").invoke(py);
                var energy = (com.xtri6.grimpipes.gametest.SpeedBench.Ops) ops(field(core, "energy"));
                if (out) {
                    CREATIVE.add(energy);
                } else {
                    DRAIN.add(energy);
                    COUNTERS.put(p.immutable(), energy::taken);
                }
                if (l.getCapability(Capabilities.EnergyStorage.BLOCK, p, Direction.EAST).canExtract() != out) {
                    for (var m : py.getClass().getMethods()) {
                        if (m.getName().equals("handleRemoteClick")) {
                            m.invoke(py, FakePlayerFactory.getMinecraft(l), null);
                        }
                    }
                }
                GrimPipes.LOGGER.info("[bench-setup] pylon out={} extract={} receive={}", out,
                        l.getCapability(Capabilities.EnergyStorage.BLOCK, p, Direction.EAST).canExtract(),
                        l.getCapability(Capabilities.EnergyStorage.BLOCK, p, Direction.EAST).canReceive());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
    }

    interface Ops {
        void fill();

        void empty();

        long taken();
    }

    private static final List<Ops> CREATIVE = new ArrayList<>(), DRAIN = new ArrayList<>();

    private static Ops ops(Object store) {
        return new Ops() {
            long sum;

            long call(String name, Object... a) {
                try {
                    return ((Number) store.getClass().getMethod(name, a.length == 0 ? new Class[0] : new Class[]{long.class}).invoke(store, a)).longValue();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }

            @Override public void fill() { call("modifyEnergyStored", call("getMaxOPStored")); }
            @Override public void empty() { long h = call("getOPStored"); sum += h; call("modifyEnergyStored", -h); }
            @Override public long taken() { return sum; }
        };
    }

    private static final List<BlockPos> PLUGS = new ArrayList<>();

    private static void call(Object o, String name, Object arg) throws Exception {
        for (var m : o.getClass().getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == 1) {
                m.invoke(o, arg);
                return;
            }
        }
        throw new NoSuchMethodException(name);
    }

    /** A Flux Networks point at p, with a plug above it that is always offered power. */
    private static Place flux(boolean unlimited) {
        return (l, p) -> {
            try {
                place(l, p, block("fluxnetworks:flux_point"));
                place(l, p.above(3), block("fluxnetworks:flux_plug"));
                Class<?> data = Class.forName("sonar.fluxnetworks.common.connection.FluxNetworkData");
                Object inst = data.getMethod("getInstance").invoke(null);
                Object who = net.neoforged.neoforge.common.util.FakePlayerFactory.get(l,
                        new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "b" + PLUGS.size()));
                Object net = null;
                for (var m : data.getMethods()) {
                    if (m.getName().equals("createNetwork")) {
                        net = m.invoke(inst, who, "n" + PLUGS.size(), 0xffffff, m.getParameterTypes()[3].getEnumConstants()[0], "");
                    }
                }
                for (BlockPos q : new BlockPos[]{p, p.above(3)}) {
                    Object be = l.getBlockEntity(q);
                    call(be, "connect", net);
                    if (unlimited) {
                        call(be.getClass().getMethod("getTransferHandler").invoke(be), "setDisableLimit", true);
                    }
                }
                PLUGS.add(p.above(3).immutable());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
    }

    private static Place mod(String id) {
        return (l, p) -> place(l, p, block(id));
    }

    private static int row;

    private static void scene(ServerLevel level, String what, boolean fluid, Place src, Place sink) {
        for (String pipe : fluid ? new String[]{"grim", "grim omni", "pipez ultimate"} : new String[]{"grim", "grim omni", "pipez ultimate", "oritech pipe"}) {
            BlockPos o = BASE.offset((row % 3) * 12, 0, (row / 3) * 5);
            row++;
            try {
                src.at(level, o);
                sink.at(level, o.east(3));
                pipes(level, o, pipe, fluid);
                Box k = BOXES.get(o.east(3));
                Box sb = BOXES.get(o);
                ROWS.add(new Row((fluid ? "FLUID  " : "ENERGY ") + what, pipe, k != null ? () -> k.total : COUNTERS.get(o.east(3)), new long[1],
                        k != null && k.lies && sb != null ? () -> sb.total - k.total : () -> 0));
            } catch (Throwable t) {
                GrimPipes.LOGGER.error("[bench] could not build {} / {}", what, pipe, t);
            }
        }
    }

    private static final long BIG = 1_000_000_000L;

    private static void started(ServerStartedEvent event) {
        ServerLevel level = event.getServer().overworld();
        for (int x = -1; x <= 3; x++) {
            for (int z = 3; z <= 20; z++) {
                level.setChunkForced(x, z, true);
            }
        }
        Place free = box(false, false, BIG, BIG, BIG, 1);
        Place plenty = box(false, true, BIG, BIG, BIG, 1);
        scene(level, "unlimited source, unlimited sink", false, plenty, free);
        scene(level, "source gives 10k a call", false, box(false, true, BIG, 10_000, BIG, 1), free);
        scene(level, "sink takes 10k a call", false, plenty, box(false, false, BIG, 10_000, BIG, 1));
        scene(level, "small machine, 50k buffer, uses 50k/t", false, plenty, box(false, false, 50_000, BIG, 50_000, 1));
        scene(level, "batch machine, 1M buffer, empties every 20t", false, plenty, box(false, false, 1_000_000, BIG, 1_000_000, 20));
        scene(level, "batch machine, 1M buffer, empties every 100t", false, plenty, box(false, false, 1_000_000, BIG, 1_000_000, 100));
        scene(level, "burst source, 1M every 20t", false, box(false, true, 1_000_000, BIG, 1_000_000, 20), free);
        scene(level, "burst source, 1M every 100t", false, box(false, true, 1_000_000, BIG, 1_000_000, 100), free);
        scene(level, "Draconic creative source", false, mod("draconicevolution:creative_op_capacitor"), free);
        scene(level, "Oritech creative storage", false, facing("oritech:creative_storage_block", Direction.EAST), free);
        scene(level, "generator pushing 1M/t", false, pushing(1_000_000), free);
        scene(level, "sink that says yes first, takes 50k/t", false, plenty, liar(50_000));
        scene(level, "Draconic energy core -> unlimited", false, pylon(true), free);
        scene(level, "unlimited -> Draconic energy core", false, plenty, pylon(false));
        scene(level, "Draconic core -> Draconic core", false, pylon(true), pylon(false));

        scene(level, "Flux Point (default limit) -> unlimited", false, flux(false), free);
        scene(level, "Flux Point (no limit) -> unlimited", false, flux(true), free);
        scene(level, "Flux Point (no limit) -> takes 10k a call", false, flux(true), box(false, false, BIG, 10_000, BIG, 1));
        scene(level, "Flux Point (no limit) -> says yes, takes 50k/t", false, flux(true), liar(50_000));
        scene(level, "Flux Point (no limit) -> Draconic energy core", false, flux(true), pylon(false));
        scene(level, "Flux Point (no limit) -> 50k buffer, uses 50k/t", false, flux(true), box(false, false, 50_000, BIG, 50_000, 1));

        Place ffree = box(true, false, BIG, BIG, BIG, 1);
        Place fplenty = box(true, true, BIG, BIG, BIG, 1);
        scene(level, "unlimited source, unlimited sink", true, fplenty, ffree);
        Place tap = mod("cookingforblockheads:sink");
        scene(level, "Cooking sink -> unlimited", true, tap, ffree);
        scene(level, "Cooking sink -> takes 1k a call", true, tap, box(true, false, BIG, 1_000, BIG, 1));
        scene(level, "Cooking sink -> 4k tank, uses 4k/t", true, tap, box(true, false, 4_000, BIG, 4_000, 1));
        scene(level, "source gives 1k a call", true, box(true, true, BIG, 1_000, BIG, 1), ffree);
        scene(level, "sink takes 1k a call", true, fplenty, box(true, false, BIG, 1_000, BIG, 1));
        scene(level, "small machine, 4k tank, uses 4k/t", true, fplenty, box(true, false, 4_000, BIG, 4_000, 1));
        scene(level, "small source, 4k tank, makes 4k/t", true, box(true, true, 4_000, BIG, 4_000, 1), ffree);
        scene(level, "batch machine, 64k tank, empties every 20t", true, fplenty, box(true, false, 64_000, BIG, 64_000, 20));
        scene(level, "batch machine, 64k tank, empties every 100t", true, fplenty, box(true, false, 64_000, BIG, 64_000, 100));
        ticks = 0;
    }

    private static void tick(ServerTickEvent.Post event) {
        if (ticks < 0) {
            return;
        }
        ticks++;
        BOXES.forEach((p, b) -> {
            b.tick(ticks);
            if (b.push) {
                var to = event.getServer().overworld().getCapability(Capabilities.EnergyStorage.BLOCK, p.east(), Direction.WEST);
                if (to != null && to.canReceive()) {
                    int m = to.receiveEnergy((int) b.have, false);
                    b.have -= m;
                    b.total += m;
                }
            }
        });
        for (BlockPos p : PLUGS) {
            var in = event.getServer().overworld().getCapability(Capabilities.EnergyStorage.BLOCK, p, Direction.UP);
            if (in != null) {
                in.receiveEnergy(Integer.MAX_VALUE, false);
            }
        }
        CREATIVE.forEach(Ops::fill);
        DRAIN.forEach(Ops::empty);
        if (ticks == WARM) {
            ROWS.forEach(r -> r.start()[0] = r.count().getAsLong());
        }
        if (ticks == WARM + MEASURE) {
            String last = "";
            for (Row r : ROWS) {
                if (!r.what().equals(last)) {
                    GrimPipes.LOGGER.info("[bench] {}", r.what());
                    last = r.what();
                }
                GrimPipes.LOGGER.info("[bench]      {} {}/t{}", String.format("%-16s", r.pipe()),
                        String.format("%,14.0f", (r.count().getAsLong() - r.start()[0]) / (double) MEASURE),
                        r.lost().getAsLong() > 0 ? "   taken but not delivered: " + String.format("%,d", r.lost().getAsLong()) : "");
            }
            event.getServer().halt(false);
        }
    }
}
