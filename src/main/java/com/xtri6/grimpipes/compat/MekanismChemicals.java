package com.xtri6.grimpipes.compat;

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

import mekanism.api.Action;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Mekanism chemical transport (gases, infuse types, pigments, slurries). Only loaded with Mekanism. */
final class MekanismChemicals implements Chemicals.Bridge {
    /** Same name and type as Mekanism's own capability, so NeoForge hands back the same instance. */
    static final BlockCapability<IChemicalHandler, Direction> CHEMICAL = BlockCapability.createSided(
            ResourceLocation.fromNamespaceAndPath("mekanism", "chemical_handler"), IChemicalHandler.class);

    @Override
    public boolean hasHandler(ServerLevel level, BlockPos pos, Direction side) {
        return level.getCapability(CHEMICAL, pos, side) != null;
    }

    @SuppressWarnings("unchecked")
    @Nullable
    private static IChemicalHandler handler(Endpoint e) {
        if (!e.targetLoaded()) {
            return null;
        }
        if (e.chemicalCache == null) {
            e.chemicalCache = BlockCapabilityCache.create(CHEMICAL, e.level(), e.target(), e.side().getOpposite());
        }
        IChemicalHandler now = ((BlockCapabilityCache<IChemicalHandler, Direction>) e.chemicalCache).getCapability();
        return now == null ? null : new Careful(now, e);
    }

    /** Skips a machine that throws instead of crashing, and never believes an impossible answer. */
    private record Careful(IChemicalHandler in, Endpoint end) implements IChemicalHandler {
        private <T> T call(T bad, java.util.function.Supplier<T> call) {
            try {
                T got = call.get();
                return got == null ? bad : got;
            } catch (RuntimeException | LinkageError | StackOverflowError e) {
                end.fault(e);
                return bad;
            }
        }

        private static ChemicalStack left(ChemicalStack offered, ChemicalStack left) {
            return left.getAmount() > offered.getAmount() ? offered : left;
        }

        private static ChemicalStack got(long asked, ChemicalStack got, Action action) {
            return action.simulate() && got.getAmount() > asked ? got.copyWithAmount(asked) : got;
        }

        @Override
        public int getChemicalTanks() {
            return Math.max(0, call(0, in::getChemicalTanks));
        }

        @Override
        public ChemicalStack getChemicalInTank(int tank) {
            return call(ChemicalStack.EMPTY, () -> in.getChemicalInTank(tank));
        }

        @Override
        public void setChemicalInTank(int tank, ChemicalStack stack) {
        }

        @Override
        public long getChemicalTankCapacity(int tank) {
            return call(0L, () -> in.getChemicalTankCapacity(tank));
        }

        @Override
        public boolean isValid(int tank, ChemicalStack stack) {
            return call(false, () -> in.isValid(tank, stack));
        }

        @Override
        public ChemicalStack insertChemical(int tank, ChemicalStack stack, Action action) {
            return left(stack, call(stack, () -> in.insertChemical(tank, stack.copy(), action)));
        }

        @Override
        public ChemicalStack insertChemical(ChemicalStack stack, Action action) {
            return left(stack, call(stack, () -> in.insertChemical(stack.copy(), action)));
        }

        @Override
        public ChemicalStack extractChemical(int tank, long n, Action action) {
            return got(n, call(ChemicalStack.EMPTY, () -> in.extractChemical(tank, n, action)), action);
        }

        @Override
        public ChemicalStack extractChemical(long n, Action action) {
            return got(n, call(ChemicalStack.EMPTY, () -> in.extractChemical(n, action)), action);
        }

        @Override
        public ChemicalStack extractChemical(ChemicalStack want, Action action) {
            return got(want.getAmount(), call(ChemicalStack.EMPTY, () -> in.extractChemical(want.copy(), action)), action);
        }
    }

    // ---- Held chemicals ----

    @Override
    public net.minecraft.nbt.Tag save(Object stack, net.minecraft.core.HolderLookup.Provider registries) {
        return ((ChemicalStack) stack).save(registries);
    }

    @Nullable
    @Override
    public Object load(net.minecraft.nbt.Tag tag, net.minecraft.core.HolderLookup.Provider registries) {
        return ChemicalStack.parse(registries, tag).orElse(null);
    }

    private static void hold(Endpoint src, ChemicalStack stack) {
        var list = src.hold().chemicals;
        for (int i = 0; i < list.size(); i++) {
            ChemicalStack in = (ChemicalStack) list.get(i);
            if (in.is(stack.getChemical())) {
                list.set(i, in.copyWithAmount(in.getAmount() + stack.getAmount()));
                src.heldChanged();
                return;
            }
        }
        list.add(stack.copy());
        src.heldChanged();
    }

