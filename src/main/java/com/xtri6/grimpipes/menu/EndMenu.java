package com.xtri6.grimpipes.menu;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.block.EndConfig;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.item.UpgradeItem;
import com.xtri6.grimpipes.pipe.ConnectionMode;
import com.xtri6.grimpipes.pipe.Distribution;
import com.xtri6.grimpipes.pipe.FilterMode;
import com.xtri6.grimpipes.pipe.PipeType;
import com.xtri6.grimpipes.pipe.RedstoneMode;
import com.xtri6.grimpipes.pipe.ResourceKind;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/**
 * GUI for one pipe end.
 * <ul>
 *     <li>Input ends: speed card slot, filter (Whitelist / Blacklist / Void) and redstone control.</li>
 *     <li>Output ends: priority and filter (Whitelist / Blacklist).</li>
 * </ul>
 * Energy ends have no filter.
 * <pre>
 * [Input only] slot 0     speed card
 * next 9 slots            filter (ghost: clicking stores a copy, the real item stays with the player), if shown
 * then                    player inventory (27) and hotbar (9)
 * </pre>
 */
public class EndMenu extends AbstractContainerMenu {
    public static final int WIDTH = 176;
    public static final int HEIGHT = 216;
    public static final int CARD_X = 26;
    public static final int CARD_Y = 35;
    public static final int FILTER_X = 90;
    /** Input ends: column right of the filter that sets how much always stays in the source. */
    public static final int KEEP_X = 151;
    public static final int FILTER_Y = 35;
    public static final int INV_Y = 136;
    /** Row of labeled controls between the filter and the inventory. */
    public static final int CONTROLS_Y = 118;

    public static final int BTN_MODE = 0;
    public static final int BTN_REDSTONE = 1;
    public static final int BTN_PRIORITY_DOWN = 2;
    public static final int BTN_PRIORITY_UP = 3;
    public static final int BTN_PRIORITY_DOWN_10 = 4;
    public static final int BTN_PRIORITY_UP_10 = 5;
    public static final int BTN_DISTRIBUTION = 6;
    public static final int BTN_MATCH = 7;
    public static final int BTN_STOCK_DOWN = 8;
    public static final int BTN_STOCK_UP = 9;
    public static final int BTN_STOCK_DOWN_16 = 10;
    public static final int BTN_STOCK_UP_16 = 11;

    private static final int DATA_MODE = 0;
    private static final int DATA_REDSTONE = 1;
    private static final int DATA_PRIORITY = 2;
    private static final int DATA_DISTRIBUTION = 3;
    private static final int DATA_MATCH = 4;
    private static final int DATA_STOCK = 5;
    private static final int DATA_COUNT = 6;

    private final BlockPos pos;
    private final PipeType type;
    private final Direction side;
    private final boolean input;
    private final boolean showFilter;
    private final ContainerData data;
    @Nullable
    private final PipeBlockEntity pipe;
    private final int filterStart;
    private final int invStart;

