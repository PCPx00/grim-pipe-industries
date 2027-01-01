package com.xtri6.grimpipes.compat;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.GrimPipes;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.network.Endpoint;
import com.xtri6.grimpipes.network.LineReport;
import com.xtri6.grimpipes.network.PipeNetwork;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/**
 * Optional chemical support. Mekanism classes are only touched inside {@link MekanismChemicals}, which is
 * only loaded when Mekanism is installed, so the mod runs fine without it.
 */
public final class Chemicals {
    private static Bridge bridge;
    private static boolean resolved;

    private Chemicals() {
    }

    @Nullable
    public static Bridge bridge() {
        if (!resolved) {
            resolved = true;
            if (ModList.get().isLoaded("mekanism")) {
                try {
                    bridge = new MekanismChemicals();
                    GrimPipes.LOGGER.info("Mekanism found: chemical pipes enabled");
                } catch (Throwable t) {
                    GrimPipes.LOGGER.error("Mekanism found but its chemical API could not be loaded; chemical pipes disabled", t);
                    bridge = null;
                }
            }
        }
        return bridge;
    }

    public interface Bridge {
        boolean hasHandler(ServerLevel level, BlockPos pos, Direction side);

        /** Pulls chemicals from an Input end into the network's outputs. Returns the amount moved. */
        long pull(PipeNetwork net, Endpoint src, long amount);

        /** At the end of a tick: offers held chemicals back to where they came from. */
        void giveBack(Endpoint src);

        /** Held chemicals, for saving with the pipe. */
        net.minecraft.nbt.Tag save(Object stack, net.minecraft.core.HolderLookup.Provider registries);

        @Nullable
        Object load(net.minecraft.nbt.Tag tag, net.minecraft.core.HolderLookup.Provider registries);

        /** Id of a chemical dragged in from an item list, or null if the object isn't one. */
        @Nullable
        net.minecraft.resources.ResourceLocation idOf(Object ingredient);

        /** Why an Input end is or isn't moving chemicals (for the network screen). */
        LineReport.Status diagnose(PipeNetwork net, Endpoint src);

        /** Whether the block at an Output end has no room for chemicals. */
        boolean isFull(Endpoint out);

        Object createInbound(PipeBlockEntity pipe, int type, Direction side);

        void registerCapabilities(RegisterCapabilitiesEvent event, BlockEntityType<PipeBlockEntity> type);
    }
}
