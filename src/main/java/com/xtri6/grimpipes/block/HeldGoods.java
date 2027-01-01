package com.xtri6.grimpipes.block;

import java.util.ArrayList;
import java.util.List;

import com.xtri6.grimpipes.compat.Chemicals;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * What a pipe end took out of one machine and then couldn't deliver, because the next machine said it had room and
 * didn't. It goes out before anything new is taken, and is saved with the pipe. Nearly always empty.
 */
public final class HeldGoods {
    public int energy;
    public final List<ItemStack> items = new ArrayList<>();
    public final List<FluidStack> fluids = new ArrayList<>();
    /** Mekanism chemical stacks; only the chemical bridge looks inside. */
    public final List<Object> chemicals = new ArrayList<>();

    public boolean isEmpty() {
        return energy <= 0 && items.isEmpty() && fluids.isEmpty() && chemicals.isEmpty();
    }

    public boolean has(com.xtri6.grimpipes.pipe.ResourceKind kind) {
        return switch (kind) {
            case ITEM -> !items.isEmpty();
            case FLUID -> !fluids.isEmpty();
            case ENERGY -> energy > 0;
            case CHEMICAL -> !chemicals.isEmpty();
        };
    }

    public void add(ItemStack stack) {
        ItemStack left = stack.copy();
        for (ItemStack in : items) {
            if (!left.isEmpty() && ItemStack.isSameItemSameComponents(in, left)) {
                int m = Math.min(left.getCount(), in.getMaxStackSize() - in.getCount());
                if (m > 0) {
                    in.grow(m);
                    left.shrink(m);
                }
            }
        }
        while (!left.isEmpty()) {
            items.add(left.split(Math.max(1, left.getMaxStackSize())));
        }
    }

    public void add(FluidStack stack) {
        for (FluidStack in : fluids) {
            if (FluidStack.isSameFluidSameComponents(in, stack)) {
                in.grow(stack.getAmount());
                return;
            }
        }
        if (!stack.isEmpty()) {
            fluids.add(stack.copy());
        }
    }

    /** Drops entries that were used up. */
    public void tidy() {
        items.removeIf(ItemStack::isEmpty);
        fluids.removeIf(FluidStack::isEmpty);
    }

    CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (energy > 0) {
            tag.putInt("Energy", energy);
        }
        ListTag list = new ListTag();
        items.forEach(s -> list.add(s.save(registries)));
        if (!list.isEmpty()) {
            tag.put("Items", list);
        }
        ListTag wet = new ListTag();
        fluids.forEach(s -> wet.add(s.save(registries)));
        if (!wet.isEmpty()) {
            tag.put("Fluids", wet);
        }
        ListTag gas = new ListTag();
        if (Chemicals.bridge() != null) {
            chemicals.forEach(s -> gas.add(Chemicals.bridge().save(s, registries)));
        }
        if (!gas.isEmpty()) {
            tag.put("Chemicals", gas);
        }
        return tag;
    }

    static HeldGoods load(CompoundTag tag, HolderLookup.Provider registries) {
        HeldGoods held = new HeldGoods();
        held.energy = Math.max(0, tag.getInt("Energy"));
        for (Tag t : tag.getList("Items", Tag.TAG_COMPOUND)) {
            ItemStack.parse(registries, t).ifPresent(held.items::add);
        }
        for (Tag t : tag.getList("Fluids", Tag.TAG_COMPOUND)) {
            FluidStack.parse(registries, t).ifPresent(held.fluids::add);
        }
        if (Chemicals.bridge() != null) {
            for (Tag t : tag.getList("Chemicals", Tag.TAG_COMPOUND)) {
                Object s = Chemicals.bridge().load(t, registries);
                if (s != null) {
                    held.chemicals.add(s);
                }
            }
        }
        return held;
    }
}
