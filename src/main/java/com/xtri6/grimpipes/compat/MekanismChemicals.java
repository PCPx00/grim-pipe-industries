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
        return ((BlockCapabilityCache<IChemicalHandler, Direction>) e.chemicalCache).getCapability();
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
        IChemicalHandler from = handler(src);
        if (from == null) {
            return 0;
        }
        EndConfig rules = rules(src);
        long moved = 0;
        // Tank by tank, so a filter can pick one chemical out of several.
        for (int t = 0; t < from.getChemicalTanks() && amount > 0; t++) {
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

    private static long send(PipeNetwork net, Endpoint src, IChemicalHandler from, ChemicalStack available) {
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
            ChemicalStack taken = from.extractChemical(available.copyWithAmount(accepted), Action.EXECUTE);
            if (taken.isEmpty()) {
                break;
            }
            ChemicalStack left = to.insertChemical(taken, Action.EXECUTE);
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

    static ChemicalStack route(PipeNetwork net, Endpoint from, ChemicalStack stack, Action action) {
        net.refreshOutputs();
        int n = net.outputs().size();
        ChemicalStack remaining = stack.copy();
        for (int i = 0; i < n && !remaining.isEmpty(); i++) {
            Endpoint dest = net.outputAt(0, i);
            if (dest.sameTarget(from)) {
                continue;
            }
            IChemicalHandler to = handler(dest);
            if (to != null && accepts(dest, remaining)) {
                long before = remaining.getAmount();
                long offered = room(dest, to, remaining);
                if (offered <= 0) {
                    continue;
                }
                long back = to.insertChemical(remaining.copyWithAmount(offered), action).getAmount();
                remaining = remaining.copyWithAmount(before - offered + back);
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
            ChemicalStack rest = decision == Decision.VOID ? ChemicalStack.EMPTY : route(e.network(), e, stack.copyWithAmount(allowed), action);
            long moved = allowed - rest.getAmount();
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
