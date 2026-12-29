package com.xtri6.grimpipes.client;

import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.xtri6.grimpipes.Config;
import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.item.SpoolItem;
import com.xtri6.grimpipes.pipe.PipeType;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Outlines in the world: where a Reaper Spool would lay pipes, and the end picked in the network screen. */
final class WorldOverlay {
    private static final long HIGHLIGHT_TICKS = 160;
    private static BlockPos highlight;
    private static int highlightColor;
    private static long highlightUntil;
    private static long lastMessage;

    private WorldOverlay() {
    }

    static void highlight(BlockPos pos, int color) {
        Minecraft mc = Minecraft.getInstance();
        highlight = pos.immutable();
        highlightColor = color;
        highlightUntil = mc.level == null ? 0 : mc.level.getGameTime() + HIGHLIGHT_TICKS;
    }

    static void clear() {
        highlight = null;
    }

    static void render(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        // Before water and particles: shader packs drop anything drawn later than this.
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || mc.level == null || mc.player == null) {
            return;
        }
        ItemStack spool = mc.player.getMainHandItem().is(Registration.SPOOL.get()) ? mc.player.getMainHandItem() : mc.player.getOffhandItem();
        boolean spooling = spool.is(Registration.SPOOL.get());
        if (highlight != null && mc.level.getGameTime() > highlightUntil) {
            highlight = null;
        }
        ItemStack print = mc.player.getMainHandItem().is(Registration.BLUEPRINT.get()) ? mc.player.getMainHandItem() : mc.player.getOffhandItem();
        boolean printing = print.is(Registration.BLUEPRINT.get());
        if (highlight == null && !spooling && !printing) {
            return;
        }
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.debugFilledBox());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        if (highlight != null) {
            // Breathes a little so it catches the eye.
            double grow = 0.02 + 0.04 * (1 + Math.sin(mc.level.getGameTime() * 0.3)) / 2;
            box(pose, lines, highlight, grow, highlightColor);
        }
        if (spooling) {
            spool(mc, pose, lines, spool);
        }
        if (printing) {
            blueprint(mc, pose, lines, print);
        }
        pose.popPose();
        buffers.endBatch(RenderType.debugFilledBox());
    }

    private static void spool(Minecraft mc, PoseStack pose, VertexConsumer lines, ItemStack spool) {
        BlockPos start = SpoolItem.start(spool, mc.level);
        BlockPos aim = mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                ? SpoolItem.aim(mc.level, hit.getBlockPos(), hit.getDirection()) : null;
        if (start == null) {
            return;
        }
        if (aim == null) {
            box(pose, lines, start, -0.3, 0xFFB98CFF);
            return;
        }
        PipeType type = SpoolItem.loaded(mc.player);
        List<BlockPos> path = SpoolItem.path(start, aim);
        int needed = type == null ? path.size() : SpoolItem.needed(mc.level, path, type);
        boolean enough = type != null && (mc.player.getAbilities().instabuild || SpoolItem.carried(mc.player, type) >= needed);
        boolean ok = enough && path.size() <= Config.SPOOL_LENGTH.get();
        for (BlockPos p : path) {
            boolean fits = SpoolItem.fits(mc.level, p);
            boolean there = mc.level.getBlockEntity(p) instanceof PipeBlockEntity;
            box(pose, lines, p, there ? -0.2 : -0.3, !fits ? 0xFFFF4040 : ok ? 0xFFB98CFF : 0xFFFFA030);
        }
        if (type != null && mc.level.getGameTime() - lastMessage >= 5) {
            lastMessage = mc.level.getGameTime();
            mc.gui.setOverlayMessage(Component.translatable("message.grimpipes.spool.preview", needed,
                    Component.translatable("item.grimpipes." + type.id() + "_pipe"))
                    .withStyle(ok ? net.minecraft.ChatFormatting.LIGHT_PURPLE : net.minecraft.ChatFormatting.RED), false);
        }
    }

    /** The box being copied, or where a copied setup would go. */
    private static void blueprint(Minecraft mc, PoseStack pose, VertexConsumer lines, ItemStack print) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        if (!print.has(Registration.BLUEPRINT_DATA.get())) {
            BlockPos start = SpoolItem.start(print, mc.level);
            if (start != null) {
                edges(pose, lines, AABB.encapsulatingFullBlocks(start, hit.getBlockPos()).inflate(0.02), 0xFFB98CFF);
            }
            return;
        }
        BlockPos aim = SpoolItem.aim(mc.level, hit.getBlockPos(), hit.getDirection());
        for (com.xtri6.grimpipes.item.BlueprintItem.Part part : com.xtri6.grimpipes.item.BlueprintItem.parts(print)) {
            BlockPos p = aim.offset(part.offset());
            box(pose, lines, p, -0.3, com.xtri6.grimpipes.item.BlueprintItem.fits(mc.level, p) ? 0xFFB98CFF : 0xFFFF4040);
        }
    }

    private static void box(PoseStack pose, VertexConsumer lines, BlockPos p, double grow, int argb) {
        edges(pose, lines, new AABB(p).inflate(grow), argb);
    }

    /** The twelve edges of a box as thin bars. Real lines are one pixel wide with shaders, too thin to see. */
    private static void edges(PoseStack pose, VertexConsumer out, AABB b, int argb) {
        double w = 0.02;
        for (int i = 0; i < 4; i++) {
            double y = (i & 1) == 0 ? b.minY : b.maxY, z = (i & 2) == 0 ? b.minZ : b.maxZ;
            bar(pose, out, b.minX - w, y - w, z - w, b.maxX + w, y + w, z + w, argb);
            double x = (i & 1) == 0 ? b.minX : b.maxX;
            bar(pose, out, x - w, b.minY + w, z - w, x + w, b.maxY - w, z + w, argb);
            double y2 = (i & 2) == 0 ? b.minY : b.maxY;
            bar(pose, out, x - w, y2 - w, b.minZ + w, x + w, y2 + w, b.maxZ - w, argb);
        }
    }

    private static void bar(PoseStack pose, VertexConsumer out, double x0, double y0, double z0, double x1, double y1, double z1, int argb) {
        LevelRenderer.addChainedFilledBoxVertices(pose, out, x0, y0, z0, x1, y1, z1,
                ((argb >> 16) & 255) / 255f, ((argb >> 8) & 255) / 255f, (argb & 255) / 255f, 1f);
    }
}
