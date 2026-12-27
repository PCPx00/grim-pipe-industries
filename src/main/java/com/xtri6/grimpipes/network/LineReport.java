package com.xtri6.grimpipes.network;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.xtri6.grimpipes.block.EndConfig;
import com.xtri6.grimpipes.compat.Chemicals;
import com.xtri6.grimpipes.pipe.FilterMode.Decision;
import com.xtri6.grimpipes.pipe.ResourceKind;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * Works out what every end of a line is doing and, when nothing moves, why. Only runs while a player has the
 * network screen open. Everything here is simulated: looking never moves anything.
 */
public final class LineReport {
    /** Most ends one report lists. */
    public static final int MAX_ENDS = 200;
    /** Different things to try, and slots to look through, before settling on a reason. */
    private static final int MAX_SAMPLES = 6;
    private static final int MAX_SLOTS = 256;

    /** From "working" to "stuck"; later reasons describe something that got further before it was stopped. */
    public enum Status {
        MOVING, READY, IDLE, EMPTY, UNLOADED, REDSTONE, NO_OUTPUT, FILTERED, RESERVED, REFUSED, STOCKED, FULL;

        public String key() {
            return "gui.grimpipes.line.status." + name().toLowerCase(java.util.Locale.ROOT);
        }

        /** Something the player probably wants to fix. */
        public boolean isProblem() {
            return ordinal() >= UNLOADED.ordinal();
        }

        public static Status byIndex(int i) {
            Status[] all = values();
            return i >= 0 && i < all.length ? all[i] : IDLE;
        }
    }

    public record End(Endpoint end, long[] rates, Status status) {
    }

    private LineReport() {
    }

    /** Every end of the line this network belongs to, across dimensions: inputs first. */
    public static List<End> of(PipeNetwork network) {
        List<End> out = new ArrayList<>();
        for (PipeNetwork net : network.linked()) {
            net.refreshOutputs();
            for (Endpoint e : net.inputs()) {
                if (out.size() < MAX_ENDS) {
                    out.add(report(net, e));
                }
            }
        }
        network.refreshOutputs();
        for (Endpoint e : network.outputs()) {
            if (out.size() < MAX_ENDS) {
                out.add(report(e.network(), e));
            }
        }
        out.sort(Comparator.comparing(e -> !e.end().isInput()));
        return out;
    }

    private static End report(PipeNetwork net, Endpoint e) {
        long[] rates = new long[ResourceKind.values().length];
        boolean moving = false;
        for (ResourceKind kind : net.type().kinds()) {
            rates[kind.ordinal()] = e.rate(kind);
            moving |= rates[kind.ordinal()] > 0;
        }
        Status status;
        if (!e.targetLoaded()) {
            status = Status.UNLOADED;
        } else if (e.isInput() && !e.active()) {
            status = Status.REDSTONE;
        } else if (moving) {
            status = Status.MOVING;
        } else {
            status = e.isInput() ? input(net, e) : output(net, e);
        }
        return new End(e, rates, status);
    }

    // ---- Input ends ----

    private static Status input(PipeNetwork net, Endpoint src) {
        boolean anywhere = false;
        for (Endpoint dest : net.outputs()) {
            anywhere |= !dest.sameTarget(src);
        }
        if (!anywhere) {
            return Status.NO_OUTPUT;
        }
        Status worst = Status.EMPTY;
        for (ResourceKind kind : net.type().kinds()) {
            Status s = switch (kind) {
                case ITEM -> items(net, src);
                case FLUID -> fluids(net, src);
                case ENERGY -> energy(net, src);
                case CHEMICAL -> Chemicals.bridge() == null ? Status.EMPTY : Chemicals.bridge().diagnose(net, src);
            };
            if (s == Status.READY) {
                return s;
            }
            worst = further(worst, s);
        }
        return worst;
    }

    private static Status further(Status a, Status b) {
        return b.ordinal() > a.ordinal() ? b : a;
    }

    private static Status items(PipeNetwork net, Endpoint src) {
        IItemHandler from = src.items();
        if (from == null) {
            return Status.EMPTY;
        }
        EndConfig cfg = src.config();
        int slots = from.getSlots();
        var spare = src.reserve() > 0 ? ItemTransport.spare(from, slots, src.reserve()) : null;
        Status worst = Status.EMPTY;
        List<ItemStack> tried = new ArrayList<>();
        for (int s = 0; s < Math.min(slots, MAX_SLOTS) && tried.size() < MAX_SAMPLES; s++) {
            ItemStack peek = from.extractItem(s, 1, true);
            if (peek.isEmpty()) {
                continue;
            }
            Decision d = cfg == null ? Decision.PASS : cfg.decide(peek);
            if (d == Decision.BLOCK) {
                worst = further(worst, Status.FILTERED);
                continue;
            }
            if (spare != null && spare.getLong(peek) <= 0) {
                worst = further(worst, Status.RESERVED);
                continue;
            }
            if (d == Decision.VOID) {
                return Status.READY;
            }
            boolean seen = false;
            for (ItemStack t : tried) {
                seen |= ItemStack.isSameItemSameComponents(t, peek);
            }
            if (seen) {
                continue;
            }
            tried.add(peek);
            for (Endpoint dest : net.outputs()) {
                IItemHandler to = dest.sameTarget(src) ? null : dest.items();
                if (to == null) {
                    continue;
                }
                if (!dest.accepts(peek)) {
                    worst = further(worst, Status.REFUSED);
                } else if (dest.itemRoom(to, peek) <= 0) {
                    worst = further(worst, Status.STOCKED);
                } else if (ItemHandlerHelper.insertItem(to, peek.copy(), true).isEmpty()) {
                    return Status.READY;
                } else {
                    worst = further(worst, Status.FULL);
                }
            }
        }
        return worst;
    }

