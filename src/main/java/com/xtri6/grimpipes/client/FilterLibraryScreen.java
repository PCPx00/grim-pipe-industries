package com.xtri6.grimpipes.client;

import java.util.List;

import com.xtri6.grimpipes.block.SavedFilter;
import com.xtri6.grimpipes.packet.Packets;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** Saved filters, opened from an end's screen: keep the current one, load another, or copy and paste them as text. */
public class FilterLibraryScreen extends Screen {
    static final int W = 236;
    static final int H = 204;
    private static final int ROWS = 5;
    private static final int ROW_H = 24;
    private static final int LIST_Y = 54;

    private final EndScreen parent;
    private EditBox name;
    private List<FilterLibrary.Entry> entries = List.of();
    private int scroll;
    private int left;
    private int top;
    private Component message = Component.empty();
    private int messageColor;
    private int armedDelete = -1;

    public FilterLibraryScreen(EndScreen parent) {
        super(Component.translatable("gui.grimpipes.filters"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        String typed = name == null ? "" : name.getValue();
        name = new EditBox(font, left + 9, top + 28, 134, 16, Component.translatable("gui.grimpipes.filters.name"));
        name.setMaxLength(SavedFilter.MAX_NAME);
        name.setValue(typed);
        name.setHint(Component.translatable("gui.grimpipes.filters.name").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        addRenderableWidget(name);
        addRenderableWidget(button(left + 147, top + 28, 80, "gui.grimpipes.filters.save", b -> save()));
        addRenderableWidget(button(left + 9, top + H - 25, 134, "gui.grimpipes.filters.paste", b -> paste()));
        addRenderableWidget(button(left + 147, top + H - 25, 80, "gui.back", b -> onClose()));
        addRenderableWidget(GuiStyle.themeButton(left + W - 16, top + 5));
        entries = FilterLibrary.all();
    }

    private Button button(int x, int y, int w, String key, Button.OnPress press) {
        Button b = new GuiStyle.FitButton(x, y, w, 16, Component.translatable(key), press);
        if (net.minecraft.locale.Language.getInstance().has(key + ".tooltip")) {
            b.setTooltip(Tooltip.create(Component.translatable(key + ".tooltip")));
        }
        return b;
    }

    private void say(boolean good, String key, Object... args) {
        message = Component.translatable("gui.grimpipes.filters." + key, args);
        messageColor = good ? GuiStyle.TEXT_OK : GuiStyle.TEXT_WARN;
    }

    private void refresh() {
        entries = FilterLibrary.all();
        scroll = Math.max(0, Math.min(scroll, entries.size() - ROWS));
        armedDelete = -1;
    }

    private void save() {
        String n = name.getValue().strip();
        if (n.isEmpty()) {
            say(false, "need_name");
            return;
        }
        boolean ok = FilterLibrary.save(parent.getMenu().currentFilter(n));
        say(ok, ok ? "saved" : "full", n);
        refresh();
    }

    private void paste() {
        SavedFilter f = SavedFilter.fromText(minecraft.keyboardHandler.getClipboard(), minecraft.level.registryAccess());
        if (f == null) {
            say(false, "bad_text");
            return;
        }
        SavedFilter named = f.name().isEmpty() ? new SavedFilter("Filter " + (entries.size() + 1), f.mode(), f.exact(), f.items()) : f;
        boolean ok = FilterLibrary.save(named);
        say(ok, ok ? "saved" : "full", named.name());
        refresh();
    }

    private void load(SavedFilter f) {
        PacketDistributor.sendToServer(new Packets.ApplyFilter(parent.getMenu().containerId, f.toTag(minecraft.level.registryAccess())));
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** The end this was opened from is gone (the pipe was broken, or the player walked off). */
    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != parent.getMenu()) {
            minecraft.setScreen(null);
        }
    }

    // ---- Rows: name and icons, then Copy and Delete ----

    private int rowY(int i) {
        return top + LIST_Y + i * ROW_H;
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (int i = 0; i < ROWS && scroll + i < entries.size(); i++) {
                FilterLibrary.Entry e = entries.get(scroll + i);
                int y = rowY(i);
                if (in(mx, my, left + 209, y + 3, 14, 14)) {
                    click();
                    if (armedDelete == e.line()) {
                        FilterLibrary.delete(e);
                        say(true, "deleted", e.filter().name());
                        refresh();
                    } else {
                        armedDelete = e.line();
                        say(false, "confirm_delete", e.filter().name());
                    }
                    return true;
                }
                if (in(mx, my, left + 193, y + 3, 14, 14)) {
                    click();
                    minecraft.keyboardHandler.setClipboard(e.filter().toText(minecraft.level.registryAccess()));
                    say(true, "copied", e.filter().name());
                    return true;
                }
                if (in(mx, my, left + 9, y, 182, ROW_H - 2)) {
                    click();
                    load(e.filter());
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private void click() {
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, Math.min(scroll - (int) Math.signum(dy), Math.max(0, entries.size() - ROWS)));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == 257 || key == 335) && name.isFocused()) {
            save();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        GuiStyle.panel(g, left, top, left + W, top + H);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        super.render(g, mx, my, partialTick);
        GuiStyle.fitLeft(g, font, title, left + 9, top + 9, W - 40, GuiStyle.TEXT_ACCENT);
        List<Component> tooltip = null;
        ItemStack hovered = ItemStack.EMPTY;
        for (int i = 0; i < ROWS && scroll + i < entries.size(); i++) {
            SavedFilter f = entries.get(scroll + i).filter();
            int y = rowY(i);
            boolean hover = in(mx, my, left + 9, y, 182, ROW_H - 2);
            g.fill(left + 9, y, left + 227, y + ROW_H - 2, hover ? GuiStyle.ACCENT_GLOW : GuiStyle.SLOT_DARK_EDGE);
            g.fill(left + 10, y + 1, left + 226, y + ROW_H - 3, GuiStyle.PANEL_BG);
            String shown = font.width(f.name()) <= 95 ? f.name() : font.plainSubstrByWidth(f.name(), 88) + "...";
            GuiStyle.fitLeft(g, font, Component.literal(shown), left + 13, y + 3, 76, GuiStyle.TEXT);
            GuiStyle.fitLeft(g, font, Component.translatable("gui.grimpipes.mode." + f.mode().id()), left + 13, y + 12, 76, GuiStyle.TEXT_DIM);
            // Up to nine icons, overlapping a little so they all fit.
            for (int s = 0; s < f.items().size(); s++) {
                int ix = left + 92 + s * 11;
                g.pose().pushPose();
                g.pose().translate(0, 0, s * 10);
                g.renderItem(f.items().get(s), ix, y + 3);
                g.pose().popPose();
                if (in(mx, my, ix, y + 3, s == f.items().size() - 1 ? 16 : 11, 16)) {
                    hovered = f.items().get(s);
                }
            }
            if (hover) {
                tooltip = List.of(Component.literal(f.name()), Component.translatable("gui.grimpipes.filters.load")
                        .withStyle(net.minecraft.ChatFormatting.GRAY));
            }
            tooltip = small(g, left + 193, y + 3, "C", mx, my, "gui.grimpipes.filters.copy", tooltip);
            tooltip = small(g, left + 209, y + 3, "x", mx, my, "gui.grimpipes.filters.delete", tooltip);
        }
        if (entries.isEmpty()) {
            int y = top + LIST_Y + 14;
            for (var line : font.split(Component.translatable("gui.grimpipes.filters.empty"), W - 24)) {
                g.drawString(font, line, left + 12, y, GuiStyle.TEXT_DIM, false);
                y += 10;
            }
        }
        if (entries.size() > ROWS) {
            int track = ROWS * ROW_H - 2;
            int h = Math.max(8, track * ROWS / entries.size());
            int y = top + LIST_Y + (track - h) * scroll / (entries.size() - ROWS);
            g.fill(left + 229, top + LIST_Y, left + 231, top + LIST_Y + track, GuiStyle.SLOT_DARK_EDGE);
            g.fill(left + 229, y, left + 231, y + h, GuiStyle.ACCENT);
        }
        if (!message.getString().isEmpty()) {
            GuiStyle.fitLeft(g, font, message, left + 9, top + 46 - 1, W - 18, messageColor);
        }
        if (!hovered.isEmpty()) {
            g.renderTooltip(font, hovered, mx, my);
        } else if (tooltip != null) {
            g.renderComponentTooltip(font, tooltip, mx, my);
        }
    }

    private List<Component> small(GuiGraphics g, int x, int y, String label, int mx, int my, String key, List<Component> tooltip) {
        boolean hover = in(mx, my, x, y, 14, 14);
        g.fill(x, y, x + 14, y + 14, hover ? GuiStyle.ACCENT_GLOW : GuiStyle.ACCENT);
        g.fill(x + 1, y + 1, x + 13, y + 13, hover ? GuiStyle.ACCENT : GuiStyle.PANEL_EDGE);
        GuiStyle.centered(g, font, label, x + 7, y + 3, 0xFFFFFFFF);
        return hover ? List.of(Component.translatable(key)) : tooltip;
    }
}