    /** Client side, built from the open-screen packet. */
    public EndMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, buf.readBlockPos(), PipeType.byIndex(buf.readVarInt()), Direction.from3DDataValue(buf.readVarInt()),
                buf.readBoolean(), null, new ItemStackHandler(1), new ItemStackHandler(EndConfig.FILTER_SLOTS), new SimpleContainerData(DATA_COUNT));
    }

    /** Server side, backed by the real end. */
    public EndMenu(int id, Inventory inv, PipeBlockEntity pipe, PipeType type, Direction side) {
        this(id, inv, pipe.getBlockPos(), type, side, pipe.mode(type.ordinal(), side) == ConnectionMode.INPUT, pipe,
                pipe.endConfig(type.ordinal(), side).card, pipe.endConfig(type.ordinal(), side).filter,
                dataFor(pipe.endConfig(type.ordinal(), side), pipe.mode(type.ordinal(), side) == ConnectionMode.INPUT));
    }

    private EndMenu(int id, Inventory inv, BlockPos pos, PipeType type, Direction side, boolean input,
                    @Nullable PipeBlockEntity pipe, IItemHandler card, IItemHandler filter, ContainerData data) {
        super(Registration.END_MENU.get(), id);
        this.pos = pos;
        this.type = type;
        this.side = side;
        this.input = input;
        this.pipe = pipe;
        this.data = data;
        this.showFilter = hasFilter(type);

        if (input) {
            addSlot(new CardSlot(card, 0, CARD_X, CARD_Y));
        }
        filterStart = slots.size();
        if (showFilter) {
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 3; col++) {
                    addSlot(new FilterSlot(filter, row * 3 + col, FILTER_X + col * 18, FILTER_Y + row * 18));
                }
            }
        }
        invStart = slots.size();
        int invX = (WIDTH - 162) / 2;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inv, col + row * 9 + 9, invX + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inv, col, invX + col * 18, INV_Y + 58));
        }
        addDataSlots(data);
    }

    /** Everything but energy can be filtered. */
    public static boolean hasFilter(PipeType type) {
        return type != PipeType.ENERGY;
    }

    /** Opens the screen packet for an end (server side). */
    public static void writeOpenData(RegistryFriendlyByteBuf buf, PipeBlockEntity pipe, PipeType type, Direction side) {
        buf.writeBlockPos(pipe.getBlockPos());
        buf.writeVarInt(type.ordinal());
        buf.writeVarInt(side.get3DDataValue());
        buf.writeBoolean(pipe.mode(type.ordinal(), side) == ConnectionMode.INPUT);
    }

    /** The amount row means "keep in stock" on Output ends and "always leave" on Input ends. */
    private static ContainerData dataFor(EndConfig cfg, boolean input) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case DATA_MODE -> cfg.mode().ordinal();
                    case DATA_REDSTONE -> cfg.redstone().ordinal();
                    case DATA_DISTRIBUTION -> cfg.distribution().ordinal();
                    case DATA_MATCH -> cfg.matchComponents() ? 1 : 0;
                    case DATA_STOCK -> input ? cfg.reserve() : cfg.stock();
                    default -> cfg.priority();
                };
            }

            @Override
            public void set(int index, int value) {
                switch (index) {
                    case DATA_MODE -> cfg.setMode(FilterMode.byIndex(value));
                    case DATA_REDSTONE -> cfg.setRedstone(RedstoneMode.byIndex(value));
                    case DATA_DISTRIBUTION -> cfg.setDistribution(Distribution.byIndex(value));
                    case DATA_MATCH -> cfg.setMatchComponents(value != 0);
                    case DATA_STOCK -> {
                        if (input) {
                            cfg.setReserve(value);
                        } else {
                            cfg.setStock(value);
                        }
                    }
                    default -> cfg.setPriority(value);
                }
            }

            @Override
            public int getCount() {
                return DATA_COUNT;
            }
        };
    }

    public BlockPos pos() {
        return pos;
    }

    public Distribution distribution() {
        return Distribution.byIndex(data.get(DATA_DISTRIBUTION));
    }

    public boolean matchComponents() {
        return data.get(DATA_MATCH) != 0;
    }

    public PipeType type() {
        return type;
    }

    public Direction side() {
        return side;
    }

    public boolean isInput() {
        return input;
    }

    public boolean showsFilter() {
        return showFilter;
    }

    public int filterStart() {
        return filterStart;
    }

    public FilterMode mode() {
        return FilterMode.byIndex(data.get(DATA_MODE));
    }

    public RedstoneMode redstone() {
        return RedstoneMode.byIndex(data.get(DATA_REDSTONE));
    }

    /** Priority, read as a signed short (the vanilla data sync sends shorts). */
    public int priority() {
        return (short) data.get(DATA_PRIORITY);
    }

    /** Output ends: keep at most this many of each item in the target. Input ends: always leave this many. 0 = off. */
    public int stock() {
        return data.get(DATA_STOCK) & 0xFFFF;
    }

    public ItemStack card() {
        return input ? slots.get(0).getItem() : ItemStack.EMPTY;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        switch (id) {
            case BTN_MODE -> {
                if (!showFilter) {
                    return false;
                }
                FilterMode next = mode().next();
                if (!input && next == FilterMode.VOID) {
                    next = next.next(); // Output ends never void
                }
                data.set(DATA_MODE, next.ordinal());
            }
            case BTN_REDSTONE -> {
                if (!input) {
                    return false;
                }
                data.set(DATA_REDSTONE, redstone().next().ordinal());
            }
            case BTN_DISTRIBUTION -> {
                if (!input) {
                    return false;
                }
                data.set(DATA_DISTRIBUTION, distribution().next().ordinal());
            }
            case BTN_MATCH -> {
                if (!showFilter) {
                    return false;
                }
                data.set(DATA_MATCH, matchComponents() ? 0 : 1);
            }
            case BTN_PRIORITY_DOWN -> data.set(DATA_PRIORITY, priority() - 1);
            case BTN_PRIORITY_UP -> data.set(DATA_PRIORITY, priority() + 1);
            case BTN_PRIORITY_DOWN_10 -> data.set(DATA_PRIORITY, priority() - 10);
            case BTN_PRIORITY_UP_10 -> data.set(DATA_PRIORITY, priority() + 10);
            case BTN_STOCK_DOWN, BTN_STOCK_UP, BTN_STOCK_DOWN_16, BTN_STOCK_UP_16 -> {
                if (!showFilter) {
                    return false;
                }
                int step = switch (id) {
                    case BTN_STOCK_DOWN -> -1;
                    case BTN_STOCK_UP -> 1;
                    case BTN_STOCK_DOWN_16 -> -16;
                    default -> 16;
                };
                int next = Math.max(0, Math.min(EndConfig.MAX_STOCK, stock() + step));
                if (step == 16 && stock() == 0) {
                    next = 16;
                }
                data.set(DATA_STOCK, next);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    public static final int NUMBER_PRIORITY = 0;
    public static final int NUMBER_AMOUNT = 1;

    /** A number typed into the screen. Server side; the setters keep it in range. */
    public void setNumber(int what, int value) {
        if (what == NUMBER_PRIORITY && !input) {
            data.set(DATA_PRIORITY, value);
        } else if (what == NUMBER_AMOUNT && showFilter) {
            data.set(DATA_STOCK, value);
        }
    }

    /** Stores a marker copy in one filter slot (dragged in from an item list). Server side. */
    public void setFilterEntry(int index, ItemStack stack) {
        if (showFilter && index >= 0 && index < EndConfig.FILTER_SLOTS) {
            slots.get(filterStart + index).set(stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
        }
    }

    /** The filter as it is now, to save or share. */
    public com.xtri6.grimpipes.block.SavedFilter currentFilter(String name) {
        java.util.List<ItemStack> items = new java.util.ArrayList<>();
        for (int i = 0; showFilter && i < EndConfig.FILTER_SLOTS; i++) {
            ItemStack s = slots.get(filterStart + i).getItem();
            if (!s.isEmpty()) {
                items.add(s.copy());
            }
        }
        return new com.xtri6.grimpipes.block.SavedFilter(name, mode(), matchComponents(), items);
    }

    /** Replaces the whole filter with a saved one. Server side. */
    public void applyFilter(com.xtri6.grimpipes.block.SavedFilter saved) {
        if (!showFilter) {
            return;
        }
        for (int i = 0; i < EndConfig.FILTER_SLOTS; i++) {
            setFilterEntry(i, i < saved.items().size() ? saved.items().get(i) : ItemStack.EMPTY);
        }
        FilterMode mode = !input && saved.mode() == FilterMode.VOID ? FilterMode.BLACKLIST : saved.mode();
        data.set(DATA_MODE, mode.ordinal());
        data.set(DATA_MATCH, saved.exact() ? 1 : 0);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (pipe != null && !input && showFilter && !player.level().isClientSide) {
            com.xtri6.grimpipes.network.Endpoint e = pipe.endpoint(type.ordinal(), side);
            if (e != null) {
                int sorted = 0;
                for (com.xtri6.grimpipes.network.Endpoint out : e.network().outputs()) {
                    EndConfig cfg = out.config();
                    sorted += cfg != null && cfg.hasFilter() && cfg.mode() == FilterMode.WHITELIST ? 1 : 0;
                }
                com.xtri6.grimpipes.network.Deeds.done(player, com.xtri6.grimpipes.network.Deeds.SORTER, sorted);
            }
        }
    }

    /** Ghost filter slots: set a single-item copy of whatever is on the cursor, or clear it. */
    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (showFilter && slotId >= filterStart && slotId < invStart) {
            Slot slot = slots.get(slotId);
            ItemStack carried = getCarried();
            if (clickType == ClickType.PICKUP || clickType == ClickType.QUICK_MOVE) {
                slot.set(carried.isEmpty() ? ItemStack.EMPTY : carried.copyWithCount(1));
            }
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (input && index == 0) {
            // Card -> inventory
            if (!moveItemStackTo(stack, invStart, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (index >= invStart) {
            if (input && stack.getItem() instanceof UpgradeItem) {
                if (!moveItemStackTo(stack, 0, 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (showFilter) {
                // Shift-clicking anything else adds it to the filter (a copy; the item stays put).
                for (int i = filterStart; i < invStart; i++) {
                    if (ItemStack.isSameItem(slots.get(i).getItem(), stack)) {
                        return ItemStack.EMPTY;
                    }
                }
                for (int i = filterStart; i < invStart; i++) {
                    if (!slots.get(i).hasItem()) {
                        slots.get(i).set(stack.copyWithCount(1));
                        break;
                    }
                }
                return ItemStack.EMPTY;
            } else {
                return ItemStack.EMPTY;
            }
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        if (pipe == null) {
            return true;
        }
        ConnectionMode now = pipe.mode(type.ordinal(), side);
        boolean sameKind = input ? now == ConnectionMode.INPUT : now == ConnectionMode.OUTPUT;
        return !pipe.isRemoved() && pipe.has(type) && sameKind
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64;
    }

    private static final class CardSlot extends SlotItemHandler {
        CardSlot(IItemHandler handler, int index, int x, int y) {
            super(handler, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return stack.getItem() instanceof UpgradeItem;
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }

    /** Filter entries never hold a real item, only a marker copy. */
    private static final class FilterSlot extends SlotItemHandler {
        FilterSlot(IItemHandler handler, int index, int x, int y) {
            super(handler, index, x, y);
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
