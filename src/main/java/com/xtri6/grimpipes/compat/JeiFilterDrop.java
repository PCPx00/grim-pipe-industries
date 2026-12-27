package com.xtri6.grimpipes.compat;

import java.util.ArrayList;
import java.util.List;

import com.xtri6.grimpipes.client.EndScreen;

import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

/** Lets items and fluids be dragged from JEI straight into a pipe end's filter. */
final class JeiFilterDrop implements IGhostIngredientHandler<EndScreen> {
    @Override
    public <I> List<Target<I>> getTargetsTyped(EndScreen screen, ITypedIngredient<I> ingredient, boolean doStart) {
        List<Target<I>> out = new ArrayList<>();
        if (entry(ingredient.getIngredient()).isEmpty()) {
            return out;
        }
        List<Rect2i> areas = screen.filterAreas();
        for (int i = 0; i < areas.size(); i++) {
            int index = i;
            out.add(new Target<>() {
                @Override
                public Rect2i getArea() {
                    return areas.get(index);
                }

                @Override
                public void accept(I dropped) {
                    screen.setFilterEntry(index, entry(dropped));
                }
            });
        }
        return out;
    }

    private static ItemStack entry(Object ingredient) {
        if (ingredient instanceof ItemStack stack) {
            return stack;
        }
        return ingredient instanceof FluidStack fluid && !fluid.isEmpty() ? FilterDrop.fluid(fluid.getFluid()) : FilterDrop.chemical(ingredient);
    }

    @Override
    public void onComplete() {
    }
}
