package com.xtri6.grimpipes.network;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.block.EndConfig;
import com.xtri6.grimpipes.pipe.FilterMode;
import com.xtri6.grimpipes.pipe.FilterMode.Decision;
import com.xtri6.grimpipes.pipe.ResourceKind;

import it.unimi.dsi.fastutil.objects.Object2LongOpenCustomHashMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * Instant item routing: items go straight from source to destination with no entities in the pipe, so
 * there is nothing to render or tick while they travel. Destinations are served round-robin.
 */
final class ItemTransport {
    private ItemTransport() {
    }

    /** Pulls up to one operation's worth of items from an Input end. Returns how many moved. */
    static int pull(PipeNetwork net, Endpoint src) {
        IItemHandler from = src.items();
        if (from == null) {
            return 0;
        }
        int slots = from.getSlots();
        if (slots <= 0) {
            return 0;
        }
        EndConfig cfg = src.config();
        boolean canVoid = cfg != null && cfg.mode() == FilterMode.VOID;
        if (net.outputs().isEmpty() && !canVoid) {
            return 0;
        }
        int budget = src.tier().itemsPerOperation();
        int moved = 0;
        int start = Math.floorMod(src.slotCursor, slots);
        int reserve = src.reserve();
        Object2LongOpenCustomHashMap<ItemStack> spare = reserve > 0 ? spare(from, slots, reserve) : null;
        for (int i = 0; i < slots && budget > 0; i++) {
            int slot = (start + i) % slots;
            ItemStack peek = from.extractItem(slot, budget, true);
            if (peek.isEmpty()) {
                continue;
            }
            Decision decision = cfg == null ? Decision.PASS : cfg.decide(peek);
            if (decision == Decision.BLOCK) {
                continue;
            }
            int limit = spare == null ? budget : (int) Math.min(budget, spare.getLong(peek));
            if (limit <= 0) {
                continue; // only the reserve is left
            }
            int m;
            if (decision == Decision.VOID) {
                m = from.extractItem(slot, limit, false).getCount(); // deleted on purpose
            } else {
                m = moveFromSlot(net, src, from, slot, limit);
            }
            if (m > 0) {
                if (spare != null) {
                    spare.addTo(peek, -m);
                }
                moved += m;
                budget -= m;
                src.slotCursor = slot;
            }
        }
        if (moved == 0) {
            src.slotCursor = 0;
        }
        src.advance();
        return moved;
    }

    /** How many of each item may leave the source without dipping into the reserve. */
    static Object2LongOpenCustomHashMap<ItemStack> spare(IItemHandler from, int slots, int reserve) {
        Object2LongOpenCustomHashMap<ItemStack> out = new Object2LongOpenCustomHashMap<>(ItemStackLinkedSet.TYPE_AND_TAG);
        out.defaultReturnValue(-reserve);
        for (int s = 0; s < slots; s++) {
            ItemStack in = from.getStackInSlot(s);
            if (!in.isEmpty()) {
                // Keys are copies: the real stacks change (and stop matching) while items are pulled out.
                if (out.containsKey(in)) {
                    out.addTo(in, in.getCount());
                } else {
                    out.put(in.copyWithCount(1), in.getCount() - (long) reserve);
                }
            }
        }
        return out;
    }

    private static int moveFromSlot(PipeNetwork net, Endpoint src, IItemHandler from, int slot, int budget) {
        List<Endpoint> outs = net.outputs();
        int n = outs.size();
        int moved = 0;
        for (int i = 0; i < n && budget > 0; i++) {
            Endpoint dest = src.dest(i);
            if (dest.sameTarget(src)) {
                continue; // never loop a block back into itself
            }
            IItemHandler to = dest.items();
            if (to == null) {
                continue;
            }
            ItemStack sim = from.extractItem(slot, budget, true);
            if (sim.isEmpty()) {
                break;
            }
            if (!dest.accepts(sim)) {
                continue;
            }
            int room = dest.itemRoom(to, sim);
            if (room <= 0) {
                continue; // already stocked
            }
            if (room < sim.getCount()) {
                sim = sim.copyWithCount(room);
            }
            ItemStack rest = ItemHandlerHelper.insertItem(to, sim, true);
            int canMove = sim.getCount() - rest.getCount();
            if (canMove <= 0) {
                continue;
            }
            ItemStack real = from.extractItem(slot, canMove, false);
            if (real.isEmpty()) {
                break;
            }
            ItemStack left = ItemHandlerHelper.insertItem(to, real, false);
            int done = real.getCount() - left.getCount();
            if (!left.isEmpty()) {
                giveBack(net, src, from, slot, left);
            }
            dest.record(ResourceKind.ITEM, done);
            moved += done;
            budget -= done;
        }
        return moved;
    }

    /** A destination lied during simulation: put the rest back, or drop it rather than delete it. */
    private static void giveBack(PipeNetwork net, Endpoint src, IItemHandler from, int slot, ItemStack left) {
        left = from.insertItem(slot, left, false);
        if (!left.isEmpty()) {
            left = ItemHandlerHelper.insertItem(from, left, false);
        }
        if (!left.isEmpty()) {
            Block.popResource(net.level(), src.pipe().getBlockPos(), left);
        }
    }

    /**
     * Routes a stack pushed into an Input end (by a hopper, machine, etc.) to the network's outputs.
     * Returns what could not be placed.
     */
    static ItemStack route(PipeNetwork net, @Nullable Endpoint from, ItemStack stack, boolean simulate) {
        net.refreshOutputs();
        List<Endpoint> outs = net.outputs();
        int n = outs.size();
        if (n == 0 || stack.isEmpty()) {
            return stack;
        }
        int cursor = net.pushCursor[ResourceKind.ITEM.ordinal()];
        ItemStack remaining = stack.copy();
        for (int i = 0; i < n && !remaining.isEmpty(); i++) {
            Endpoint dest = net.outputAt(cursor, i);
            if (from != null && dest.sameTarget(from)) {
                continue;
            }
            IItemHandler to = dest.items();
            if (to != null && dest.accepts(remaining)) {
                int room = dest.itemRoom(to, remaining);
                if (room <= 0) {
                    continue;
                }
                ItemStack part = remaining.copyWithCount(room);
                ItemStack left = ItemHandlerHelper.insertItem(to, part, simulate);
                int done = part.getCount() - left.getCount();
                if (!simulate) {
                    dest.record(ResourceKind.ITEM, done);
                }
                remaining = remaining.copyWithCount(remaining.getCount() - done);
            }
        }
        if (!simulate) {
            net.pushCursor[ResourceKind.ITEM.ordinal()] = cursor + 1;
        }
        return remaining;
    }
}