    private static Status fluids(PipeNetwork net, Endpoint src) {
        IFluidHandler from = src.fluids();
        if (from == null) {
            return Status.EMPTY;
        }
        EndConfig cfg = src.config();
        Status worst = Status.EMPTY;
        for (int t = 0; t < Math.min(from.getTanks(), MAX_SAMPLES); t++) {
            FluidStack in = from.getFluidInTank(t);
            if (in.isEmpty()) {
                continue;
            }
            Decision d = cfg == null ? Decision.PASS : cfg.decide(in);
            if (d == Decision.BLOCK) {
                worst = further(worst, Status.FILTERED);
                continue;
            }
            if (src.reserve() > 0 && FluidTransport.held(from, in) <= src.reserve() * 1000L) {
                worst = further(worst, Status.RESERVED);
                continue;
            }
            FluidStack offer = from.drain(in.copyWithAmount(Math.min(1000, in.getAmount())), IFluidHandler.FluidAction.SIMULATE);
            if (offer.isEmpty()) {
                continue;
            }
            if (d == Decision.VOID) {
                return Status.READY;
            }
            for (Endpoint dest : net.outputs()) {
                IFluidHandler to = dest.sameTarget(src) ? null : dest.fluids();
                if (to == null) {
                    continue;
                }
                if (!dest.accepts(offer)) {
                    worst = further(worst, Status.REFUSED);
                } else if (dest.fluidRoom(to, offer) <= 0) {
                    worst = further(worst, Status.STOCKED);
                } else if (to.fill(offer.copy(), IFluidHandler.FluidAction.SIMULATE) > 0) {
                    return Status.READY;
                } else {
                    worst = further(worst, Status.FULL);
                }
            }
        }
        return worst;
    }

    private static Status energy(PipeNetwork net, Endpoint src) {
        IEnergyStorage from = src.energy();
        if (from == null || !from.canExtract() || from.extractEnergy(1000, true) <= 0) {
            return Status.EMPTY;
        }
        Status worst = Status.EMPTY;
        for (Endpoint dest : net.outputs()) {
            IEnergyStorage to = dest.sameTarget(src) ? null : dest.energy();
            if (to == null || !to.canReceive()) {
                continue;
            }
            if (to.receiveEnergy(1000, true) > 0) {
                return Status.READY;
            }
            worst = Status.FULL;
        }
        return worst;
    }

    // ---- Output ends ----

    /** Outputs just wait for things, so the only thing worth reporting is a block that can't take any more. */
    private static Status output(PipeNetwork net, Endpoint out) {
        boolean any = false;
        for (ResourceKind kind : net.type().kinds()) {
            Boolean full = switch (kind) {
                case ITEM -> itemsFull(out.items());
                case FLUID -> fluidsFull(out.fluids());
                case ENERGY -> energyFull(out.energy());
                case CHEMICAL -> Chemicals.bridge() != null && Chemicals.bridge().isFull(out) ? Boolean.TRUE : null;
            };
            if (full != null) {
                if (!full) {
                    return stocked(out) ? Status.STOCKED : Status.IDLE;
                }
                any = true;
            }
        }
        return any ? Status.FULL : Status.IDLE;
    }

    /** With a stock limit: whether something in the block already reached it. */
    private static boolean stocked(Endpoint out) {
        EndConfig cfg = out.config();
        if (cfg == null || cfg.stock() == 0) {
            return false;
        }
        IItemHandler items = out.items();
        if (items != null) {
            var over = ItemTransport.spare(items, Math.min(items.getSlots(), MAX_SLOTS), cfg.stock());
            for (long v : over.values()) {
                if (v >= 0) {
                    return true;
                }
            }
        }
        IFluidHandler fluids = out.fluids();
        if (fluids != null) {
            for (int t = 0; t < fluids.getTanks(); t++) {
                FluidStack in = fluids.getFluidInTank(t);
                if (!in.isEmpty() && in.getAmount() >= cfg.stock() * 1000L) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Boolean itemsFull(IItemHandler h) {
        if (h == null || h.getSlots() == 0) {
            return null;
        }
        for (int s = 0; s < Math.min(h.getSlots(), MAX_SLOTS); s++) {
            ItemStack in = h.getStackInSlot(s);
            if (in.isEmpty() || in.getCount() < Math.min(h.getSlotLimit(s), in.getMaxStackSize())) {
                return false;
            }
        }
        return h.getSlots() <= MAX_SLOTS;
    }

    private static Boolean fluidsFull(IFluidHandler h) {
        if (h == null || h.getTanks() == 0) {
            return null;
        }
        for (int t = 0; t < h.getTanks(); t++) {
            if (h.getFluidInTank(t).getAmount() < h.getTankCapacity(t)) {
                return false;
            }
        }
        return true;
    }

    private static Boolean energyFull(IEnergyStorage h) {
        return h == null || !h.canReceive() ? null : h.getEnergyStored() >= h.getMaxEnergyStored();
    }
}
