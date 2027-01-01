package com.xtri6.grimpipes.network;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.pipe.ResourceKind;

import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * Energy routing. Each tick an Input end's energy is split evenly across outputs first, then any
 * leftover goes to whoever still has room.
 */
final class EnergyTransport {
    private EnergyTransport() {
    }

    static long pull(PipeNetwork net, Endpoint src, long rate) {
        IEnergyStorage from = src.energy();
        boolean gives = from != null && from.canExtract();
        int held = src.heldEnergy();
        if (!gives && held == 0) {
            return 0;
        }
        // Power a machine turned down after we already took it goes out first; nothing new is taken until it's gone.
        int amount = held > 0 ? held : from.extractEnergy((int) Math.min(Integer.MAX_VALUE, rate), true);
        if (amount <= 0) {
            return 0;
        }
        int moved = distribute(net, src, amount, held > 0 ? null : from, true);
        src.advance();
        return moved;
    }

    /**
     * Sends up to {@code amount} FE to outputs. When {@code source} is given, energy is extracted from it
     * as it is delivered; when null (held power, or energy pushed into the pipe) it is simply delivered.
     */
    private static int distribute(PipeNetwork net, Endpoint src, int amount, @Nullable IEnergyStorage source, boolean pulling) {
        int hand = source == null && pulling ? src.heldEnergy() : 0;
        int remaining = amount;
        int moved = 0;
        int cursor = net.pushCursor[ResourceKind.ENERGY.ordinal()];
        boolean nearestFirst = src != null && src.distribution() == com.xtri6.grimpipes.pipe.Distribution.NEAREST;
        // Highest priority group first; inside a group, split evenly, then let anyone with room take the rest.
        out:
        for (int g = 0; g < net.groupCount() && remaining > 0; g++) {
            int n = net.groupSize(g);
            for (int pass = 0; pass < 2 && remaining > 0; pass++) {
                int receivers = n;
                for (int i = 0; i < n && remaining > 0; i++) {
                    Endpoint dest = src != null ? src.groupDest(g, i) : net.groupOutput(g, cursor, i);
                    if (src != null && dest.sameTarget(src)) {
                        receivers--;
                        continue;
                    }
                    IEnergyStorage to = dest.energy();
                    if (to == null || !to.canReceive()) {
                        receivers--;
                        continue;
                    }
                    int share = pass == 0 && !nearestFirst ? Math.max(1, remaining / Math.max(1, receivers - i)) : remaining;
                    int accepted = Math.min(share, to.receiveEnergy(Math.min(share, remaining), true));
                    if (accepted <= 0) {
                        continue;
                    }
                    int given;
                    if (pulling) {
                        if (hand < accepted && source != null) {
                            hand += source.extractEnergy(accepted - hand, false);
                        }
                        int offer = Math.min(hand, accepted);
                        if (offer <= 0) {
                            break out; // the source ran dry
                        }
                        given = to.receiveEnergy(offer, false);
                        hand -= given;
                    } else {
                        given = to.receiveEnergy(accepted, false);
                    }
                    dest.record(ResourceKind.ENERGY, given);
                    moved += given;
                    remaining -= given;
                }
            }
        }
        if (pulling) {
            src.holdEnergy(hand); // some machines say yes to everything and then take less
        }
        return moved;
    }

    /** At the end of a tick: offers what's still held back to where it came from. */
    static void giveBack(Endpoint src) {
        IEnergyStorage from = src.energy();
        if (from != null && from.canReceive()) {
            src.holdEnergy(src.heldEnergy() - from.receiveEnergy(src.heldEnergy(), false));
        }
    }

    /** Power pushed into an Input end. Keeps offering until it's all gone or nobody takes more. */
    static int route(PipeNetwork net, Endpoint from, int amount) {
        net.refreshOutputs();
        int moved = 0;
        for (int round = 0; moved < amount && !net.outputs().isEmpty() && net.mayRepeat(round); round++) {
            int m = distribute(net, from, amount - moved, null, false);
            if (m <= 0) {
                break;
            }
            moved += m;
        }
        return moved;
    }

    /**
     * How much of {@code amount} the outputs would take this tick. Machines only answer for a single call, so one
     * that takes some of it is counted for as many calls as it has room for.
     */
    static int room(PipeNetwork net, Endpoint from, int amount) {
        net.refreshOutputs();
        long total = 0;
        int n = net.outputs().size();
        for (int i = 0; i < n && total < amount; i++) {
            Endpoint dest = net.outputAt(0, i);
            if (dest.sameTarget(from)) {
                continue;
            }
            IEnergyStorage to = dest.energy();
            if (to == null || !to.canReceive()) {
                continue;
            }
            long ask = amount - total;
            long takes = Math.max(0, Math.min(ask, to.receiveEnergy((int) ask, true)));
            if (takes > 0 && takes < ask) {
                long space = (long) to.getMaxEnergyStored() - to.getEnergyStored();
                takes = Math.max(takes, Math.min(Math.min(ask, space), takes * PipeNetwork.MAX_ROUNDS));
            }
            total += takes;
        }
        return (int) Math.min(amount, total);
    }
}
