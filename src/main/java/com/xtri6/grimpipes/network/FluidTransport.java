package com.xtri6.grimpipes.network;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.block.EndConfig;
import com.xtri6.grimpipes.pipe.FilterMode;
import com.xtri6.grimpipes.pipe.FilterMode.Decision;
import com.xtri6.grimpipes.pipe.ResourceKind;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

/** Fluid routing. No fluid is stored in the pipes, so nothing can get stuck or mixed inside them. */
final class FluidTransport {
    private FluidTransport() {
    }

    static long pull(PipeNetwork net, Endpoint src, long amount) {
        if (src.holds(ResourceKind.FLUID)) {
            return deliverHeld(net, src);
        }
        IFluidHandler from = src.fluids();
        if (from == null) {
            return 0;
        }
        EndConfig cfg = src.config();
        boolean canVoid = cfg != null && cfg.mode() == FilterMode.VOID;
        if (net.outputs().isEmpty() && !canVoid) {
            return 0;
        }
        int budget = (int) Math.min(Integer.MAX_VALUE, amount);
        long moved = 0;
        boolean sawAny = false;
        // Go tank by tank so the filter can pick which fluid to pull.
        for (int tank = 0; tank < from.getTanks() && budget > 0 && !src.holds(ResourceKind.FLUID); tank++) {
            FluidStack inTank = from.getFluidInTank(tank);
            if (inTank.isEmpty()) {
                continue;
            }
            sawAny = true;
            long m = pullFluid(net, src, from, cfg, inTank.copyWithAmount(budget));
            moved += m;
            budget -= (int) m;
        }
        if (!sawAny && budget > 0) {
            // Some handlers hide their tanks; fall back to whatever they will hand out.
            FluidStack any = from.drain(budget, FluidAction.SIMULATE);
            if (!any.isEmpty()) {
                moved += pullFluid(net, src, from, cfg, any);
            }
        }
        src.advance();
        return moved;
    }

    /** What couldn't be delivered earlier goes first. It already passed this end's filter. */
    private static long deliverHeld(PipeNetwork net, Endpoint src) {
        long moved = 0;
        for (FluidStack stack : java.util.List.copyOf(src.held().fluids)) {
            Guarded.HeldFluid from = new Guarded.HeldFluid(stack);
            moved += send(net, src, from, stack.copy());
            from.settle();
        }
        src.heldChanged();
        src.advance();
        return moved > 0 ? moved : topUp(src) ? PipeNetwork.PROGRESS : 0;
    }

    /** Less than a bucket is stuck in front of a tank that only takes whole ones: fetch the rest of that bucket. */
    private static boolean topUp(Endpoint src) {
        IFluidHandler from = src.fluids();
        FluidStack held = src.held().fluids.get(0);
        int need = missing(held);
        EndConfig cfg = src.config();
        if (from == null || need == 0 || cfg != null && cfg.decide(held) != Decision.PASS) {
            return false;
        }
        if (src.reserve() > 0) {
            need = (int) Math.min(need, held(from, held) - src.reserve() * 1000L);
        }
        FluidStack got = need <= 0 ? FluidStack.EMPTY : from.drain(held.copyWithAmount(need), FluidAction.EXECUTE);
        if (got.isEmpty()) {
            return false;
        }
        src.hold().add(got);
        src.heldChanged();
        return true;
    }

    /** At the end of a tick: offers what's still held back to where it came from. */
    static void giveBack(Endpoint src) {
        IFluidHandler from = src.fluids();
        if (from == null) {
            return;
        }
        for (FluidStack held : java.util.List.copyOf(src.held().fluids)) {
            if (held.getAmount() >= Endpoint.BUCKET) { // part of a bucket waits for the rest of it
                held.shrink(from.fill(held.copy(), FluidAction.EXECUTE));
            }
        }
        src.heldChanged();
    }

    /** What a held fluid is short of a whole number of buckets. */
    static int missing(FluidStack held) {
        return (Endpoint.BUCKET - held.getAmount() % Endpoint.BUCKET) % Endpoint.BUCKET;
    }

    private static long pullFluid(PipeNetwork net, Endpoint src, IFluidHandler from, @Nullable EndConfig cfg, FluidStack want) {
        Decision decision = cfg == null ? Decision.PASS : cfg.decide(want);
        if (decision == Decision.BLOCK) {
            return 0;
        }
        int reserve = src.reserve();
        if (reserve > 0) {
            long spare = held(from, want) - reserve * 1000L;
            if (spare <= 0) {
                return 0; // only the reserve is left
            }
            want = want.copyWithAmount((int) Math.min(want.getAmount(), spare));
        }
        FluidStack available = from.drain(want, FluidAction.SIMULATE);
        if (available.isEmpty()) {
            return 0;
        }
        if (decision == Decision.VOID) {
            return from.drain(available, FluidAction.EXECUTE).getAmount(); // deleted on purpose
        }
        return send(net, src, from, available);
    }

