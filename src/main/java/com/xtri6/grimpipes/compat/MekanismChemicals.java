package com.xtri6.grimpipes.compat;

import java.util.stream.Stream;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.block.EndConfig;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.item.TagFilterItem;
import com.xtri6.grimpipes.network.Endpoint;
import com.xtri6.grimpipes.network.LineReport;
import com.xtri6.grimpipes.network.PipeNetwork;
import com.xtri6.grimpipes.pipe.FilterMode.Decision;
import com.xtri6.grimpipes.pipe.PipeType;
import com.xtri6.grimpipes.pipe.ResourceKind;
import com.xtri6.grimpipes.port.BlockCapabilityCache;

import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import mekanism.api.chemical.gas.Gas;
import mekanism.api.chemical.gas.GasStack;
import mekanism.api.chemical.gas.IGasHandler;
import mekanism.api.chemical.infuse.IInfusionHandler;
import mekanism.api.chemical.infuse.InfuseType;
import mekanism.api.chemical.infuse.InfusionStack;
import mekanism.api.chemical.pigment.IPigmentHandler;
import mekanism.api.chemical.pigment.Pigment;
import mekanism.api.chemical.pigment.PigmentStack;
import mekanism.api.chemical.slurry.ISlurryHandler;
import mekanism.api.chemical.slurry.Slurry;
import mekanism.api.chemical.slurry.SlurryStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

