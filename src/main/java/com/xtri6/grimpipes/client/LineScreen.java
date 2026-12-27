package com.xtri6.grimpipes.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.network.LineReport.Status;
import com.xtri6.grimpipes.packet.Packets;
import com.xtri6.grimpipes.pipe.PipeType;
import com.xtri6.grimpipes.pipe.ResourceKind;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The network screen: every end on a line, what each one moved in the last second, and why the others don't.
 * The server sends a fresh report once a second while it is open. Click a row to outline that end in the world.
 */
public class LineScreen extends Screen {
    private static final int W = 270;
    private static final int H = 212;
    private static final int LIST_Y = 58;
    private static final int ROW_H = 22;
    private static final int ROWS = 6;

    private final BlockPos pos;
    private final PipeType type;
    private Packets.LineInfo info;
    private List<Packets.LineEnd> ends = List.of();
    private int left;
    private int top;
    private int scroll;
    private int ticks;

    public LineScreen(BlockPos pos, PipeType type) {
        super(Component.translatable("gui.grimpipes.line"));
        this.pos = pos;
        this.type = type;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        addRenderableWidget(GuiStyle.themeButton(left + W - 16, top + 5));
        addRenderableWidget(new GuiStyle.FitButton(left + W - 69, top + H - 19, 60, 14, Component.translatable("gui.back"),
                b -> ClientHooks.openOverview(pos)));
    }

