package com.xtri6.grimpipes.gametest;

import com.xtri6.grimpipes.GrimPipes;
import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.pipe.ConnectionMode;
import com.xtri6.grimpipes.pipe.PipeKey;
import com.xtri6.grimpipes.pipe.PipeType;

import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.gas.GasStack;
import mekanism.api.chemical.gas.IGasHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.TickEvent;

/**
 * Dev-only (never shipped): on a real dedicated server with Mekanism, places tanks the way a player does,
 * pipes them together and checks hydrogen actually moves. Enabled with -Dgrimpipes.mekcheck=true.
 */
public final class MekanismServerCheck {
    private static final Capability<IGasHandler> CHEMICAL = CapabilityManager.get(new CapabilityToken<>() { });
    private static int ticks = -1;
    private static long start;
    private static final BlockPos BASE = new BlockPos(0, 120, 0);
    private static final BlockPos OMNI = new BlockPos(0, 120, 6);
    private static long omniStart;
    private static PlaytestScenario playtest;

    private MekanismServerCheck() {
    }

    public static void register(IEventBus modBus) {
        MinecraftForge.EVENT_BUS.addListener(MekanismServerCheck::started);
        MinecraftForge.EVENT_BUS.addListener(MekanismServerCheck::tick);
    }

    private static void place(ServerLevel level, BlockPos pos, String id) {
        Block block = BuiltInRegistries.BLOCK.get(new ResourceLocation("mekanism", id));
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        block.setPlacedBy(level, pos, level.getBlockState(pos), FakePlayerFactory.getMinecraft(level), new ItemStack(block.asItem()));
    }

    private static String sides(ServerLevel level, BlockPos pos) {
        StringBuilder sb = new StringBuilder();
        for (Direction d : Direction.values()) {
            sb.append(d).append('=').append(com.xtri6.grimpipes.port.BlockCapabilityCache.get(level, CHEMICAL, pos, d) != null).append(' ');
        }
        return sb.toString();
    }

    private static final Capability<mekanism.api.chemical.infuse.IInfusionHandler> INFUSION = CapabilityManager.get(new CapabilityToken<>() { });

    private static long infused(ServerLevel level, BlockPos pos) {
        var h = com.xtri6.grimpipes.port.BlockCapabilityCache.get(level, INFUSION, pos, null);
        return h == null ? 0 : h.getChemicalInTank(0).getAmount();
    }