    private static long send(PipeNetwork net, Endpoint src, IFluidHandler from, FluidStack available) {
        long moved = 0;
        int remaining = available.getAmount();
        int n = net.outputs().size();
        for (int i = 0; i < n && remaining > 0; i++) {
            Endpoint dest = src.dest(i);
            if (dest.sameTarget(src)) {
                continue;
            }
            IFluidHandler to = dest.fluids();
            if (to == null || !dest.accepts(available)) {
                continue;
            }
            int room = dest.fluidRoom(to, available.copyWithAmount(remaining));
            if (room <= 0) {
                continue; // already stocked
            }
            int accepted = to.fill(available.copyWithAmount(room), FluidAction.SIMULATE);
            if (accepted <= 0) {
                continue;
            }
            FluidStack drained = from.drain(available.copyWithAmount(accepted), FluidAction.EXECUTE);
            if (drained.isEmpty() && accepted < Endpoint.BUCKET) {
                // A source that only gives whole buckets: take one, and hand it on in the size the other side wants.
                FluidStack whole = from.drain(available.copyWithAmount(Endpoint.BUCKET), FluidAction.SIMULATE);
                if (whole.getAmount() >= Endpoint.BUCKET) {
                    drained = from.drain(available.copyWithAmount(Endpoint.BUCKET), FluidAction.EXECUTE);
                }
            }
            if (drained.isEmpty()) {
                break;
            }
            int filled = to.fill(drained, FluidAction.EXECUTE);
            int left = drained.getAmount() - filled;
            if (left > 0 && from instanceof Guarded.HeldFluid) {
                left -= from.fill(drained.copyWithAmount(left), FluidAction.EXECUTE);
            }
            dest.record(ResourceKind.FLUID, filled);
            moved += filled;
            remaining -= filled;
            if (left > 0) {
                src.hold().add(drained.copyWithAmount(left));
                src.heldChanged();
                break;
            }
        }
        return moved;
    }

    /** How much of a fluid a block holds over all its tanks. */
    static long held(IFluidHandler from, FluidStack fluid) {
        long have = 0;
        for (int t = 0; t < from.getTanks(); t++) {
            FluidStack in = from.getFluidInTank(t);
            if (FluidStack.isSameFluidSameComponents(in, fluid)) {
                have += in.getAmount();
            }
        }
        return have;
    }

    /** Fluid pushed into an Input end. Keeps offering until it's all gone or nobody takes more. */
    static int route(PipeNetwork net, Endpoint from, FluidStack resource) {
        net.refreshOutputs();
        int cursor = net.pushCursor[ResourceKind.FLUID.ordinal()]++;
        int total = 0;
        int before = -1;
        for (int round = 0; total < resource.getAmount() && total != before && net.mayRepeat(round); round++) {
            before = total;
            for (int i = 0; i < net.outputs().size() && total < resource.getAmount(); i++) {
                Endpoint dest = net.outputAt(cursor, i);
                IFluidHandler to = dest.sameTarget(from) ? null : dest.fluids();
                if (to == null || !dest.accepts(resource)) {
                    continue;
                }
                int room = dest.fluidRoom(to, resource.copyWithAmount(resource.getAmount() - total));
                if (room <= 0) {
                    continue;
                }
                int filled = to.fill(resource.copyWithAmount(room), FluidAction.EXECUTE);
                dest.record(ResourceKind.FLUID, filled);
                total += filled;
            }
        }
        return total;
    }

    /** How much would fit this tick. A tank that takes some of it is counted for repeat calls too. */
    static int room(PipeNetwork net, Endpoint from, FluidStack resource) {
        net.refreshOutputs();
        long total = 0;
        for (int i = 0; i < net.outputs().size() && total < resource.getAmount(); i++) {
            Endpoint dest = net.outputAt(0, i);
            IFluidHandler to = dest.sameTarget(from) ? null : dest.fluids();
            if (to == null || !dest.accepts(resource)) {
                continue;
            }
            int ask = dest.fluidRoom(to, resource.copyWithAmount((int) (resource.getAmount() - total)));
            if (ask <= 0) {
                continue;
            }
            long takes = to.fill(resource.copyWithAmount(ask), FluidAction.SIMULATE);
            if (takes > 0 && takes < ask) {
                long space = 0;
                for (int t = 0; t < to.getTanks(); t++) {
                    FluidStack in = to.getFluidInTank(t);
                    if (to.isFluidValid(t, resource) && (in.isEmpty() || FluidStack.isSameFluidSameComponents(in, resource))) {
                        space = Math.max(space, (long) to.getTankCapacity(t) - in.getAmount());
                    }
                }
                takes = Math.max(takes, Math.min(Math.min(ask, space), takes * PipeNetwork.MAX_ROUNDS));
            }
            total += takes;
        }
        return (int) total;
    }
}
