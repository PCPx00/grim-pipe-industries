package com.xtri6.grimpipes.gametest;

import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

import com.xtri6.grimpipes.pipe.ResourceKind;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/** Dev-only: a made-up machine with random bad habits, standing in for every mod we haven't tried. */
public final class OddMachine implements IEnergyStorage, IFluidHandler, IItemHandler {
    public static final Map<BlockPos, OddMachine> AT = new ConcurrentHashMap<>();

    final ResourceKind kind;
    final boolean source;
    long cap = Long.MAX_VALUE / 4;
    /** Made (source) or used up (sink) every {@code every} ticks. */
    long flow;
    int every = 1;
    /** Most it moves each time it's asked. */
    long perCall = Long.MAX_VALUE;
    /** Most it moves in a tick, without ever saying so. */
    long perTick = Long.MAX_VALUE;
    /** Only whole multiples (buckets). */
    long unit = 1;
    /** Says yes to everything when asked first. */
    boolean lies;
    /** Answers questions with nonsense. */
    boolean nonsense;
    /** Takes back what it gave out. */
    boolean refunds;
    /** Can't be pulled from; pushes instead. 1 = reads the answer, 2 = trusts the first answer blindly. */
    int pushes;
    /** Pushes, but can be pulled from as well. */
    boolean both;
    /** Only understands "how much", not "how much of this". */
    boolean bluntDrain;
    /** Throws an error one time in this many. */
    int throwsEvery;

    long have;
    /** Net amount that left the source or arrived in the sink. */
    long total;
    private long tick;
    private long thisTick;
    private final Random rnd;

    OddMachine(ResourceKind kind, boolean source, long seed) {
        this.kind = kind;
        this.source = source;
        this.rnd = new Random(seed);
    }

    void tick(long now) {
        tick = now;
        thisTick = 0;
        if (now % every == 0) {
            have = source ? Math.min(cap, have + flow) : Math.max(0, have - flow);
        }
    }

    private void maybeThrow() {
        if (throwsEvery > 0 && rnd.nextInt(throwsEvery) == 0) {
            throw new IllegalStateException("odd machine (this is part of the test)");
        }
    }

    long in(long n, boolean sim) {
        maybeThrow();
        if (source) {
            if (!refunds || n <= 0) {
                return 0;
            }
            if (!sim) {
                have += n;
                total -= n;
            }
            return n;
        }
        if (sim && lies) {
            return n;
        }
        long m = Math.max(0, Math.min(Math.min(n, perCall), cap - have));
        if (!sim) {
            m = Math.max(0, Math.min(m, perTick - thisTick));
        }
        m -= m % unit;
        if (!sim) {
            have += m;
            total += m;
            thisTick += m;
        }
        return m;
    }

    long out(long n, boolean sim) {
        maybeThrow();
        if (!source || pushes > 0 && !both) {
            return 0;
        }
        if (sim && lies) {
            return Math.min(n, Math.max(have, 0));
        }
        long m = Math.max(0, Math.min(Math.min(n, perCall), have));
        if (!sim) {
            m = Math.max(0, Math.min(m, perTick - thisTick));
        }
        m -= m % unit;
        if (!sim) {
            have -= m;
            total += m;
            thisTick += m;
        }
        return m;
    }

    private int say(long m, boolean sim) {
        if (sim && nonsense && rnd.nextInt(4) == 0) {
            return rnd.nextBoolean() ? -5 : (int) Math.min(Integer.MAX_VALUE, m * 3 + 7);
        }
        return (int) m;
    }

    // ---- Energy ----
    @Override public int receiveEnergy(int n, boolean sim) { return say(in(n, sim), sim); }
    @Override public int extractEnergy(int n, boolean sim) { return say(out(n, sim), sim); }
    @Override public int getEnergyStored() { return (int) Math.min(Integer.MAX_VALUE, have); }
    @Override public int getMaxEnergyStored() { return (int) Math.min(Integer.MAX_VALUE, cap); }
    @Override public boolean canExtract() { return source && (pushes == 0 || both); }
    @Override public boolean canReceive() { return !source || refunds; }

    // ---- Fluids ----
    @Override public int getTanks() { return 1; }
    @Override public FluidStack getFluidInTank(int t) { return have <= 0 ? FluidStack.EMPTY : new FluidStack(Fluids.WATER, getEnergyStored()); }
    @Override public int getTankCapacity(int t) { return getMaxEnergyStored(); }
    @Override public boolean isFluidValid(int t, FluidStack s) { return s.is(Fluids.WATER); }
    @Override public int fill(FluidStack s, FluidAction a) { return s.is(Fluids.WATER) ? say(in(s.getAmount(), a.simulate()), a.simulate()) : 0; }
    @Override public FluidStack drain(FluidStack s, FluidAction a) { return bluntDrain || !s.is(Fluids.WATER) ? FluidStack.EMPTY : drain(s.getAmount(), a); }
    @Override public FluidStack drain(int n, FluidAction a) {
        int m = (int) out(n, a.simulate());
        return m <= 0 ? FluidStack.EMPTY : new FluidStack(Fluids.WATER, m);
    }

    // ---- Items ----
    @Override public int getSlots() { return 1; }
    @Override public ItemStack getStackInSlot(int s) { return have <= 0 ? ItemStack.EMPTY : new ItemStack(Items.COBBLESTONE, getEnergyStored()); }
    @Override public int getSlotLimit(int s) { return getMaxEnergyStored(); }
    @Override public boolean isItemValid(int s, ItemStack st) { return true; }
    @Override public ItemStack insertItem(int s, ItemStack st, boolean sim) {
        int m = (int) in(st.getCount(), sim);
        return st.copyWithCount(st.getCount() - m);
    }
    @Override public ItemStack extractItem(int s, int n, boolean sim) {
        int m = (int) out(n, sim);
        return m <= 0 ? ItemStack.EMPTY : new ItemStack(Items.COBBLESTONE, m);
    }

    @Override
    public String toString() {
        return (source ? "source" : "sink") + "{flow=" + flow + "/" + every + "t cap=" + cap + " perCall=" + perCall + " perTick=" + perTick + " unit=" + unit
                + (lies ? " lies" : "") + (nonsense ? " nonsense" : "") + (refunds ? " refunds" : "") + (pushes > 0 ? " pushes" + pushes + (both ? "+pull" : "") : "")
                + (bluntDrain ? " blunt" : "") + (throwsEvery > 0 ? " throws" : "") + " have=" + have + " total=" + total + "}";
    }
}
