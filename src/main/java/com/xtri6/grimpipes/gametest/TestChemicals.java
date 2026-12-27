package com.xtri6.grimpipes.gametest;

import java.util.HashMap;
import java.util.Map;

import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Dev only: emerald blocks act as four-tank chemical stores in game tests. */
public final class TestChemicals implements IChemicalHandler {
    static final Map<BlockPos, TestChemicals> AT = new HashMap<>();
    private final ChemicalStack[] tanks = {ChemicalStack.EMPTY, ChemicalStack.EMPTY, ChemicalStack.EMPTY, ChemicalStack.EMPTY};

    static void register(RegisterCapabilitiesEvent event) {
        event.registerBlock(BlockCapability.createSided(ResourceLocation.fromNamespaceAndPath("mekanism", "chemical_handler"), IChemicalHandler.class),
                (level, pos, state, be, side) -> level.isClientSide ? null : AT.computeIfAbsent(pos.immutable(), p -> new TestChemicals()), Blocks.EMERALD_BLOCK);
    }

    static ChemicalStack of(String id, long amount) {
        return new ChemicalStack(MekanismAPI.CHEMICAL_REGISTRY.get(ResourceLocation.fromNamespaceAndPath("mekanism", id)), amount);
    }

    long count(String id) {
        long n = 0;
        for (ChemicalStack s : tanks) {
            n += !s.isEmpty() && s.getTypeRegistryName().getPath().equals(id) ? s.getAmount() : 0;
        }
        return n;
    }

    @Override public int getChemicalTanks() { return tanks.length; }
    @Override public ChemicalStack getChemicalInTank(int t) { return tanks[t]; }
    @Override public void setChemicalInTank(int t, ChemicalStack s) { tanks[t] = s; }
    @Override public long getChemicalTankCapacity(int t) { return 64_000; }
    @Override public boolean isValid(int t, ChemicalStack s) { return true; }

    @Override
    public ChemicalStack insertChemical(int t, ChemicalStack s, Action action) {
        // Only into a tank that already holds it, or the first empty one.
        for (int i = 0; i < tanks.length; i++) {
            boolean same = !tanks[i].isEmpty() && tanks[i].is(s.getChemical());
            if (same && i != t) {
                return s;
            }
            if (same) {
                break;
            }
        }
        if (s.isEmpty() || !tanks[t].isEmpty() && !tanks[t].is(s.getChemical())) {
            return s;
        }
        long move = Math.min(s.getAmount(), 64_000 - tanks[t].getAmount());
        if (action.execute() && move > 0) {
            tanks[t] = s.copyWithAmount(tanks[t].getAmount() + move);
        }
        return move >= s.getAmount() ? ChemicalStack.EMPTY : s.copyWithAmount(s.getAmount() - move);
    }

    @Override
    public ChemicalStack extractChemical(int t, long amount, Action action) {
        long move = Math.min(amount, tanks[t].getAmount());
        if (move <= 0) {
            return ChemicalStack.EMPTY;
        }
        ChemicalStack out = tanks[t].copyWithAmount(move);
        if (action.execute()) {
            tanks[t] = move == tanks[t].getAmount() ? ChemicalStack.EMPTY : tanks[t].copyWithAmount(tanks[t].getAmount() - move);
        }
        return out;
    }
}
