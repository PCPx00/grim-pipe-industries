package com.xtri6.grimpipes;

import com.mojang.logging.LogUtils;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.compat.Chemicals;
import com.xtri6.grimpipes.network.NetworkManager;

import org.slf4j.Logger;

import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.TickEvent;

@Mod(GrimPipes.MODID)
public final class GrimPipes {
    public static final String MODID = "grimpipes";
    public static final Logger LOGGER = LogUtils.getLogger();

    public GrimPipes() {
        IEventBus modBus = net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext.get().getModEventBus();
        ModLoadingContext container = ModLoadingContext.get();
        Registration.register(modBus);
        com.xtri6.grimpipes.packet.Packets.register(modBus);
        modBus.addListener(GrimPipes::onConfigReload);
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);

        if (net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient()) {
            com.xtri6.grimpipes.client.GrimPipesClient.init(modBus, container);
        }

        MinecraftForge.EVENT_BUS.addListener(GrimPipes::onLevelTick);
        MinecraftForge.EVENT_BUS.addListener(GrimPipes::onLevelUnload);
        MinecraftForge.EVENT_BUS.addListener(GrimPipes::onServerStopped);
        MinecraftForge.EVENT_BUS.addListener(GrimPipes::onRightClickBlock);
        MinecraftForge.EVENT_BUS.addListener(GrimPipes::onLogin);

        // Dev-only test fixtures; the gametest package is stripped from the release jar.
        if (net.minecraftforge.gametest.ForgeGameTestHooks.isGametestEnabled()) {
            try {
                Class.forName("com.xtri6.grimpipes.gametest.TestCaps").getMethod("register", IEventBus.class).invoke(null, modBus);
                if (Boolean.getBoolean("grimpipes.mekcheck")) {
                    Class.forName("com.xtri6.grimpipes.gametest.MekanismServerCheck").getMethod("register", IEventBus.class).invoke(null, modBus);
                }
                if (Boolean.getBoolean("grimpipes.compat")) {
                    Class.forName("com.xtri6.grimpipes.gametest.CompatServerCheck").getMethod("register", IEventBus.class).invoke(null, modBus);
                }
                if (Boolean.getBoolean("grimpipes.guiaudit")) {
                    Class.forName("com.xtri6.grimpipes.gametest.ClientGuiAudit").getMethod("register", IEventBus.class).invoke(null, modBus);
                }
                if (Boolean.getBoolean("grimpipes.smoke")) {
                    Class.forName("com.xtri6.grimpipes.gametest.ClientSmokeCheck").getMethod("register", IEventBus.class).invoke(null, modBus);
                }
                if (Boolean.getBoolean("grimpipes.shots")) {
                    Class.forName("com.xtri6.grimpipes.gametest.ShowcaseHook").getMethod("register", IEventBus.class).invoke(null, modBus);
                }
            } catch (ReflectiveOperationException ignored) {
                // not present in release builds
            }
        }
    }

    /** The single place pipe logic runs: once per server level per tick, never per pipe. */
    private static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
            NetworkManager existing = NetworkManager.getIfPresent(level);
            if (existing != null) {
                existing.tick();
            }
        }
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            NetworkManager.remove(level);
        }
    }

    /**
     * Sneak-clicks Minecraft would normally skip: other mods' wrenches (forge:tools/wrench), and full blocks used as facades.
     */
    private static void onRightClickBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (!event.getEntity().isShiftKeyDown() || !event.getLevel().getBlockState(event.getPos()).is(Registration.PIPE.get())) {
            return;
        }
        net.minecraft.world.item.ItemStack stack = event.getItemStack();
        boolean wrench = stack.is(Registration.WRENCH_TAG);
        boolean facade = stack.getItem() instanceof net.minecraft.world.item.BlockItem bi
                && !(stack.getItem() instanceof com.xtri6.grimpipes.item.PipeItem)
                && event.getLevel().getBlockEntity(event.getPos()) instanceof PipeBlockEntity be && be.facade() == null
                && com.xtri6.grimpipes.block.PipeBlock.canBeFacade(bi.getBlock().defaultBlockState(), event.getLevel(), event.getPos());
        boolean dye = stack.getItem() instanceof net.minecraft.world.item.DyeItem
                && event.getLevel().getBlockEntity(event.getPos()) instanceof PipeBlockEntity painted && painted.facade() == null;
        if (wrench || facade || dye) {
            event.setUseBlock(net.minecraftforge.eventbus.api.Event.Result.ALLOW);
        }
    }

    /** Sends the server's pipe speeds so screens and tooltips match them. */
    private static void onLogin(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            com.xtri6.grimpipes.packet.Packets.sendRates(player);
            com.xtri6.grimpipes.network.PipeStats.check(player);
        }
    }

    private static void onConfigReload(net.minecraftforge.fml.event.config.ModConfigEvent.Reloading event) {
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (event.getConfig().getSpec() == Config.SPEC && server != null) {
            server.execute(com.xtri6.grimpipes.packet.Packets::sendRatesToAll); // config reloads arrive off-thread
        }
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        NetworkManager.clearAll();
        com.xtri6.grimpipes.item.PipePlacer.clear();
    }
}