/**
 * Mekanism chemical transport. Only loaded with Mekanism. In Minecraft 1.20.1 Mekanism keeps gases, infuse types,
 * pigments and slurries apart, each with its own capability; {@link Handler} shows all of them at one side as one.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
final class MekanismChemicals implements Chemicals.Bridge {
    private static final int KINDS = 4;
    private static final Capability[] CAPS = {
            CapabilityManager.get(new CapabilityToken<IGasHandler>() { }),
            CapabilityManager.get(new CapabilityToken<IInfusionHandler>() { }),
            CapabilityManager.get(new CapabilityToken<IPigmentHandler>() { }),
            CapabilityManager.get(new CapabilityToken<ISlurryHandler>() { })};

    private static int kind(ChemicalStack<?> stack) {
        return stack instanceof GasStack ? 0 : stack instanceof InfusionStack ? 1 : stack instanceof PigmentStack ? 2 : 3;
    }

    private static ChemicalStack<?> amount(ChemicalStack<?> stack, long amount) {
        ChemicalStack<?> out = stack.copy();
        out.setAmount(amount);
        return out;
    }

    /** Everything one side of a block (or one item) offers, all four kinds in one list of tanks. */
    private static final class Handler {
        final IChemicalHandler[] parts = new IChemicalHandler[KINDS];

        boolean isEmpty() {
            for (IChemicalHandler p : parts) {
                if (p != null) {
                    return false;
                }
            }
            return true;
        }

        int getChemicalTanks() {
            int n = 0;
            for (IChemicalHandler p : parts) {
                n += p == null ? 0 : p.getTanks();
            }
            return n;
        }

        private interface TankCall<R> {
            R at(IChemicalHandler part, int tank);
        }

        private <R> R tank(int tank, TankCall<R> call) {
            for (IChemicalHandler p : parts) {
                int n = p == null ? 0 : p.getTanks();
                if (tank < n) {
                    return call.at(p, tank);
                }
                tank -= n;
            }
            throw new IndexOutOfBoundsException("tank " + tank);
        }

        ChemicalStack<?> getChemicalInTank(int tank) {
            return this.<ChemicalStack<?>>tank(tank, IChemicalHandler::getChemicalInTank);
        }

        long getChemicalTankCapacity(int tank) {
            return this.<Long>tank(tank, IChemicalHandler::getTankCapacity);
        }

        /** Returns what didn't fit. */
        ChemicalStack<?> insertChemical(ChemicalStack<?> stack, Action action) {
            IChemicalHandler p = parts[kind(stack)];
            return p == null ? stack : p.insertChemical(stack, action);
        }

        ChemicalStack<?> extractChemical(ChemicalStack<?> stack, Action action) {
            IChemicalHandler p = parts[kind(stack)];
            return p == null ? amount(stack, 0) : p.extractChemical(stack, action);
        }
    }

    private static final class Cached {
        final BlockCapabilityCache[] caches = new BlockCapabilityCache[KINDS];
        final Handler handler = new Handler();
    }

    @Override
    public boolean hasHandler(ServerLevel level, BlockPos pos, Direction side) {
        for (Capability cap : CAPS) {
            if (BlockCapabilityCache.get(level, cap, pos, side) != null) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static Handler handler(Endpoint e) {
        if (!e.targetLoaded()) {
            return null;
        }
        if (!(e.chemicalCache instanceof Cached)) {
            Cached made = new Cached();
            for (int i = 0; i < KINDS; i++) {
                made.caches[i] = BlockCapabilityCache.create(CAPS[i], e.level(), e.target(), e.side().getOpposite());
            }
            e.chemicalCache = made;
        }
        Cached c = (Cached) e.chemicalCache;
        for (int i = 0; i < KINDS; i++) {
            c.handler.parts[i] = (IChemicalHandler) c.caches[i].getCapability();
        }
        return c.handler.isEmpty() ? null : c.handler;
    }

    @Nullable
    private static Handler inItem(ItemStack stack) {
        Handler h = new Handler();
        for (int i = 0; i < KINDS; i++) {
            h.parts[i] = (IChemicalHandler) stack.getCapability(CAPS[i]).orElse(null);
        }
        return h.isEmpty() ? null : h;
    }

    // ---- Filters ----

    /** Tag Filter rules -> whether they match any chemical at all. */
    private static final java.util.Map<String, Boolean> CHEMICAL_RULES = new java.util.concurrent.ConcurrentHashMap<>();

    private static Stream<Chemical<?>> allChemicals() {
        return Stream.of(MekanismAPI.gasRegistry(), MekanismAPI.infuseTypeRegistry(), MekanismAPI.pigmentRegistry(), MekanismAPI.slurryRegistry())
                .flatMap(r -> r.getValues().stream().map(c -> (Chemical<?>) c));
    }

    private static java.util.Set<ResourceLocation> tags(Chemical<?> chemical) {
        return chemical.getTags().map(net.minecraft.tags.TagKey::location).collect(java.util.stream.Collectors.toSet());
    }

    /** A filter entry matches a chemical by its rules, or by the chemical inside it (a filled tank). */
    private static java.util.function.Predicate<ItemStack> matcher(ChemicalStack<?> chemical) {
        ResourceLocation id = chemical.getTypeRegistryName();
        java.util.Set<ResourceLocation> tags = tags(chemical.getType());
        return entry -> {
            if (entry.getItem() instanceof TagFilterItem) {
                return TagFilterItem.matches(entry, id, tags);
            }
            Handler held = inItem(entry);
            for (int t = 0; held != null && t < held.getChemicalTanks(); t++) {
                ChemicalStack<?> in = held.getChemicalInTank(t);
                if (!in.isEmpty() && in.getType() == chemical.getType()) {
                    return true;
                }
            }
            return false;
        };
    }

    /** Whether a filter entry is about chemicals at all. */
    private static boolean aboutChemicals(ItemStack entry) {
        if (entry.getItem() instanceof TagFilterItem) {
            if (CHEMICAL_RULES.size() > 512) {
                CHEMICAL_RULES.clear();
            }
            return CHEMICAL_RULES.computeIfAbsent(TagFilterItem.patterns(entry), p -> allChemicals()
                    .anyMatch(c -> TagFilterItem.matches(entry, c.getRegistryName(), tags(c))));
        }
        return inItem(entry) != null;
    }

    /**
     * The settings that apply to chemicals at this end. On an Omni pipe, a filter that only lists items or fluids
     * leaves chemicals alone, as it always has.
     */
    @Nullable
    private static EndConfig rules(Endpoint e) {
        EndConfig cfg = e.config();
        if (cfg == null || e.network().type() == PipeType.CHEMICAL || cfg.anyEntry(MekanismChemicals::aboutChemicals)) {
            return cfg;
        }
        return null;
    }

    private static Decision decide(@Nullable EndConfig rules, ChemicalStack<?> chemical) {
        return rules == null ? Decision.PASS : rules.decideWith(matcher(chemical));
    }

    private static boolean accepts(Endpoint out, ChemicalStack<?> chemical) {
        EndConfig rules = rules(out);
        return rules == null || rules.acceptsWith(matcher(chemical));
    }

    private static long held(Handler handler, ChemicalStack<?> chemical) {
        long have = 0;
        for (int t = 0; t < handler.getChemicalTanks(); t++) {
            ChemicalStack<?> in = handler.getChemicalInTank(t);
            if (!in.isEmpty() && in.getType() == chemical.getType()) {
                have += in.getAmount();
            }
        }
        return have;
    }

    /** Room under the stock limit, in mB. Only chemical pipes count chemicals; on Omni pipes it is for items and fluids. */
    private static long room(Endpoint out, Handler to, ChemicalStack<?> chemical) {
        EndConfig cfg = out.config();
        if (cfg == null || cfg.stock() == 0 || out.network().type() != PipeType.CHEMICAL) {
            return chemical.getAmount();
        }
        return Math.max(0, Math.min(chemical.getAmount(), cfg.stock() * 1000L - held(to, chemical)));
    }

    /** What may leave a source without touching what it should keep. */
    private static long spare(Endpoint src, Handler from, ChemicalStack<?> chemical) {
        if (src.reserve() == 0 || src.network().type() != PipeType.CHEMICAL) {
            return Long.MAX_VALUE;
        }
        return held(from, chemical) - src.reserve() * 1000L;
    }

    @Nullable
    @Override
    public ResourceLocation idOf(Object ingredient) {
        if (ingredient instanceof ChemicalStack<?> stack && !stack.isEmpty()) {
            return stack.getTypeRegistryName();
        }
        return ingredient instanceof Chemical<?> c ? c.getRegistryName() : null;
    }

    @Override
    public long pull(PipeNetwork net, Endpoint src, long amount) {
        Handler from = handler(src);
        if (from == null) {
            return 0;
        }
        EndConfig rules = rules(src);
        long moved = 0;
        // Tank by tank, so a filter can pick one chemical out of several.
        for (int t = 0; t < from.getChemicalTanks() && amount > 0; t++) {
            ChemicalStack<?> in = from.getChemicalInTank(t);
            if (in.isEmpty()) {
                continue;
            }
            Decision decision = decide(rules, in);
            long limit = Math.min(amount, spare(src, from, in));
            if (decision == Decision.BLOCK || limit <= 0) {
                continue;
            }
            long m;
            if (decision == Decision.VOID) {
                m = from.extractChemical(amount(in, limit), Action.EXECUTE).getAmount(); // deleted on purpose
            } else {
                m = send(net, src, from, from.extractChemical(amount(in, limit), Action.SIMULATE));
            }
            moved += m;
            amount -= m;
        }
        src.advance();
        return moved;
    }

    private static long send(PipeNetwork net, Endpoint src, Handler from, ChemicalStack<?> available) {
        long remaining = available.getAmount();
        long moved = 0;
        int n = net.outputs().size();
        for (int i = 0; i < n && remaining > 0; i++) {
            Endpoint dest = src.dest(i);
            if (dest.sameTarget(src)) {
                continue;
            }
            Handler to = handler(dest);
            if (to == null || !accepts(dest, available)) {
                continue;
            }
            long offered = room(dest, to, amount(available, remaining));
            if (offered <= 0) {
                continue;
            }
            long accepted = offered - to.insertChemical(amount(available, offered), Action.SIMULATE).getAmount();
            if (accepted <= 0) {
                continue;
            }
            ChemicalStack<?> taken = from.extractChemical(amount(available, accepted), Action.EXECUTE);
            if (taken.isEmpty()) {
                break;
            }
            ChemicalStack<?> left = to.insertChemical(taken, Action.EXECUTE);
            if (!left.isEmpty()) {
                from.insertChemical(left, Action.EXECUTE);
            }
            long done = taken.getAmount() - left.getAmount();
            dest.record(ResourceKind.CHEMICAL, done);
            moved += done;
            remaining -= done;
        }
        return moved;
    }

    @Override
    public LineReport.Status diagnose(PipeNetwork net, Endpoint src) {
        Handler from = handler(src);
        LineReport.Status worst = LineReport.Status.EMPTY;
        EndConfig rules = rules(src);
        for (int t = 0; from != null && t < from.getChemicalTanks(); t++) {
            ChemicalStack<?> in = from.getChemicalInTank(t);
            if (in.isEmpty()) {
                continue;
            }
            Decision d = decide(rules, in);
            if (d == Decision.BLOCK) {
                worst = LineReport.further(worst, LineReport.Status.FILTERED);
                continue;
            }
            if (spare(src, from, in) <= 0) {
                worst = LineReport.further(worst, LineReport.Status.RESERVED);
                continue;
            }
            ChemicalStack<?> offer = from.extractChemical(amount(in, Math.min(1000, in.getAmount())), Action.SIMULATE);
            if (offer.isEmpty()) {
                continue;
            }
            if (d == Decision.VOID) {
                return LineReport.Status.READY;
            }
            for (int i = 0; i < net.outputs().size(); i++) {
                Endpoint dest = net.outputs().get(i);
                Handler to = dest.sameTarget(src) ? null : handler(dest);
                if (to == null) {
                    continue;
                }
                if (!accepts(dest, offer)) {
                    worst = LineReport.further(worst, LineReport.Status.REFUSED);
                } else if (room(dest, to, offer) <= 0) {
                    worst = LineReport.further(worst, LineReport.Status.STOCKED);
                } else if (to.insertChemical(offer, Action.SIMULATE).getAmount() < offer.getAmount()) {
                    return LineReport.Status.READY;
                } else {
                    worst = LineReport.further(worst, LineReport.Status.FULL);
                }
            }
        }
        return worst;
    }

    /** Full: everything it already holds is topped up. An empty tank for another kind of chemical doesn't count as room. */
    @Override
    public boolean isFull(Endpoint out) {
        Handler to = handler(out);
        boolean full = false;
        for (int t = 0; to != null && t < to.getChemicalTanks(); t++) {
            long have = to.getChemicalInTank(t).getAmount();
            if (have >= to.getChemicalTankCapacity(t)) {
                full = true;
            } else if (have > 0) {
                return false;
            }
        }
        return full;
    }

    static ChemicalStack<?> route(PipeNetwork net, Endpoint from, ChemicalStack<?> stack, Action action) {
        net.refreshOutputs();
        int n = net.outputs().size();
        ChemicalStack<?> remaining = stack.copy();
        for (int i = 0; i < n && !remaining.isEmpty(); i++) {
            Endpoint dest = net.outputAt(0, i);
            if (dest.sameTarget(from)) {
                continue;
            }
            Handler to = handler(dest);
            if (to != null && accepts(dest, remaining)) {
                long before = remaining.getAmount();
                long offered = room(dest, to, remaining);
                if (offered <= 0) {
                    continue;
                }
                long back = to.insertChemical(amount(remaining, offered), action).getAmount();
                remaining = amount(remaining, before - offered + back);
                if (action.execute()) {
                    dest.record(ResourceKind.CHEMICAL, before - remaining.getAmount());
                }
            }
        }
        return remaining;
    }

    @Override
    public Object createInbound(PipeBlockEntity pipe, int type, Direction side) {
        return new Inbound(pipe, type, side);
    }

    @Nullable
    @Override
    public Object inbound(Object made, Capability<?> cap) {
        for (int i = 0; i < KINDS; i++) {
            if (CAPS[i] == cap) {
                return ((Inbound) made).doors[i];
            }
        }
        return null;
    }

    /** Accepts chemicals pushed into a pipe side set to Input. The four doors share one speed limit. */
    private static final class Inbound {
        private final PipeBlockEntity pipe;
        private final int type;
        private final Direction side;
        private long window = -1;
        private long used;
        final Object[] doors = {new GasDoor(this), new InfusionDoor(this), new PigmentDoor(this), new SlurryDoor(this)};

        Inbound(PipeBlockEntity pipe, int type, Direction side) {
            this.pipe = pipe;
            this.type = type;
            this.side = side;
        }

        ChemicalStack<?> insert(ChemicalStack<?> stack, Action action) {
            Endpoint e = pipe.isRemoved() ? null : pipe.endpoint(type, side);
            if (e == null || stack.isEmpty()) {
                return stack;
            }
            if (!e.active()) {
                return stack; // held off by redstone
            }
            Decision decision = decide(rules(e), stack);
            if (decision == Decision.BLOCK) {
                return stack;
            }
            long now = e.level().getGameTime();
            if (now != window) {
                window = now;
                used = 0;
            }
            long allowed = Math.min(stack.getAmount(), pipe.endTier(type, side).chemicalPerTick() - used);
            if (allowed <= 0) {
                return stack;
            }
            long rest = decision == Decision.VOID ? 0 : route(e.network(), e, amount(stack, allowed), action).getAmount();
            long moved = allowed - rest;
            if (action.execute()) {
                used += moved;
                e.record(ResourceKind.CHEMICAL, moved);
            }
            return moved <= 0 ? stack : amount(stack, stack.getAmount() - moved);
        }
    }

    private abstract static class Door<C extends Chemical<C>, S extends ChemicalStack<C>> implements IChemicalHandler<C, S> {
        private final Inbound in;

        Door(Inbound in) {
            this.in = in;
        }

        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public S getChemicalInTank(int tank) {
            return getEmptyStack();
        }

        @Override
        public void setChemicalInTank(int tank, S stack) {
        }

        @Override
        public long getTankCapacity(int tank) {
            return in.pipe.endTier(in.type, in.side).chemicalPerTick();
        }

        @Override
        public boolean isValid(int tank, S stack) {
            return in.pipe.endpoint(in.type, in.side) != null;
        }

        @Override
        public S insertChemical(int tank, S stack, Action action) {
            return (S) in.insert(stack, action);
        }

        @Override
        public S extractChemical(int tank, long amount, Action action) {
            return getEmptyStack();
        }
    }

    private static final class GasDoor extends Door<Gas, GasStack> implements IGasHandler {
        GasDoor(Inbound in) {
            super(in);
        }
    }

    private static final class InfusionDoor extends Door<InfuseType, InfusionStack> implements IInfusionHandler {
        InfusionDoor(Inbound in) {
            super(in);
        }
    }

    private static final class PigmentDoor extends Door<Pigment, PigmentStack> implements IPigmentHandler {
        PigmentDoor(Inbound in) {
            super(in);
        }
    }

    private static final class SlurryDoor extends Door<Slurry, SlurryStack> implements ISlurryHandler {
        SlurryDoor(Inbound in) {
            super(in);
        }
    }
}
