package com.xtri6.grimpipes.port;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

/** Remembers what a neighbor block offers until that block says it changed. */
public final class BlockCapabilityCache<T> {
    private final Capability<T> cap;
    private final ServerLevel level;
    private final BlockPos pos;
    private final Direction side;
    private LazyOptional<T> cached = LazyOptional.empty();
    @Nullable
    private BlockEntity from;

    private BlockCapabilityCache(Capability<T> cap, ServerLevel level, BlockPos pos, Direction side) {
        this.cap = cap;
        this.level = level;
        this.pos = pos.immutable();
        this.side = side;
    }

    public static <T> BlockCapabilityCache<T> create(Capability<T> cap, ServerLevel level, BlockPos pos, Direction side) {
        return new BlockCapabilityCache<>(cap, level, pos, side);
    }

    @Nullable
    public T getCapability() {
        if (from != null && !from.isRemoved() && cached.isPresent()) {
            T value = cached.orElse(null);
            if (value != null) {
                return value;
            }
        }
        from = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
        cached = from == null ? LazyOptional.empty() : from.getCapability(cap, side);
        return cached.orElse(null);
    }

    /** One look, without remembering anything. */
    @Nullable
    public static <T> T get(Level level, Capability<T> cap, BlockPos pos, @Nullable Direction side) {
        BlockEntity be = level.getBlockEntity(pos);
        return be == null ? null : be.getCapability(cap, side).orElse(null);
    }
}
