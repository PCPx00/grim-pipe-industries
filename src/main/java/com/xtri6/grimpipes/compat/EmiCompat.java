package com.xtri6.grimpipes.compat;

import java.util.ArrayList;
import java.util.List;

import com.xtri6.grimpipes.GrimPipes;
import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.client.EndScreen;
import com.xtri6.grimpipes.pipe.PipeTier;
import com.xtri6.grimpipes.pipe.PipeType;

import dev.emi.emi.api.EmiDragDropHandler;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiInfoRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.fml.ModList;

/** EMI: info pages for every item, and dragging items and fluids into a pipe end's filter. */
@EmiEntrypoint
public class EmiCompat implements EmiPlugin {
    @Override
    public void register(EmiRegistry registry) {
        registry.addDragDropHandler(EndScreen.class, new FilterDropHandler());
        if (ModList.get().isLoaded("jei")) {
            return; // EMI already shows JEI's info pages; don't list them twice
        }
        List<EmiIngredient> pipes = new ArrayList<>();
        for (PipeType t : PipeType.VALUES) {
            pipes.add(EmiStack.of(Registration.pipeItem(t)));
        }
        info(registry, "pipe", pipes, "jei.grimpipes.pipe", "jei.grimpipes.facade");
        List<EmiIngredient> cards = new ArrayList<>();
        for (PipeTier t : PipeTier.VALUES) {
            if (t != PipeTier.HOLLOW) {
                cards.add(EmiStack.of(Registration.UPGRADES.get(t).get()));
            }
        }
        info(registry, "upgrade", cards, "jei.grimpipes.upgrade");
        info(registry, "wrench", Registration.WRENCH.get());
        info(registry, "spool", Registration.SPOOL.get());
        info(registry, "blueprint", Registration.BLUEPRINT.get());
        info(registry, "watcher", Registration.WATCHER.get());
        info(registry, "tag_filter", Registration.TAG_FILTER.get());
        info(registry, "imprint", Registration.IMPRINT.get());
        info(registry, "soul_link", Registration.SOUL_LINK.get());
        info(registry, "abyssal", Registration.ABYSSAL_LINK.get());
        info(registry, "field_guide", Registration.FIELD_GUIDE.get());
    }

    private static void info(EmiRegistry registry, String id, ItemLike item) {
        info(registry, id, List.of(EmiStack.of(item)), "jei.grimpipes." + id);
    }

    private static void info(EmiRegistry registry, String id, List<EmiIngredient> items, String... keys) {
        List<Component> text = new ArrayList<>();
        for (String key : keys) {
            text.add(Component.translatable(key));
        }
        registry.addRecipe(new EmiInfoRecipe(items, text, ResourceLocation.fromNamespaceAndPath(GrimPipes.MODID, "/info/" + id)));
    }

    private static final class FilterDropHandler implements EmiDragDropHandler<EndScreen> {
        @Override
        public boolean dropStack(EndScreen screen, EmiIngredient dragged, int x, int y) {
            ItemStack entry = entry(dragged);
            List<Rect2i> areas = screen.filterAreas();
            for (int i = 0; !entry.isEmpty() && i < areas.size(); i++) {
                if (areas.get(i).contains(x, y)) {
                    screen.setFilterEntry(i, entry);
                    return true;
                }
            }
            return false;
        }

        @Override
        public void render(EndScreen screen, EmiIngredient dragged, GuiGraphics g, int mouseX, int mouseY, float delta) {
            if (entry(dragged).isEmpty()) {
                return;
            }
            for (Rect2i r : screen.filterAreas()) {
                g.fill(r.getX(), r.getY(), r.getX() + r.getWidth(), r.getY() + r.getHeight(), 0x8822BB33);
            }
        }

        private static ItemStack entry(EmiIngredient dragged) {
            if (dragged.getEmiStacks().isEmpty()) {
                return ItemStack.EMPTY;
            }
            EmiStack stack = dragged.getEmiStacks().get(0);
            ItemStack item = stack.getItemStack();
            if (!item.isEmpty()) {
                return item;
            }
            return stack.getKey() instanceof Fluid fluid ? FilterDrop.fluid(fluid) : FilterDrop.chemical(stack.getKey());
        }
    }
}