    void show(Packets.LineInfo msg) {
        if (!msg.pos().equals(pos) || msg.strand() != type.ordinal()) {
            return;
        }
        info = msg;
        // Inputs, then outputs; stuck ones first in each group so they are easy to find.
        ends = new ArrayList<>(msg.ends());
        ends.sort(Comparator.comparing((Packets.LineEnd e) -> !e.input()).thenComparing(e -> !Status.byIndex(e.status()).isProblem()));
        scroll = Math.max(0, Math.min(scroll, ends.size() - ROWS));
    }

    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.level == null
                || minecraft.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64) {
            onClose();
            return;
        }
        if (ticks++ % 20 == 0) {
            PacketDistributor.sendToServer(new Packets.AskLine(pos, type.ordinal()));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, Math.min(scroll - (int) Math.signum(dy), Math.max(0, ends.size() - ROWS)));
        return true;
    }

    private int rowAt(double mx, double my) {
        int i = (int) Math.floor((my - top - LIST_Y) / ROW_H);
        return mx >= left + 8 && mx < left + W - 12 && i >= 0 && i < ROWS && scroll + i < ends.size() ? scroll + i : -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int row = rowAt(mx, my);
        if (row >= 0 && button == 0) {
            Packets.LineEnd e = ends.get(row);
            if (e.pipe().dimension() == minecraft.level.dimension()) {
                BlockPos target = target(e);
                WorldOverlay.highlight(target, e.input() ? 0xFFE0A030 : 0xFFB98CFF);
                minecraft.player.displayClientMessage(Component.translatable("gui.grimpipes.line.outlined",
                        target.getX(), target.getY(), target.getZ()), true);
                onClose();
            }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        GuiStyle.panel(g, left, top, left + W, top + H);
    }

    // ---- Text ----

    /** "128 items/s  4k mB/s", or empty when nothing moved. */
    private MutableComponent rates(long[] rates) {
        MutableComponent out = Component.empty();
        boolean first = true;
        for (ResourceKind kind : ResourceKind.values()) {
            long r = rates[kind.ordinal()];
            if (r > 0) {
                if (!first) {
                    out.append("  ");
                }
                first = false;
                out.append(Component.translatable("gui.grimpipes.line.rate." + kind.name().toLowerCase(java.util.Locale.ROOT), number(r)));
            }
        }
        return out;
    }

    private static String number(long v) {
        return v > Integer.MAX_VALUE ? String.format(java.util.Locale.ROOT, "%.1fG", v / 1e9) : GuiStyle.compact((int) v);
    }

    private static int color(Status s) {
        return s == Status.MOVING ? GuiStyle.TEXT_OK : s.isProblem() ? GuiStyle.TEXT_WARN : GuiStyle.TEXT_DIM;
    }

    /** An Input end that is stuck on "full" means the other side: say so. */
    private static String key(Packets.LineEnd e, Status s) {
        return e.input() && s == Status.FULL ? "gui.grimpipes.line.status.outputs_full" : s.key();
    }

    private static BlockPos target(Packets.LineEnd e) {
        return e.pipe().pos().relative(Direction.from3DDataValue(e.dir()));
    }

    private Component blockName(Packets.LineEnd e) {
        BlockState state = Block.stateById(e.block());
        return state.isAir() ? Component.translatable("gui.grimpipes.line.unknown") : state.getBlock().getName();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        super.render(g, mx, my, partialTick);
        int x = left + 9;
        g.renderItem(new ItemStack(Registration.pipeItem(type)), x, top + 8);
        GuiStyle.fitLeft(g, font, title, x + 20, top + 8, W - 60, GuiStyle.TEXT_ACCENT);
        if (info == null) {
            GuiStyle.fitLeft(g, font, Component.translatable("gui.grimpipes.line.loading"), x + 20, top + 19, W - 40, GuiStyle.TEXT_DIM);
            return;
        }
        GuiStyle.fitLeft(g, font, Component.translatable("gui.grimpipes.line.size", info.pipes(), info.totalEnds()), x + 20, top + 19,
                W - 40, GuiStyle.TEXT_DIM);
        long[] total = new long[ResourceKind.values().length];
        int stuck = 0;
        boolean anyInput = false;
        for (Packets.LineEnd e : ends) {
            for (int i = 0; e.input() && i < total.length; i++) {
                total[i] += e.rates()[i];
            }
            anyInput |= e.input();
            stuck += Status.byIndex(e.status()).isProblem() ? 1 : 0;
        }
        MutableComponent moved = rates(total);
        GuiStyle.fitLeft(g, font, moved.getSiblings().isEmpty() ? Component.translatable("gui.grimpipes.line.nothing")
                : Component.translatable("gui.grimpipes.line.moving", moved), x, top + 32, W - 18,
                moved.getSiblings().isEmpty() ? GuiStyle.TEXT_DIM : GuiStyle.TEXT_OK);
        Component note = !anyInput ? Component.translatable("gui.grimpipes.line.no_input")
                : info.cutOff() ? Component.translatable("gui.grimpipes.line.cut_off")
                : stuck > 0 ? Component.translatable("gui.grimpipes.line.stuck", stuck) : Component.translatable("gui.grimpipes.line.all_good");
        boolean warn = !anyInput || info.cutOff() || stuck > 0;
        GuiStyle.fitLeft(g, font, note, x, top + 43, W - 18, warn ? GuiStyle.TEXT_WARN : GuiStyle.TEXT_DIM);

        int hover = rowAt(mx, my);
        for (int i = 0; i < ROWS && scroll + i < ends.size(); i++) {
            Packets.LineEnd e = ends.get(scroll + i);
            int y = top + LIST_Y + i * ROW_H;
            Status status = Status.byIndex(e.status());
            g.fill(left + 8, y, left + W - 12, y + ROW_H - 2, scroll + i == hover ? GuiStyle.ACCENT_GLOW : GuiStyle.SLOT_DARK_EDGE);
            g.fill(left + 9, y + 1, left + W - 13, y + ROW_H - 3, GuiStyle.PANEL_BG);
            g.fill(left + 9, y + 1, left + 12, y + ROW_H - 3, e.input() ? 0xFFE0A030 : 0xFF8A4FE0);
            ItemStack icon = new ItemStack(Block.stateById(e.block()).getBlock());
            if (!icon.isEmpty()) {
                g.renderItem(icon, left + 15, y + 2);
            }
            GuiStyle.fitLeft(g, font, blockName(e), left + 35, y + 2, 98, GuiStyle.TEXT);
            BlockPos p = target(e);
            Component where = e.pipe().dimension() == minecraft.level.dimension()
                    ? Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ())
                    : Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ() + "  " + e.pipe().dimension().location().getPath());
            GuiStyle.fitLeft(g, font, where, left + 35, y + 11, 98, GuiStyle.TEXT_DIM);
            Component kind = Component.translatable(e.input() ? "jade.grimpipes.input" : "jade.grimpipes.output");
            GuiStyle.fitLeft(g, font, kind, left + 138, y + 2, 114, e.input() ? GuiStyle.TEXT_ENERGY : GuiStyle.TEXT_ACCENT);
            GuiStyle.fitLeft(g, font, status == Status.MOVING ? rates(e.rates()) : Component.translatable(key(e, status)), left + 138, y + 11, 114,
                    color(status));
        }
        if (ends.size() > ROWS) {
            int track = ROWS * ROW_H - 2;
            int h = Math.max(8, track * ROWS / ends.size());
            int y = top + LIST_Y + (track - h) * scroll / (ends.size() - ROWS);
            g.fill(left + W - 9, top + LIST_Y, left + W - 6, top + LIST_Y + track, GuiStyle.SLOT_DARK_EDGE);
            g.fill(left + W - 9, y, left + W - 6, y + h, GuiStyle.ACCENT);
        }
        GuiStyle.fitLeft(g, font, Component.translatable("gui.grimpipes.line.hint"), x, top + H - 15, W - 86, GuiStyle.TEXT_DIM);
        if (hover >= 0) {
            Packets.LineEnd e = ends.get(hover);
            Status status = Status.byIndex(e.status());
            List<Component> lines = new ArrayList<>();
            lines.add(blockName(e));
            lines.add(Component.translatable("gui.grimpipes.overview.side",
                    Component.translatable("side.grimpipes." + Direction.from3DDataValue(e.dir()).getName())).withStyle(ChatFormatting.GRAY));
            MutableComponent moving = rates(e.rates());
            if (!moving.getSiblings().isEmpty()) {
                lines.add(moving.withStyle(ChatFormatting.GREEN));
            }
            String help = key(e, status) + ".help";
            if (net.minecraft.locale.Language.getInstance().has(help)) {
                com.xtri6.grimpipes.item.TooltipText.add(lines, Component.translatable(help).withStyle(ChatFormatting.YELLOW));
            }
            g.renderComponentTooltip(font, lines, mx, my);
        }
    }
}