    @Override
    public void giveBack(Endpoint src) {
        IChemicalHandler from = handler(src);
        if (from == null) {
            return;
        }
        src.held().chemicals.replaceAll(o -> from.insertChemical((ChemicalStack) o, Action.EXECUTE));
        src.held().chemicals.removeIf(o -> ((ChemicalStack) o).isEmpty());
        src.heldChanged();
    }

    private static long deliverHeld(PipeNetwork net, Endpoint src) {
        var waiting = new java.util.ArrayList<>(src.held().chemicals);
        src.held().chemicals.clear();
        long moved = 0;
        for (Object o : waiting) {
            ChemicalStack stack = (ChemicalStack) o;
            long m = send(net, src, null, stack);
            moved += m;
            if (m < stack.getAmount()) {
                hold(src, stack.copyWithAmount(stack.getAmount() - m));
            }
        }
        src.heldChanged();
        src.advance();
        return moved;
    }

    // ---- Filters ----

    private static final net.neoforged.neoforge.capabilities.ItemCapability<IChemicalHandler, Void> ITEM_CHEMICAL =
            net.neoforged.neoforge.capabilities.ItemCapability.createVoid(
                    ResourceLocation.fromNamespaceAndPath("mekanism", "chemical_handler"), IChemicalHandler.class);
    /** Tag Filter rules -> whether they match any chemical at all. */
    private static final java.util.Map<String, Boolean> CHEMICAL_RULES = new java.util.concurrent.ConcurrentHashMap<>();

    private static java.util.Set<ResourceLocation> tags(mekanism.api.chemical.Chemical chemical) {
        return chemical.getTags().map(net.minecraft.tags.TagKey::location).collect(java.util.stream.Collectors.toSet());
    }

