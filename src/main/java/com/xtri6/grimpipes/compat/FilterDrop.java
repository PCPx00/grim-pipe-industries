package com.xtri6.grimpipes.compat;

import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.item.TagFilterItem;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

/** What goes into a filter slot when a fluid is dragged onto it. Shared by EMI and JEI. */
final class FilterDrop {
    private FilterDrop() {
    }

    /** The fluid's bucket, or a Tag Filter with its id for fluids that have none. */
    static ItemStack fluid(Fluid fluid) {
        ItemStack bucket = new ItemStack(fluid.getBucket());
        if (!bucket.isEmpty()) {
            return bucket;
        }
        ItemStack rule = new ItemStack(Registration.TAG_FILTER.get());
        TagFilterItem.setPatterns(rule, BuiltInRegistries.FLUID.getKey(fluid).toString());
        return rule;
    }
}
