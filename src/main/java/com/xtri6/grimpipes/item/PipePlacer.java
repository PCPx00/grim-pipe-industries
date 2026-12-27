package com.xtri6.grimpipes.item;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.pipe.PipeType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/** Places pipes for the Reaper Spool and Blueprint, and remembers each player's last job so it can be taken back. */
public final class PipePlacer {
    private record Added(BlockPos pos, int types) {
    }

    private record Done(ResourceKey<Level> dimension, List<Added> added, boolean free) {
    }

    private static final Map<UUID, Done> LAST = new ConcurrentHashMap<>();

    private PipePlacer() {
    }

    /** Puts one empty pipe block down, or returns null if something (a claim, a protected area) refuses it. */
    @Nullable
    static PipeBlockEntity place(Level level, Player player, BlockPos p) {
        // The same checks a hand-placed block goes through.
        BlockSnapshot before = BlockSnapshot.create(level.dimension(), level, p);
        boolean water = level.getFluidState(p).getType() == Fluids.WATER;
        BlockState state = Registration.PIPE.get().defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, water);
        level.setBlockAndUpdate(p, state);
        if (EventHooks.onBlockPlace(player, before, Direction.UP)) {
            before.restore(Block.UPDATE_ALL);
            return null;
        }
        if (level.getBlockEntity(p) instanceof PipeBlockEntity be) {
            be.setOwner(player.getUUID());
            return be;
        }
        return null;
    }

    /** One use of a tool: collects what it added. */
    static final class Job {
        private final Level level;
        private final Player player;
        private final List<Added> added = new ArrayList<>();

        Job(Level level, Player player) {
            this.level = level;
            this.player = player;
        }

        void added(BlockPos pos, int types) {
            added.add(new Added(pos.immutable(), types));
        }

        void finish() {
            if (!added.isEmpty()) {
                LAST.put(player.getUUID(), new Done(level.dimension(), added, player.getAbilities().instabuild));
            }
        }
    }

    /**
     * Takes back what the player's last job added: pipes, cards put in since, and facades go to their inventory.
     * Strands that are already gone are skipped, and other strands in the same block stay. Returns how many it removed.
     */
    public static int undo(Player player) {
        Done job = LAST.remove(player.getUUID());
        ServerLevel level = job == null || player.getServer() == null ? null : player.getServer().getLevel(job.dimension());
        if (level == null || level != player.level()) {
            return 0;
        }
        List<ItemStack> back = new ArrayList<>();
        int removed = 0;
        for (Added a : job.added()) {
            if (!level.isLoaded(a.pos()) || !player.mayInteract(level, a.pos())
                    || !(level.getBlockEntity(a.pos()) instanceof PipeBlockEntity be)) {
                continue;
            }
            int left = be.typeMask() & ~a.types();
            removed += Integer.bitCount(be.typeMask() & a.types());
            if (left == 0) {
                back.addAll(be.contentsAsItems());
                level.removeBlock(a.pos(), false);
                continue;
            }
            for (PipeType t : PipeType.VALUES) {
                if (t.isIn(a.types()) && be.has(t)) {
                    back.addAll(be.removeType(t));
                    back.add(new ItemStack(Registration.pipeItem(t)));
                }
            }
        }
        for (ItemStack s : back) {
            boolean freePipe = job.free() && s.getItem() instanceof PipeItem; // creative players never paid for these
            if (!freePipe && !player.getInventory().add(s)) {
                player.drop(s, false);
            }
        }
        return removed;
    }

    public static void clear() {
        LAST.clear();
    }
}
