package com.xtri6.grimpipes.client;

import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.pipe.PipeTier;

import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;

/** Client-only setup, registered from the mod constructor on physical clients. */
public final class GrimPipesClient {
    private GrimPipesClient() {
    }

    public static void init(IEventBus modBus, ModLoadingContext container) {
        modBus.addListener(GrimPipesClient::registerLoaders);
        modBus.addListener(GrimPipesClient::registerColors);
        modBus.addListener(GrimPipesClient::registerScreens);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        modBus.addListener((ModConfigEvent.Loading e) -> ClientConfig.onLoad(e));
        modBus.addListener((ModConfigEvent.Reloading e) -> ClientConfig.onLoad(e));
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) -> {
                    com.xtri6.grimpipes.pipe.SyncedRates.clear();
                    WorldOverlay.clear();
                });
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(WorldOverlay::render);
    }

    public static void registerScreens(FMLClientSetupEvent event) {
        event.enqueueWork(() -> net.minecraft.client.gui.screens.MenuScreens.register(Registration.END_MENU.get(), EndScreen::new));
    }

    public static void registerLoaders(ModelEvent.RegisterGeometryLoaders event) {
        event.register(PipeModelLoader.ID.getPath(), new PipeModelLoader());
    }

    /** Tint index 1-5 = speed-card tier corners on Input end plates, colored like the Grim Soul Industries tiers. */
    public static void registerColors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tint) -> {
            if (tint >= PipeBakedModel.FACADE_TINT_OFFSET) {
                // A disguised pipe: ask the facade block's own color handler (grass, leaves...).
                if (level != null && pos != null && level.getBlockEntity(pos) instanceof com.xtri6.grimpipes.block.PipeBlockEntity be
                        && be.facade() != null) {
                    return net.minecraft.client.Minecraft.getInstance().getBlockColors()
                            .getColor(be.facade(), level, pos, tint - PipeBakedModel.FACADE_TINT_OFFSET);
                }
                return 0xFFFFFF;
            }
            if (tint == PipeBakedModel.PAINT_TINT) {
                if (level != null && pos != null && level.getBlockEntity(pos) instanceof com.xtri6.grimpipes.block.PipeBlockEntity be
                        && be.key().paint() != 0) {
                    return net.minecraft.world.item.DyeColor.byId(be.key().paint() - 1).getFireworkColor();
                }
                return 0xFFFFFF;
            }
            return tint >= 1 && tint <= 5 ? PipeTier.byIndex(tint - 1).rgb() : 0xFFFFFF;
        }, Registration.PIPE.get());
    }
}
