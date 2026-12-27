package com.xtri6.grimpipes.port;

import org.jetbrains.annotations.Nullable;

import com.mojang.serialization.Codec;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/** One named value kept in an item's NBT (Minecraft 1.20.1 has no data components). */
public record StackData<T>(String key, Codec<T> codec) {
    private static final String ROOT = "grimpipes";

    @Nullable
    public T get(ItemStack stack) {
        CompoundTag root = stack.getTagElement(ROOT);
        Tag t = root == null ? null : root.get(key);
        return t == null ? null : codec.parse(NbtOps.INSTANCE, t).result().orElse(null);
    }

    public boolean has(ItemStack stack) {
        CompoundTag root = stack.getTagElement(ROOT);
        return root != null && root.contains(key);
    }

    public void set(ItemStack stack, T value) {
        codec.encodeStart(NbtOps.INSTANCE, value).result().ifPresent(t -> stack.getOrCreateTagElement(ROOT).put(key, t));
    }

    public void remove(ItemStack stack) {
        CompoundTag root = stack.getTagElement(ROOT);
        if (root != null) {
            root.remove(key);
            if (root.isEmpty()) {
                stack.removeTagKey(ROOT);
            }
        }
    }
}
