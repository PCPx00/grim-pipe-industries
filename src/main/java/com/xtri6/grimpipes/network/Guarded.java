package com.xtri6.grimpipes.network;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Wrappers around other mods' machines. An error inside one skips that machine for a while instead of crashing the
 * server, and impossible answers (less than nothing, more than was offered) are corrected.
 */
final class Guarded {
    private Guarded() {
    }

    /** Runs a call into another mod; {@code bad} is the answer when it throws. */
    interface Call<T> {
        T run();
    }

    static <T> T call(Endpoint end, T bad, Call<T> call) {
        try {
            T got = call.run();
            return got == null ? bad : got;
        } catch (RuntimeException | LinkageError | StackOverflowError e) {
            end.fault(e);
            return bad;
        }
    }

    static final class Energy implements IEnergyStorage {
        final IEnergyStorage in;
        private final Endpoint end;

        Energy(IEnergyStorage in, Endpoint end) {
            this.in = in;
            this.end = end;
        }

        @Override
        public int receiveEnergy(int n, boolean simulate) {
            return n <= 0 ? 0 : Math.max(0, Math.min(n, call(end, 0, () -> in.receiveEnergy(n, simulate))));
        }

        @Override
        public int extractEnergy(int n, boolean simulate) {
            int got = n <= 0 ? 0 : Math.max(0, call(end, 0, () -> in.extractEnergy(n, simulate)));
            return simulate ? Math.min(n, got) : got; // what really came out is never thrown away
        }

        @Override
        public int getEnergyStored() {
            return call(end, 0, in::getEnergyStored);
        }

        @Override
        public int getMaxEnergyStored() {
            return call(end, 0, in::getMaxEnergyStored);
        }

        @Override
        public boolean canExtract() {
            return call(end, false, in::canExtract);
        }

        @Override
        public boolean canReceive() {
            return call(end, false, in::canReceive);
        }
    }

    static final class Items implements IItemHandler {
        final IItemHandler in;
        private final Endpoint end;

        Items(IItemHandler in, Endpoint end) {
            this.in = in;
            this.end = end;
        }

        @Override
        public int getSlots() {
            return Math.max(0, call(end, 0, in::getSlots));
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return call(end, ItemStack.EMPTY, () -> in.getStackInSlot(slot));
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            ItemStack mine = stack.copy(); // some machines change the stack they are handed
            ItemStack left = call(end, mine, () -> in.insertItem(slot, stack.copy(), simulate));
            return left.getCount() > mine.getCount() ? mine : left;
        }

        @Override
        public ItemStack extractItem(int slot, int n, boolean simulate) {
            ItemStack got = n <= 0 ? ItemStack.EMPTY : call(end, ItemStack.EMPTY, () -> in.extractItem(slot, n, simulate));
            return simulate && got.getCount() > n ? got.copyWithCount(n) : got;
        }

        @Override
        public int getSlotLimit(int slot) {
            return call(end, 0, () -> in.getSlotLimit(slot));
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return call(end, false, () -> in.isItemValid(slot, stack));
        }
    }

    static final class Fluids implements IFluidHandler {
        final IFluidHandler in;
        private final Endpoint end;

        Fluids(IFluidHandler in, Endpoint end) {
            this.in = in;
            this.end = end;
        }

        @Override
        public int getTanks() {
            return Math.max(0, call(end, 0, in::getTanks));
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return call(end, FluidStack.EMPTY, () -> in.getFluidInTank(tank));
        }

        @Override
        public int getTankCapacity(int tank) {
            return call(end, 0, () -> in.getTankCapacity(tank));
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return call(end, false, () -> in.isFluidValid(tank, stack));
        }

        @Override
        public int fill(FluidStack stack, FluidAction action) {
            return stack.isEmpty() ? 0 : Math.max(0, Math.min(stack.getAmount(), call(end, 0, () -> in.fill(stack.copy(), action))));
        }

        @Override
        public FluidStack drain(FluidStack want, FluidAction action) {
            if (want.isEmpty()) {
                return FluidStack.EMPTY;
            }
            FluidStack got = call(end, FluidStack.EMPTY, () -> in.drain(want.copy(), action));
            if (got.isEmpty()) {
                // Some tanks only answer "how much", not "how much of this".
                FluidStack any = call(end, FluidStack.EMPTY, () -> in.drain(want.getAmount(), FluidAction.SIMULATE));
                if (!FluidStack.isSameFluidSameComponents(any, want)) {
                    return FluidStack.EMPTY;
                }
                got = action.simulate() ? any : call(end, FluidStack.EMPTY, () -> in.drain(want.getAmount(), FluidAction.EXECUTE));
            }
            return action.simulate() && got.getAmount() > want.getAmount() ? got.copyWithAmount(want.getAmount()) : got;
        }

        @Override
        public FluidStack drain(int n, FluidAction action) {
            return n <= 0 ? FluidStack.EMPTY : call(end, FluidStack.EMPTY, () -> in.drain(n, action));
        }
    }

    /** Held items as a source: what isn't placed simply stays. */
    static final class HeldItems implements IItemHandler {
        private final java.util.List<ItemStack> list;

        HeldItems(java.util.List<ItemStack> list) {
            this.list = list;
        }

        @Override
        public int getSlots() {
            return list.size();
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return list.get(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (!simulate) {
                ItemStack in = list.get(slot);
                list.set(slot, in.isEmpty() ? stack.copy() : in.copyWithCount(in.getCount() + stack.getCount()));
            }
            return ItemStack.EMPTY;
        }

        @Override
        public ItemStack extractItem(int slot, int n, boolean simulate) {
            ItemStack in = list.get(slot);
            int m = Math.min(n, in.getCount());
            ItemStack out = in.copyWithCount(m);
            if (!simulate) {
                list.set(slot, in.copyWithCount(in.getCount() - m));
            }
            return out;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 64;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return true;
        }
    }

    /** One held fluid as a source. */
    static final class HeldFluid implements IFluidHandler {
        private final FluidStack held;

        HeldFluid(FluidStack held) {
            this.held = held;
        }

        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return held;
        }

        @Override
        public int getTankCapacity(int tank) {
            return Integer.MAX_VALUE;
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return true;
        }

        @Override
        public int fill(FluidStack stack, FluidAction action) {
            if (action.execute()) {
                back += stack.getAmount();
            }
            return stack.getAmount();
        }

        /** Handed back; {@link #settle} puts it in again (an emptied stack forgets its fluid). */
        private int back;
        private int out;

        @Override
        public FluidStack drain(FluidStack want, FluidAction action) {
            return drain(want.getAmount(), action);
        }

        @Override
        public FluidStack drain(int n, FluidAction action) {
            int m = Math.min(n, held.getAmount() - out + back);
            if (m <= 0) {
                return FluidStack.EMPTY;
            }
            if (action.execute()) {
                out += m;
            }
            return held.copyWithAmount(m);
        }

        void settle() {
            held.setAmount(Math.max(0, held.getAmount() - out + back));
            out = 0;
            back = 0;
        }
    }
}