    /** Fills a tank from the inside, like a machine producing it. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void fill(ServerLevel level, BlockPos pos, String tank, mekanism.api.chemical.ChemicalStack stack) {
        try {
            Object be = level.getBlockEntity(pos);
            ((mekanism.api.chemical.IChemicalTank) be.getClass().getMethod(tank).invoke(be)).setStack(stack);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long amount(ServerLevel level, BlockPos pos) {
        IGasHandler h = com.xtri6.grimpipes.port.BlockCapabilityCache.get(level, CHEMICAL, pos, null);
        long t = 0;
        if (h != null) {
            for (int i = 0; i < h.getTanks(); i++) {
                t += h.getChemicalInTank(i).getAmount();
            }
        }
        return t;
    }

    /** Sets every chemical side of a Mekanism machine to one data type, like a player using the Configurator. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void configureSides(ServerLevel level, BlockPos pos, String dataType) {
        for (String kind : new String[]{"GAS", "INFUSION"}) {
        try {
            Object be = level.getBlockEntity(pos);
            Object config = be.getClass().getMethod("getConfig").invoke(be);
            Class tt = Class.forName("mekanism.common.lib.transmitter.TransmissionType");
            Object info = config.getClass().getMethod("getConfig", tt).invoke(config, Enum.valueOf(tt, kind));
            Class dt = Class.forName("mekanism.common.tile.component.config.DataType");
            Class rs = Class.forName("mekanism.api.RelativeSide");
            java.lang.reflect.Method fill = info.getClass().getMethod("fill", dt);
            GrimPipes.LOGGER.info("[mekcheck] supported types: {}", info.getClass().getMethod("getSupportedDataTypes").invoke(info));
            fill.invoke(info, Enum.valueOf(dt, dataType));
            
        } catch (Throwable t) {
            GrimPipes.LOGGER.error("[mekcheck] configure failed", t);
        }
        }
    }

    private static void started(ServerStartedEvent event) {
        ServerLevel level = event.getServer().overworld();
        level.getChunkAt(BASE);
        // The world is kept between runs: start from empty tanks.
        BlockPos.betweenClosed(BASE.offset(-1, 0, -1), OMNI.offset(6, 0, 1)).forEach(p -> level.removeBlock(p, false));
        place(level, BASE, "basic_chemical_tank");
        place(level, BASE.east(4), "basic_chemical_tank");
        place(level, BASE.south(2), "electrolytic_separator");
        configureSides(level, BASE, "OUTPUT");
        configureSides(level, BASE.east(4), "INPUT");
        place(level, OMNI, "basic_chemical_tank");
        place(level, OMNI.east(4), "basic_chemical_tank");
        configureSides(level, OMNI, "OUTPUT");
        configureSides(level, OMNI.east(4), "INPUT");
        playtest = new PlaytestScenario(level, BASE.offset(-30, 0, 0));
        playtest.build();
        ticks = 0;
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ticks < 0) {
            return;
        }
        ticks++;
        MinecraftServer server = event.getServer();
        ServerLevel level = server.overworld();
        if (ticks == 10) {
            GrimPipes.LOGGER.info("[mekcheck] tank sides: {}", sides(level, BASE));
            GrimPipes.LOGGER.info("[mekcheck] separator sides: {}", sides(level, BASE.south(2)));
            try {
                Object be = level.getBlockEntity(BASE);
                Object config = be.getClass().getMethod("getConfig").invoke(be);
                for (java.lang.reflect.Method m : config.getClass().getMethods()) {
                    if (m.getName().equals("isCapabilityDisabled")) {
                        StringBuilder sb = new StringBuilder();
                        for (Direction d : Direction.values()) {
                            sb.append(d).append('=').append(m.invoke(config, CHEMICAL, d)).append(' ');
                        }
                        GrimPipes.LOGGER.info("[mekcheck] config.isCapabilityDisabled: {}", sb);
                    }
                }
                for (java.lang.reflect.Method m : be.getClass().getMethods()) {
                    if (m.getName().equals("isCapabilityDisabled") || m.getName().equals("getCapability")) {
                        GrimPipes.LOGGER.info("[mekcheck] tile method {}{}", m.getName(), java.util.Arrays.toString(m.getParameterTypes()));
                    }
                }
                Object chemConfig = config.getClass().getMethod("getConfig", Class.forName("mekanism.common.lib.transmitter.TransmissionType"))
                        .invoke(config, Enum.valueOf((Class) Class.forName("mekanism.common.lib.transmitter.TransmissionType"), "GAS"));
                GrimPipes.LOGGER.info("[mekcheck] chemical ConfigInfo: {} sides={}", chemConfig,
                        chemConfig == null ? null : chemConfig.getClass().getMethod("getSideConfig").invoke(chemConfig));
            } catch (Throwable t) {
                GrimPipes.LOGGER.error("[mekcheck] reflect failed", t);
            }
            GrimPipes.LOGGER.info("[mekcheck] tank sides after configuring: {}", sides(level, BASE));
            GasStack h2 = new GasStack(MekanismAPI.gasRegistry().getValue(new ResourceLocation("mekanism", "hydrogen")), 8000);
            // Fill through Mekanism's internal (side = null) access, like a machine producing gas.
            fill(level, BASE, "getGasTank", h2);
            start = amount(level, BASE);
            fill(level, OMNI, "getInfusionTank", new mekanism.api.chemical.infuse.InfusionStack(
                    MekanismAPI.infuseTypeRegistry().getValue(new ResourceLocation("mekanism", "carbon")), 1000));
            omniStart = infused(level, OMNI);
            for (int i = 1; i <= 3; i++) {
                level.setBlockAndUpdate(OMNI.east(i), Registration.PIPE.get().defaultBlockState());
                ((PipeBlockEntity) level.getBlockEntity(OMNI.east(i))).addType(PipeType.OMNI);
            }
            ((PipeBlockEntity) level.getBlockEntity(OMNI.east(1))).setMode(PipeType.OMNI.ordinal(), Direction.WEST, ConnectionMode.INPUT);
            GrimPipes.LOGGER.info("[mekcheck] source tank filled with {} mB", start);
            for (int i = 1; i <= 3; i++) {
                BlockPos p = BASE.east(i);
                level.setBlockAndUpdate(p, Registration.PIPE.get().defaultBlockState());
                ((PipeBlockEntity) level.getBlockEntity(p)).addType(i == 2 ? PipeType.OMNI : PipeType.CHEMICAL);
            }
            // middle pipe gets both strands so chemical runs through as a bundle
            ((PipeBlockEntity) level.getBlockEntity(BASE.east(2))).addType(PipeType.CHEMICAL);
            ((PipeBlockEntity) level.getBlockEntity(BASE.east(1))).setMode(PipeType.CHEMICAL.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        }
        if (ticks == 200) {
            PipeBlockEntity p1 = (PipeBlockEntity) level.getBlockEntity(BASE.east(1));
            PipeBlockEntity p3 = (PipeBlockEntity) level.getBlockEntity(BASE.east(3));
            boolean in = p1.key().arm(PipeType.CHEMICAL.ordinal(), Direction.WEST) == PipeKey.ARM_INPUT;
            boolean out = p3.key().arm(PipeType.CHEMICAL.ordinal(), Direction.EAST) == PipeKey.ARM_OUTPUT;
            long moved = amount(level, BASE.east(4));
            var net = com.xtri6.grimpipes.network.NetworkManager.get(level).networkAt(BASE.east(1), PipeType.CHEMICAL.ordinal());
            GrimPipes.LOGGER.info("[mekcheck] network={} inputs={} outputs={} members={}", net,
                    net == null ? -1 : net.inputs().size(), net == null ? -1 : net.outputs().size(), net == null ? -1 : net.members().size());
            IGasHandler srcSide = com.xtri6.grimpipes.port.BlockCapabilityCache.get(level, CHEMICAL, BASE, Direction.EAST);
            IGasHandler dstSide = com.xtri6.grimpipes.port.BlockCapabilityCache.get(level, CHEMICAL, BASE.east(4), Direction.WEST);
            GrimPipes.LOGGER.info("[mekcheck] source still {} mB; extract sim via EAST side = {}; dest insert sim via WEST = {}",
                    amount(level, BASE), srcSide == null ? "no handler" : srcSide.extractChemical(1000, Action.SIMULATE),
                    dstSide == null ? "no handler" : dstSide.insertChemical(new GasStack(MekanismAPI.gasRegistry().getValue(
                            new ResourceLocation("mekanism", "hydrogen")), 1000), Action.SIMULATE));
            long omniMoved = infused(level, OMNI.east(4));
            GrimPipes.LOGGER.info("[mekcheck] omni line moved {} of {} mB carbon", omniMoved, omniStart);
            boolean pass = in && out && start > 0 && moved == start && omniStart > 0 && omniMoved == omniStart;
            GrimPipes.LOGGER.info("[mekcheck] RESULT {}: inputConnected={} outputConnected={} moved {} of {} mB",
                    pass ? "PASS" : "FAIL", in, out, moved, start);
            playtest.verify();
            server.halt(false);
        }
    }
}
