package com.xtri6.grimpipes.client;

import java.util.ArrayList;
import java.util.List;

import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.compat.Chemicals;
import com.xtri6.grimpipes.item.UpgradeItem;
import com.xtri6.grimpipes.menu.EndMenu;
import com.xtri6.grimpipes.pipe.FilterMode;
import com.xtri6.grimpipes.pipe.PipeTier;
import com.xtri6.grimpipes.pipe.PipeType;
import com.xtri6.grimpipes.pipe.RedstoneMode;
import com.xtri6.grimpipes.pipe.ResourceKind;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Screen for one Input end: speed card on the left (with the speeds it gives), filter and mode on the right.
 * Uses the Grim Soul Industries themes; the switch is in the top-right corner.
 */
public class EndScreen extends AbstractContainerScreen<EndMenu> {
    private Button modeButton;
    private FilterMode shownMode;
    private Button redstoneButton;
    private RedstoneMode shownRedstone;
    private Button distributionButton;
    private com.xtri6.grimpipes.pipe.Distribution shownDistribution;
    private IconButton matchButton;
    private Boolean shownMatch;
    private boolean hasBack;
    /** Open while the player types a number over one of the readouts. */
    private net.minecraft.client.gui.components.EditBox numberBox;
    private int numberKind;

    public EndScreen(EndMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = EndMenu.WIDTH;
        this.imageHeight = EndMenu.HEIGHT;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
    }

    @Override
    protected void init() {
        super.init();
        // On short windows, leave the bottom edge to the item list's search bar.
        topPos = Math.max(0, Math.min(topPos, height - 22 - imageHeight));
        numberBox = null;
        // Fresh buttons start without a label, so forget what the old ones showed (resizing, or back from another screen).
        shownMode = null;
        shownRedstone = null;
        shownDistribution = null;
        shownMatch = null;
        addRenderableWidget(GuiStyle.themeButton(leftPos + imageWidth - 16, topPos + 5));
        if (menu.showsFilter()) {
            modeButton = addRenderableWidget(new GuiStyle.FitButton(leftPos + EndMenu.FILTER_X - 1, topPos + EndMenu.FILTER_Y + 56, 56, 14,
                    Component.empty(), b -> click(EndMenu.BTN_MODE)));
            updateMode();
        }
        if (menu.showsFilter()) {
            matchButton = addRenderableWidget(new IconButton(leftPos + EndMenu.FILTER_X + 57, topPos + EndMenu.FILTER_Y + 54,
                    b -> click(EndMenu.BTN_MATCH)));
        }
        if (menu.showsFilter()) {
            // Saved filters, in the corner above the filter grid.
            addRenderableWidget(new TextButton(leftPos + EndMenu.FILTER_X + 42, topPos + EndMenu.FILTER_Y - 14, 12, "\u2261",
                    b -> ClientHooks.openFilterLibrary(this), Component.translatable("gui.grimpipes.filters.open")));
            if (menu.isInput()) {
                addRenderableWidget(new TextButton(leftPos + EndMenu.KEEP_X, topPos + EndMenu.FILTER_Y, "+",
                        b -> click(hasShiftDown() ? EndMenu.BTN_STOCK_UP_16 : EndMenu.BTN_STOCK_UP),
                        Component.translatable("gui.grimpipes.reserve.up")));
                addRenderableWidget(new TextButton(leftPos + EndMenu.KEEP_X, topPos + EndMenu.FILTER_Y + 35, "-",
                        b -> click(hasShiftDown() ? EndMenu.BTN_STOCK_DOWN_16 : EndMenu.BTN_STOCK_DOWN),
                        Component.translatable("gui.grimpipes.reserve.down")));
            }
        }
        if (com.xtri6.grimpipes.client.ClientHooks.overviewReturn != null
                && com.xtri6.grimpipes.client.ClientHooks.overviewReturn.equals(menu.pos())) {
            hasBack = true;
            addRenderableWidget(new TextButton(leftPos + imageWidth - 30, topPos + 4, 12, "<", b -> backToOverview(),
                    Component.translatable("gui.grimpipes.back")));
        }
        int rowY = topPos + EndMenu.CONTROLS_Y;
        if (menu.isInput()) {
            // Labeled buttons: what the setting is (label above) and its current value (on the button).
            redstoneButton = addRenderableWidget(new GuiStyle.FitButton(leftPos + 8, rowY, 78, 16, Component.empty(),
                    b -> click(EndMenu.BTN_REDSTONE)));
            distributionButton = addRenderableWidget(new GuiStyle.FitButton(leftPos + 90, rowY, 78, 16, Component.empty(),
                    b -> click(EndMenu.BTN_DISTRIBUTION)));
        } else {
            if (menu.showsFilter()) { // stock limits count items and fluids only
                addRenderableWidget(new TextButton(leftPos + 8, rowY, "-",
                        b -> click(hasShiftDown() ? EndMenu.BTN_STOCK_DOWN_16 : EndMenu.BTN_STOCK_DOWN),
                        Component.translatable("gui.grimpipes.stock.down")));
                addRenderableWidget(new TextButton(leftPos + 70, rowY, "+",
                        b -> click(hasShiftDown() ? EndMenu.BTN_STOCK_UP_16 : EndMenu.BTN_STOCK_UP),
                        Component.translatable("gui.grimpipes.stock.up")));
            }
            addRenderableWidget(new TextButton(leftPos + 10, topPos + EndMenu.CARD_Y, "-",
                    b -> click(hasShiftDown() ? EndMenu.BTN_PRIORITY_DOWN_10 : EndMenu.BTN_PRIORITY_DOWN),
                    Component.translatable("gui.grimpipes.priority.down")));
            addRenderableWidget(new TextButton(leftPos + 58, topPos + EndMenu.CARD_Y, "+",
                    b -> click(hasShiftDown() ? EndMenu.BTN_PRIORITY_UP_10 : EndMenu.BTN_PRIORITY_UP),
                    Component.translatable("gui.grimpipes.priority.up")));
        }
        updateRedstone();
        updateExtras();
    }