    /** A filter entry matches a chemical by its rules, or by the chemical inside it (a filled tank). */
    private static java.util.function.Predicate<ItemStack> matcher(ChemicalStack chemical) {
        ResourceLocation id = chemical.getTypeRegistryName();
        java.util.Set<ResourceLocation> tags = tags(chemical.getChemical());
        return entry -> {
            if (entry.getItem() instanceof TagFilterItem) {
                return TagFilterItem.matches(entry, id, tags);
            }
            IChemicalHandler held = entry.getCapability(ITEM_CHEMICAL);
            for (int t = 0; held != null && t < held.getChemicalTanks(); t++) {
                ChemicalStack in = held.getChemicalInTank(t);
                if (!in.isEmpty() && in.is(chemical.getChemical())) {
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
            return CHEMICAL_RULES.computeIfAbsent(TagFilterItem.patterns(entry), p -> mekanism.api.MekanismAPI.CHEMICAL_REGISTRY.stream()
                    .anyMatch(c -> TagFilterItem.matches(entry, mekanism.api.MekanismAPI.CHEMICAL_REGISTRY.getKey(c), tags(c))));
        }
        return entry.getCapability(ITEM_CHEMICAL) != null;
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

    private static Decision decide(@Nullable EndConfig rules, ChemicalStack chemical) {
        return rules == null ? Decision.PASS : rules.decideWith(matcher(chemical));
    }

    private static boolean accepts(Endpoint out, ChemicalStack chemical) {
        EndConfig rules = rules(out);
        return rules == null || rules.acceptsWith(matcher(chemical));
    }

    private static long held(IChemicalHandler handler, ChemicalStack chemical) {
        long have = 0;
        for (int t = 0; t < handler.getChemicalTanks(); t++) {
            ChemicalStack in = handler.getChemicalInTank(t);
            if (!in.isEmpty() && in.is(chemical.getChemical())) {
                have += in.getAmount();
            }
        }
        return have;
    }

    /** Room under the stock limit, in mB. Only chemical pipes count chemicals; on Omni pipes it is for items and fluids. */
    private static long room(Endpoint out, IChemicalHandler to, ChemicalStack chemical) {
        EndConfig cfg = out.config();
        if (cfg == null || cfg.stock() == 0 || out.network().type() != PipeType.CHEMICAL) {
            return chemical.getAmount();
        }
        return Math.max(0, Math.min(chemical.getAmount(), cfg.stock() * 1000L - held(to, chemical)));
    }

    /** What may leave a source without touching what it should keep. */
    private static long spare(Endpoint src, IChemicalHandler from, ChemicalStack chemical) {
        if (src.reserve() == 0 || src.network().type() != PipeType.CHEMICAL) {
            return Long.MAX_VALUE;
        }
        return held(from, chemical) - src.reserve() * 1000L;
    }

    @Nullable
    @Override
    public ResourceLocation idOf(Object ingredient) {
        if (ingredient instanceof ChemicalStack stack && !stack.isEmpty()) {
            return stack.getTypeRegistryName();
        }
        return ingredient instanceof mekanism.api.chemical.Chemical c ? mekanism.api.MekanismAPI.CHEMICAL_REGISTRY.getKey(c) : null;
    }

    @Override
    public long pull(PipeNetwork net, Endpoint src, long amount) {
        if (src.holds(ResourceKind.CHEMICAL)) {
            return deliverHeld(net, src);
        }
        IChemicalHandler from = handler(src);
        if (from == null) {
            return 0;
        }
        EndConfig rules = rules(src);
        long moved = 0;
        // Tank by tank, so a filter can pick one chemical out of several.
        for (int t = 0; t < from.getChemicalTanks() && amount > 0 && !src.holds(ResourceKind.CHEMICAL); t++) {
            ChemicalStack in = from.getChemicalInTank(t);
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
                m = from.extractChemical(in.copyWithAmount(limit), Action.EXECUTE).getAmount(); // deleted on purpose
            } else {
                m = send(net, src, from, from.extractChemical(in.copyWithAmount(limit), Action.SIMULATE));
            }
            moved += m;
            amount -= m;
        }
        src.advance();
        return moved;
    }

    /** Without {@code from}, the stack is already in hand and the caller keeps what isn't delivered. */
    private static long send(PipeNetwork net, Endpoint src, @Nullable IChemicalHandler from, ChemicalStack available) {
        long remaining = available.getAmount();
        long moved = 0;
        int n = net.outputs().size();
        for (int i = 0; i < n && remaining > 0; i++) {
            Endpoint dest = src.dest(i);
            if (dest.sameTarget(src)) {
                continue;
            }
            IChemicalHandler to = handler(dest);
            if (to == null || !accepts(dest, available)) {
                continue;
            }
            long offered = room(dest, to, available.copyWithAmount(remaining));
            if (offered <= 0) {
                continue;
            }
            long accepted = offered - to.insertChemical(available.copyWithAmount(offered), Action.SIMULATE).getAmount();
            if (accepted <= 0) {
                continue;
            }
            ChemicalStack taken = from == null ? available.copyWithAmount(accepted)
                    : from.extractChemical(available.copyWithAmount(accepted), Action.EXECUTE);
            if (taken.isEmpty()) {
                break;
            }
            ChemicalStack left = to.insertChemical(taken, Action.EXECUTE);
            long done = taken.getAmount() - left.getAmount();
            dest.record(ResourceKind.CHEMICAL, done);
            moved += done;
            remaining -= done;
            if (!left.isEmpty() && from != null) {
                hold(src, left);
                break;
            }
        }
        return moved;
    }

    @Override
    public LineReport.Status diagnose(PipeNetwork net, Endpoint src) {
        IChemicalHandler from = handler(src);
        LineReport.Status worst = LineReport.Status.EMPTY;
        EndConfig rules = rules(src);
        for (int t = 0; from != null && t < from.getChemicalTanks(); t++) {
            ChemicalStack in = from.getChemicalInTank(t);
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
            ChemicalStack offer = from.extractChemical(in.copyWithAmount(Math.min(1000, in.getAmount())), Action.SIMULATE);
            if (offer.isEmpty()) {
                continue;
            }
            if (d == Decision.VOID) {
                return LineReport.Status.READY;
            }
            for (int i = 0; i < net.outputs().size(); i++) {
                Endpoint dest = net.outputs().get(i);
                IChemicalHandler to = dest.sameTarget(src) ? null : handler(dest);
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

    @Override
    public boolean isFull(Endpoint out) {
        IChemicalHandler to = handler(out);
        if (to == null || to.getChemicalTanks() == 0) {
            return false;
        }
        for (int t = 0; t < to.getChemicalTanks(); t++) {
            if (to.getChemicalInTank(t).getAmount() < to.getChemicalTankCapacity(t)) {
                return false;
            }
        }
        return true;
    }

    /** Chemicals pushed into an Input end. Keeps offering until it's all gone or nobody takes more. */
    static long route(PipeNetwork net, Endpoint from, ChemicalStack stack) {
        net.refreshOutputs();
        long total = 0;
        long before = -1;
        for (int round = 0; total < stack.getAmount() && total != before && net.mayRepeat(round); round++) {
            before = total;
            for (int i = 0; i < net.outputs().size() && total < stack.getAmount(); i++) {
                Endpoint dest = net.outputAt(0, i);
                IChemicalHandler to = dest.sameTarget(from) ? null : handler(dest);
                if (to == null || !accepts(dest, stack)) {
                    continue;
                }
                long offered = room(dest, to, stack.copyWithAmount(stack.getAmount() - total));
                if (offered <= 0) {
                    continue;
                }
                long done = offered - to.insertChemical(stack.copyWithAmount(offered), Action.EXECUTE).getAmount();
                dest.record(ResourceKind.CHEMICAL, done);
                total += done;
            }
        }
        return total;
    }

    /** How much would fit this tick. A tank that takes some of it is counted for repeat calls too. */
    static long fits(PipeNetwork net, Endpoint from, ChemicalStack stack) {
        net.refreshOutputs();
        long total = 0;
        for (int i = 0; i < net.outputs().size() && total < stack.getAmount(); i++) {
            Endpoint dest = net.outputAt(0, i);
            IChemicalHandler to = dest.sameTarget(from) ? null : handler(dest);
            if (to == null || !accepts(dest, stack)) {
                continue;
            }
            long ask = room(dest, to, stack.copyWithAmount(stack.getAmount() - total));
            if (ask <= 0) {
                continue;
            }
            long takes = ask - to.insertChemical(stack.copyWithAmount(ask), Action.SIMULATE).getAmount();
            if (takes > 0 && takes < ask) {
                long space = 0;
                for (int t = 0; t < to.getChemicalTanks(); t++) {
                    ChemicalStack in = to.getChemicalInTank(t);
                    if (to.isValid(t, stack) && (in.isEmpty() || in.is(stack.getChemical()))) {
                        space = Math.max(space, to.getChemicalTankCapacity(t) - in.getAmount());
                    }
                }
                takes = Math.max(takes, Math.min(Math.min(ask, space), takes * PipeNetwork.MAX_ROUNDS));
            }
            total += takes;
        }
        return total;
    }

    @Override
    public Object createInbound(PipeBlockEntity pipe, int type, Direction side) {
        return new Inbound(pipe, type, side);
    }

    @Override
    public void registerCapabilities(RegisterCapabilitiesEvent event, BlockEntityType<PipeBlockEntity> type) {
        event.registerBlockEntity(CHEMICAL, type, (be, side) -> (IChemicalHandler) be.inboundChemicals(side));
    }

    /** Accepts chemicals pushed into a pipe side set to Input. */
    private static final class Inbound implements IChemicalHandler {
        private final PipeBlockEntity pipe;
        private final int type;
        private final Direction side;
        private long window = -1;
        private long used;

        Inbound(PipeBlockEntity pipe, int type, Direction side) {
            this.pipe = pipe;
            this.type = type;
            this.side = side;
        }

        @Override
        public int getChemicalTanks() {
            return 1;
        }

        @Override
        public ChemicalStack getChemicalInTank(int tank) {
            return ChemicalStack.EMPTY;
        }

        @Override
        public void setChemicalInTank(int tank, ChemicalStack stack) {
        }

        @Override
        public long getChemicalTankCapacity(int tank) {
            return pipe.endTier(type, side).chemicalPerTick();
        }

        @Override
        public boolean isValid(int tank, ChemicalStack stack) {
            return pipe.endpoint(type, side) != null;
        }

        @Override
        public ChemicalStack insertChemical(int tank, ChemicalStack stack, Action action) {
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
            long moved = allowed;
            if (decision != Decision.VOID) {
                ChemicalStack kept = e.holds(ResourceKind.CHEMICAL) ? (ChemicalStack) e.held().chemicals.get(0) : ChemicalStack.EMPTY;
                if (!kept.isEmpty() && !kept.is(stack.getChemical())) {
                    return stack; // another chemical is still waiting to go out
                }
                moved = e.push(ResourceKind.CHEMICAL, allowed, action.simulate(), new Endpoint.Goods() {
                    @Override
                    public long held() {
                        return kept.getAmount();
                    }

                    @Override
                    public void setHeld(long amount) {
                        if (amount != kept.getAmount()) {
                            e.hold().chemicals.remove(kept);
                            if (amount > 0) {
                                e.hold().chemicals.add(0, stack.copyWithAmount(amount));
                            }
                            e.heldChanged();
                        }
                    }

                    @Override
                    public long room(long amount) {
                        return fits(e.network(), e, stack.copyWithAmount(amount));
                    }

                    @Override
                    public long route(long amount) {
                        return MekanismChemicals.route(e.network(), e, stack.copyWithAmount(amount));
                    }
                });
            }
            if (action.execute()) {
                used += moved;
                e.record(ResourceKind.CHEMICAL, moved);
            }
            return moved <= 0 ? stack : stack.copyWithAmount(stack.getAmount() - moved);
        }

        @Override
        public ChemicalStack extractChemical(int tank, long amount, Action action) {
            return ChemicalStack.EMPTY;
        }
    }
}
