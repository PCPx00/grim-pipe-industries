package com.xtri6.grimpipes.client;

import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.block.WatcherSettings;
import com.xtri6.grimpipes.packet.Packets;
import com.xtri6.grimpipes.pipe.PipeType;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** Settings of a Reaper Watcher. Changes are saved when the screen closes. */
public class WatcherScreen extends Screen {
    private static final int W = 220;
    private static final int H = 150;

    private Packets.OpenWatcher info;
    private WatcherSettings now;
    private EditBox name;
    private EditBox amount;
    private int left;
    private int top;

    public WatcherScreen(Packets.OpenWatcher info) {
        super(Component.translatable("block.grimpipes.reaper_watcher"));
        this.info = info;
        this.now = info.settings();
    }

    boolean isFor(BlockPos pos) {
        return info.pos().equals(pos);
    }

    void update(Packets.OpenWatcher msg) {
        info = msg;
    }

    private void keepTyped() {
        if (name != null) {
            int n = now.amount();
            try {
                n = Integer.parseInt(amount.getValue());
            } catch (NumberFormatException ignored) {
                // left empty: keep the old amount
            }
            now = new WatcherSettings(name.getValue(), now.strand(), now.low(), n, now.item(), now.message());
        }
    }

    private void change(int strand, boolean low, boolean message) {
        keepTyped();
        now = new WatcherSettings(now.name(), strand, low, now.amount(), now.item(), message);
        rebuildWidgets();
    }

    private int nextStrand() {
        for (int s = now.strand() + 1; s < PipeType.COUNT; s++) {
            if (PipeType.byIndex(s).isIn(info.strands())) {
                return s;
            }
        }
        return -1;
    }

    @Override
    protected void init() {
        keepTyped();
        left = (width - W) / 2;
        top = (height - H) / 2;
        addRenderableWidget(GuiStyle.themeButton(left + W - 16, top + 5));
        name = new EditBox(font, left + 88, top + 24, W - 98, 14, Component.translatable("gui.grimpipes.watcher.name"));
        name.setMaxLength(WatcherSettings.MAX_NAME);
        name.setValue(now.name());
        name.setHint(Component.translatable("gui.grimpipes.watcher.name.hint").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        addRenderableWidget(name);
        addRenderableWidget(new GuiStyle.FitButton(left + 88, top + 42, W - 98, 14, now.strand() < 0
                ? Component.translatable("gui.grimpipes.watcher.strand.any") : Component.translatable("gui.grimpipes.type." + PipeType.byIndex(now.strand()).id()),
                b -> change(nextStrand(), now.low(), now.message())));
        var when = addRenderableWidget(new GuiStyle.FitButton(left + 88, top + 60, W - 98, 14,
                Component.translatable(now.low() ? "gui.grimpipes.watcher.when.low" : "gui.grimpipes.watcher.when.stuck"),
                b -> change(now.strand(), !now.low(), now.message())));
        when.setTooltip(Tooltip.create(Component.translatable(now.low() ? "gui.grimpipes.watcher.when.low.tooltip" : "gui.grimpipes.watcher.when.stuck.tooltip")));
        amount = new EditBox(font, left + 110, top + 80, 60, 14, Component.translatable("gui.grimpipes.watcher.amount"));
        amount.setMaxLength(7);
        amount.setFilter(s -> s.matches("\\d*"));
        amount.setValue(String.valueOf(now.amount()));
        amount.visible = now.low();
        addRenderableWidget(amount);
        addRenderableWidget(new GuiStyle.FitButton(left + 88, top + 100, W - 98, 14,
                Component.translatable(now.message() ? "options.on" : "options.off"), b -> change(now.strand(), now.low(), !now.message())));
        addRenderableWidget(new GuiStyle.FitButton(left + W - 70, top + H - 20, 60, 14, Component.translatable("gui.done"), b -> onClose()));
    }

    private boolean overItem(double mx, double my) {
        return now.low() && mx >= left + 88 && mx < left + 104 && my >= top + 79 && my < top + 95;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (overItem(mx, my)) {
            keepTyped();
            ItemStack held = minecraft.player.getMainHandItem();
            now = new WatcherSettings(now.name(), now.strand(), true, now.amount(), held.isEmpty() ? ItemStack.EMPTY : held.copyWithCount(1), now.message());
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.distanceToSqr(info.pos().getCenter()) > 64
                || !minecraft.level.getBlockState(info.pos()).is(Registration.WATCHER.get())) {
            minecraft.setScreen(null);
        }
    }

    @Override
    public void onClose() {
        keepTyped();
        PacketDistributor.sendToServer(new Packets.SaveWatcher(info.pos(), now));
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        GuiStyle.panel(g, left, top, left + W, top + H);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        super.render(g, mx, my, partialTick);
        GuiStyle.fitLeft(g, font, title, left + 9, top + 7, W - 40, GuiStyle.TEXT_ACCENT);
        g.fill(left + 8, top + 18, left + W - 8, top + 19, GuiStyle.ACCENT);
        String[] rows = {"name", "strand", "when", now.low() ? "amount" : "", "message"};
        int[] ys = {27, 45, 63, 83, 103};
        for (int i = 0; i < rows.length; i++) {
            if (!rows[i].isEmpty()) {
                GuiStyle.fitLeft(g, font, Component.translatable("gui.grimpipes.watcher." + rows[i]), left + 10, top + ys[i], 74, GuiStyle.TEXT);
            }
        }
        if (now.low()) {
            GuiStyle.slot(g, left + 88, top + 79, GuiStyle.FILTER_BG);
            if (!now.item().isEmpty()) {
                g.renderItem(now.item(), left + 88, top + 79);
            }
        }
        g.fill(left + 9, top + H - 19, left + 13, top + H - 9, info.alert() ? 0xFFFFA030 : 0xFF3FBF4F);
        int y = top + H - 24;
        var lines = font.split(info.status(), W - 94);
        y += lines.size() > 1 ? 0 : 5;
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            g.drawString(font, lines.get(i), left + 17, y + i * 9, info.alert() ? GuiStyle.TEXT_WARN : GuiStyle.TEXT_DIM, false);
        }
        if (overItem(mx, my)) {
            if (now.item().isEmpty()) {
                g.renderTooltip(font, font.split(Component.translatable("gui.grimpipes.watcher.item.tooltip"), 170), mx, my);
            } else {
                g.renderTooltip(font, now.item(), mx, my);
            }
        }
    }
}