    /** The nine filter slots on screen, for dragging items in from EMI or JEI (empty when this end has no filter). */
    public List<net.minecraft.client.renderer.Rect2i> filterAreas() {
        List<net.minecraft.client.renderer.Rect2i> out = new ArrayList<>();
        for (int i = 0; menu.showsFilter() && i < 9; i++) {
            Slot slot = menu.slots.get(menu.filterStart() + i);
            out.add(new net.minecraft.client.renderer.Rect2i(leftPos + slot.x, topPos + slot.y, 16, 16));
        }
        return out;
    }

    /** Puts something dragged in from an item list into a filter slot. */
    public void setFilterEntry(int index, ItemStack entry) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new com.xtri6.grimpipes.packet.Packets.SetFilterEntry(menu.containerId, index, entry.copyWithCount(1)));
    }

    // ---- Numbers: click one to type it, scroll over it to change it ----

    /** Screen area of a readout, or null if this end doesn't have it. */
    private net.minecraft.client.renderer.Rect2i readout(int what) {
        if (what == EndMenu.NUMBER_PRIORITY) {
            return menu.isInput() ? null : new net.minecraft.client.renderer.Rect2i(leftPos + 27, topPos + EndMenu.CARD_Y - 1, 30, 18);
        }
        if (!menu.showsFilter()) {
            return null;
        }
        return menu.isInput() ? new net.minecraft.client.renderer.Rect2i(leftPos + EndMenu.KEEP_X - 2, topPos + EndMenu.FILTER_Y + 18, 20, 15)
                : new net.minecraft.client.renderer.Rect2i(leftPos + 25, topPos + EndMenu.CONTROLS_Y - 1, 44, 18);
    }

    /** Labels draw over widgets, so a readout stays blank while its number is being typed. */
    private boolean typing(int what) {
        return numberBox != null && numberKind == what;
    }

    private int number(int what) {
        return what == EndMenu.NUMBER_PRIORITY ? menu.priority() : menu.stock();
    }

    private void sendNumber(int what, int value) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new com.xtri6.grimpipes.packet.Packets.SetNumber(menu.containerId, what, value));
    }

    private void openNumber(int what, net.minecraft.client.renderer.Rect2i area) {
        closeNumber(true);
        int w = Math.max(40, area.getWidth());
        int x = Math.min(area.getX() + (area.getWidth() - w) / 2, leftPos + imageWidth - w - 4);
        numberBox = new net.minecraft.client.gui.components.EditBox(font, x, area.getY(), w, 16, Component.translatable("gui.grimpipes.type_number"));
        numberBox.setMaxLength(5);
        numberBox.setFilter(s -> s.matches("-?\\d*"));
        numberBox.setValue(String.valueOf(number(what)));
        numberBox.moveCursorToEnd(false);
        numberBox.setHighlightPos(0);
        numberKind = what;
        addRenderableWidget(numberBox);
        setFocused(numberBox);
    }

    private void closeNumber(boolean save) {
        if (numberBox == null) {
            return;
        }
        if (save) {
            try {
                sendNumber(numberKind, Integer.parseInt(numberBox.getValue()));
            } catch (NumberFormatException ignored) {
                // empty or just a minus: leave the number as it was
            }
        }
        removeWidget(numberBox);
        numberBox = null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (numberBox != null) {
            if (numberBox.isMouseOver(mx, my)) {
                return numberBox.mouseClicked(mx, my, button);
            }
            closeNumber(true);
        }
        for (int what = 0; what < 2; what++) {
            net.minecraft.client.renderer.Rect2i area = readout(what);
            if (button == 0 && area != null && area.contains((int) mx, (int) my)) {
                openNumber(what, area);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        for (int what = 0; what < 2; what++) {
            net.minecraft.client.renderer.Rect2i area = readout(what);
            if (numberBox == null && area != null && area.contains((int) mx, (int) my)) {
                int step = !hasShiftDown() ? 1 : what == EndMenu.NUMBER_PRIORITY ? 10 : 16;
                sendNumber(what, Math.max(what == EndMenu.NUMBER_PRIORITY ? -99 : 0, number(what) + (int) Math.signum(dy) * step));
                return true;
            }
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (numberBox != null) {
            if (key == 257 || key == 335 || key == 256) { // enter saves, escape leaves it as it was
                closeNumber(key != 256);
            } else {
                numberBox.keyPressed(key, scan, mods);
            }
            return true; // the inventory key must not close the screen while typing
        }
        return super.keyPressed(key, scan, mods);
    }

    private void backToOverview() {
        net.minecraft.core.BlockPos pos = menu.pos();
        onClose();
        com.xtri6.grimpipes.client.ClientHooks.openOverview(pos);
    }

    @Override
    public void removed() {
        closeNumber(true);
        super.removed();
        // The Back button only shows when this screen was opened from the overview.
        if (minecraft == null || !(minecraft.screen instanceof OverviewScreen || minecraft.screen instanceof FilterLibraryScreen)) {
            com.xtri6.grimpipes.client.ClientHooks.overviewReturn = null;
        }
    }

    private void updateExtras() {
        if (distributionButton != null && menu.distribution() != shownDistribution) {
            shownDistribution = menu.distribution();
            distributionButton.setMessage(shownDistribution.displayName());
            distributionButton.setTooltip(Tooltip.create(Component.translatable("gui.grimpipes.distribution.title")
                    .append(": ").append(shownDistribution.displayName()).append(" - ")
                    .append(Component.translatable("gui.grimpipes.distribution." + shownDistribution.id() + ".tooltip"))));
        }
        if (matchButton != null && !Boolean.valueOf(menu.matchComponents()).equals(shownMatch)) {
            shownMatch = menu.matchComponents();
            matchButton.icon = new ItemStack(shownMatch ? Items.ENCHANTED_BOOK : Items.BOOK);
            matchButton.setTooltip(Tooltip.create(Component.translatable(shownMatch ? "gui.grimpipes.match.on" : "gui.grimpipes.match.off")
                    .append("\n").append(Component.translatable("gui.grimpipes.match.tooltip"))));
        }
    }

    private void click(int button) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
        }
    }

    private void updateRedstone() {
        if (redstoneButton == null) {
            return;
        }
        RedstoneMode mode = menu.redstone();
        if (mode != shownRedstone) {
            shownRedstone = mode;
            redstoneButton.setMessage(mode.displayName());
            redstoneButton.setTooltip(Tooltip.create(Component.translatable("gui.grimpipes.redstone.title")
                    .append(": ").append(mode.displayName()).append(" - ")
                    .append(Component.translatable("gui.grimpipes.redstone." + mode.id() + ".tooltip"))));
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateMode();
        updateRedstone();
        updateExtras();
    }

    private void updateMode() {
        if (modeButton == null) {
            return;
        }
        FilterMode mode = menu.mode();
        if (mode != shownMode) {
            shownMode = mode;
            modeButton.setMessage(mode.displayName());
            modeButton.setTooltip(Tooltip.create(Component.translatable("gui.grimpipes.mode." + mode.id()
                    + (menu.isInput() ? "" : ".out") + ".tooltip")));
        }
    }

    private PipeTier tier() {
        ItemStack card = menu.card();
        return card.getItem() instanceof UpgradeItem u ? u.tier() : PipeTier.HOLLOW;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        for (int what = 0; what < 2; what++) {
            net.minecraft.client.renderer.Rect2i area = readout(what);
            if (numberBox == null && area != null && area.contains(mouseX, mouseY)) {
                graphics.renderTooltip(font, font.split(Component.translatable("gui.grimpipes.type_number"), 170), mouseX, mouseY);
            }
        }
        if (menu.getCarried().isEmpty() && hoveredSlot != null && !hoveredSlot.hasItem()) {
            int index = menu.slots.indexOf(hoveredSlot);
            if (menu.isInput() && index == 0) {
                graphics.renderTooltip(font, font.split(Component.translatable("gui.grimpipes.card.tooltip"), 170), mouseX, mouseY);
            } else if (menu.showsFilter() && index >= menu.filterStart() && index < menu.filterStart() + 9) {
                graphics.renderTooltip(font, font.split(Component.translatable("gui.grimpipes.filter.tooltip"), 170), mouseX, mouseY);
            }
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        GuiStyle.panel(g, leftPos, topPos, leftPos + imageWidth, topPos + imageHeight);
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            boolean filterSlot = menu.showsFilter() && i >= menu.filterStart() && i < menu.filterStart() + 9;
            GuiStyle.slot(g, leftPos + slot.x, topPos + slot.y, filterSlot ? GuiStyle.FILTER_BG : GuiStyle.SLOT_BG);
        }
        if (menu.isInput() && menu.showsFilter()) {
            int kx = leftPos + EndMenu.KEEP_X - 2;
            int ky = topPos + EndMenu.FILTER_Y + 18;
            g.fill(kx, ky, kx + 20, ky + 15, GuiStyle.SLOT_DARK_EDGE);
            g.fill(kx + 1, ky + 1, kx + 19, ky + 14, GuiStyle.SLOT_BG);
        }
        if (menu.isInput()) {
            // Card slot: accent frame, and a grayed-out card while it is empty.
            int cx = leftPos + EndMenu.CARD_X;
            int cy = topPos + EndMenu.CARD_Y;
            g.fill(cx - 2, cy - 2, cx + 18, cy - 1, GuiStyle.ACCENT);
            if (!menu.slots.get(0).hasItem()) {
                GuiStyle.ghost(g, new ItemStack(Registration.UPGRADES.get(PipeTier.WHISPERING).get()), cx, cy);
            }
        } else {
            // Priority readout between the - and + buttons, and the stock readout below.
            int x = leftPos + 28;
            int y = topPos + EndMenu.CARD_Y;
            g.fill(x - 1, y - 1, x + 29, y + 17, GuiStyle.SLOT_DARK_EDGE);
            g.fill(x, y, x + 28, y + 16, GuiStyle.SLOT_BG);
            int sy = topPos + EndMenu.CONTROLS_Y;
            if (menu.showsFilter()) {
                g.fill(leftPos + 25, sy - 1, leftPos + 69, sy + 17, GuiStyle.SLOT_DARK_EDGE);
                g.fill(leftPos + 26, sy, leftPos + 68, sy + 16, GuiStyle.SLOT_BG);
            }
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // One line: which pipe, and which end of it.
        int maxTitle = imageWidth - titleLabelX - (hasBack ? 38 : 20);
        Component subtitle = Component.translatable(menu.isInput() ? "gui.grimpipes.end.subtitle" : "gui.grimpipes.end.subtitle_out",
                Component.translatable("side.grimpipes." + menu.side().getName()));
        GuiStyle.fitLeft(g, font, Component.translatable("gui.grimpipes.type." + menu.type().id()).append(" \u00b7 ").append(subtitle),
                titleLabelX, titleLabelY, maxTitle, GuiStyle.TEXT_ACCENT);
        g.fill(titleLabelX, titleLabelY + 11, imageWidth - 8, titleLabelY + 12, GuiStyle.ACCENT);

        int leftCenter = EndMenu.CARD_X + 8;
        if (!menu.isInput()) {
            GuiStyle.fitCentered(g, font, Component.translatable("gui.grimpipes.priority"), 42, EndMenu.CARD_Y - 12, 80, GuiStyle.TEXT);
            int p = menu.priority();
            if (!typing(EndMenu.NUMBER_PRIORITY)) GuiStyle.centered(g, font, (p > 0 ? "+" : "") + p, 42, EndMenu.CARD_Y + 4, GuiStyle.TEXT_ACCENT);
            GuiStyle.fitCentered(g, font, Component.translatable("gui.grimpipes.priority.hint1"), 46, EndMenu.CARD_Y + 24, 80, GuiStyle.TEXT_DIM);
            GuiStyle.fitCentered(g, font, Component.translatable("gui.grimpipes.priority.hint2"), 46, EndMenu.CARD_Y + 34, 80, GuiStyle.TEXT_DIM);
            // Stock limit row (items and fluids only)
            if (!menu.showsFilter()) {
                return;
            }
            GuiStyle.fitLeft(g, font, Component.translatable("gui.grimpipes.stock"), 8, EndMenu.CONTROLS_Y - 10, 160, GuiStyle.TEXT);
            int stock = menu.stock();
            Component value = stock == 0 ? Component.translatable("gui.grimpipes.stock.off") : Component.literal(String.valueOf(stock));
            if (!typing(EndMenu.NUMBER_AMOUNT)) GuiStyle.centered(g, font, value, 47, EndMenu.CONTROLS_Y + 4, stock == 0 ? GuiStyle.TEXT_DIM : GuiStyle.TEXT_ACCENT, false);
            List<net.minecraft.util.FormattedCharSequence> hint = font.split(Component.translatable(
                    !menu.type().carries(ResourceKind.ITEM)
                            ? "gui.grimpipes.stock.hint_fluid" : "gui.grimpipes.stock.hint"), 80);
            // At most two lines fit beside the buttons; longer translations are drawn smaller.
            float scale = hint.size() <= 2 ? 1f : 2f / hint.size();
            g.pose().pushPose();
            g.pose().translate(90, EndMenu.CONTROLS_Y - 3.5f, 0);
            g.pose().scale(scale, scale, 1);
            int hy = 0;
            for (net.minecraft.util.FormattedCharSequence line : hint) {
                g.drawString(font, line, 0, hy, GuiStyle.TEXT_DIM, false);
                hy += 9;
            }
            g.pose().popPose();
            GuiStyle.fitLeft(g, font, Component.translatable("gui.grimpipes.filter"), EndMenu.FILTER_X, EndMenu.FILTER_Y - 12, 40, GuiStyle.TEXT);
            return;
        }
        GuiStyle.fitCentered(g, font, Component.translatable("gui.grimpipes.card"), leftCenter, EndMenu.CARD_Y - 12, 60, GuiStyle.TEXT);
        PipeTier tier = tier();
        GuiStyle.fitCentered(g, font, tier.displayName(), 46, EndMenu.CARD_Y + 22, 82, 0xFF000000 | tierTextColor(tier));

        // Speeds this end runs at with the current card.
        int y = EndMenu.CARD_Y + 35;
        for (Component line : rates(menu.type(), tier)) {
            GuiStyle.fitCentered(g, font, line, 46, y, 82, GuiStyle.TEXT_DIM); // left column runs from 5 to 87
            y += 9;
        }

        if (menu.showsFilter()) {
            GuiStyle.fitLeft(g, font, Component.translatable("gui.grimpipes.filter"), EndMenu.FILTER_X, EndMenu.FILTER_Y - 12, 40, GuiStyle.TEXT);
            // How much always stays behind in the block this end pulls from.
            GuiStyle.fitCentered(g, font, Component.translatable("gui.grimpipes.reserve"), EndMenu.KEEP_X + 8, EndMenu.FILTER_Y - 12, 27, GuiStyle.TEXT);
            int keep = menu.stock();
            if (!typing(EndMenu.NUMBER_AMOUNT)) GuiStyle.fitCentered(g, font, Component.literal(String.valueOf(keep)), EndMenu.KEEP_X + 8, EndMenu.FILTER_Y + 22, 16,
                    keep == 0 ? GuiStyle.TEXT_DIM : GuiStyle.TEXT_ACCENT);
        }
        GuiStyle.fitLeft(g, font, Component.translatable("gui.grimpipes.redstone.title"), 8, EndMenu.CONTROLS_Y - 10, 78, GuiStyle.TEXT);
        GuiStyle.fitLeft(g, font, Component.translatable("gui.grimpipes.distribution.title"), 90, EndMenu.CONTROLS_Y - 10, 78, GuiStyle.TEXT);
    }

    /** Tier colors drawn on the light panel need to stay readable, so dark themes get the bright variant. */
    private static int tierTextColor(PipeTier tier) {
        if (GuiStyle.theme() == GuiStyle.Theme.DARK) {
            return tier.rgb();
        }
        return switch (tier) {
            case HOLLOW -> 0x5B5666;
            case WHISPERING -> 0x157A8C;
            case RESTLESS -> 0x6A2FC4;
            case WRAITHBOUND -> 0xA0258E;
            case SOULFORGED -> 0xA86A00;
        };
    }

    private static List<Component> rates(PipeType type, PipeTier tier) {
        List<Component> out = new ArrayList<>();
        try {
            if (type.carries(ResourceKind.ITEM)) {
                out.add(Component.translatable("gui.grimpipes.rate.items", fmt(tier.itemsPerOperation() * 20.0 / tier.itemInterval())));
            }
            if (type.carries(ResourceKind.FLUID)) {
                out.add(Component.translatable("gui.grimpipes.rate.fluid", fmt(tier.fluidPerTick())));
            }
            if (type.carries(ResourceKind.ENERGY)) {
                out.add(Component.translatable("gui.grimpipes.rate.energy", fmt(tier.energyPerTick())));
            }
            if (type.carries(ResourceKind.CHEMICAL) && Chemicals.bridge() != null) {
                out.add(Component.translatable("gui.grimpipes.rate.chemical", fmt(tier.chemicalPerTick())));
            }
        } catch (IllegalStateException configNotLoaded) {
            // speeds unknown until configs load
        }
        return out;
    }

    /** Small square button that shows an item as its icon (redstone mode). */
    private static final class IconButton extends Button {
        ItemStack icon = ItemStack.EMPTY;

        IconButton(int x, int y, OnPress onPress) {
            super(x, y, 18, 18, Component.empty(), onPress, DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY();
            g.fill(x, y, x + width, y + height, isHoveredOrFocused() ? GuiStyle.ACCENT_GLOW : GuiStyle.SLOT_DARK_EDGE);
            g.fill(x + 1, y + 1, x + width - 1, y + height - 1, GuiStyle.SLOT_BG);
            g.renderItem(icon, x + 1, y + 1);
        }
    }

    /** Small square text button in the screen's theme (priority - / +). */
    private static final class TextButton extends Button {
        private final String label;

        TextButton(int x, int y, String label, OnPress onPress, Component tooltip) {
            this(x, y, 16, label, onPress, tooltip);
        }

        TextButton(int x, int y, int size, String label, OnPress onPress, Component tooltip) {
            super(x, y, size, size, Component.literal(label), onPress, DEFAULT_NARRATION);
            this.label = label;
            setTooltip(Tooltip.create(tooltip));
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY();
            g.fill(x, y, x + width, y + height, isHoveredOrFocused() ? GuiStyle.ACCENT_GLOW : GuiStyle.ACCENT);
            g.fill(x + 1, y + 1, x + width - 1, y + height - 1, isHoveredOrFocused() ? GuiStyle.ACCENT : GuiStyle.PANEL_EDGE);
            GuiStyle.centered(g, net.minecraft.client.Minecraft.getInstance().font, label, x + width / 2, y + (height - 8) / 2, 0xFFFFFFFF);
        }
    }

    private static String fmt(double v) {
        if (v >= 1_000_000) {
            return trim(v / 1_000_000) + "M";
        }
        if (v >= 10_000) {
            return trim(v / 1_000) + "k";
        }
        return trim(v);
    }

    private static String trim(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.format(java.util.Locale.ROOT, "%.1f", v);
    }
}
