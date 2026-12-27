package com.xtri6.grimpipes.gametest;

import java.util.HashMap;
import java.util.Map;

import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.gas.GasStack;
import mekanism.api.chemical.gas.IGasHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

/** Dev only: emerald blocks act as four-tank chemical stores in game tests. */
public final class TestChemicals implements IGasHandler {
    static final Map<BlockPos, TestChemicals> AT = new HashMap<>();
    private final GasStack[] tanks = {GasStack.EMPTY, GasStack.EMPTY, GasStack.EMPTY, GasStack.EMPTY};

    private static final Capability<IGasHandler> GAS = CapabilityManager.get(new CapabilityToken<>() { });

    static Object at(Capability<?> cap, BlockPos pos) {
        return cap == GAS ? AT.computeIfAbsent(pos, p -> new TestChemicals()) : null;
    }

    private static GasStack with(GasStack s, long amount) {
        return new GasStack(s, amount);
    }

    static GasStack of(String id, long amount) {
        return new GasStack(MekanismAPI.gasRegistry().getValue(new ResourceLocation("mekanism", id)), amount);
    }

    long count(String id) {
        long n = 0;
        for (GasStack s : tanks) {
            n += !s.isEmpty() && s.getTypeRegistryName().getPath().equals(id) ? s.getAmount() : 0;
        }
        return n;
    }

    @Override public int getTanks() { return tanks.length; }
    @Override public GasStack getChemicalInTank(int t) { return tanks[t]; }
    @Override public void setChemicalInTank(int t, GasStack s) { tanks[t] = s; }
    @Override public long getTankCapacity(int t) { return 64_000; }
    @Override public boolean isValid(int t, GasStack s) { return true; }

    @Override
    public GasStack insertChemical(int t, GasStack s, Action action) {
        // Only into a tank that already holds it, or the first empty one.
        for (int i = 0; i < tanks.length; i++) {
            boolean same = !tanks[i].isEmpty() && tanks[i].getType() == s.getType();
            if (same && i != t) {
                return s;
            }
            if (same) {
                break;
            }
        }
        if (s.isEmpty() || !tanks[t].isEmpty() && tanks[t].getType() != s.getType()) {
            return s;
        }
        long move = Math.min(s.getAmount(), 64_000 - tanks[t].getAmount());
        if (action.execute() && move > 0) {
            tanks[t] = with(s, tanks[t].getAmount() + move);
        }
        return move >= s.getAmount() ? GasStack.EMPTY : with(s, s.getAmount() - move);
    }

    @Override
    public GasStack extractChemical(int t, long amount, Action action) {
        long move = Math.min(amount, tanks[t].getAmount());
        if (move <= 0) {
            return GasStack.EMPTY;
        }
        GasStack out = with(tanks[t], move);
        if (action.execute()) {
            tanks[t] = move == tanks[t].getAmount() ? GasStack.EMPTY : with(tanks[t], tanks[t].getAmount() - move);
        }
        return out;
    }
}
