package com.xtri6.grimpipes.client;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;

/** Entry points common code calls on the client only (always behind a level.isClientSide check). */
public final class ClientHooks {
    /** The pipe whose overview an end screen was opened from, so its Back button can return there. */
    @Nullable
    static BlockPos overviewReturn;

    private ClientHooks() {
    }

    public static void openOverview(BlockPos pos) {
        Minecraft.getInstance().setScreen(new OverviewScreen(pos.immutable()));
    }

    public static void openLine(BlockPos pos, com.xtri6.grimpipes.pipe.PipeType type) {
        Minecraft.getInstance().setScreen(new LineScreen(pos.immutable(), type));
    }

    public static void openWatcher(com.xtri6.grimpipes.packet.Packets.OpenWatcher msg) {
        if (Minecraft.getInstance().screen instanceof WatcherScreen screen && screen.isFor(msg.pos())) {
            screen.update(msg);
        } else {
            Minecraft.getInstance().setScreen(new WatcherScreen(msg));
        }
    }

    public static void openFilterLibrary(EndScreen from) {
        Minecraft.getInstance().setScreen(new FilterLibraryScreen(from));
    }

    /** A network report arrived from the server. */
    public static void showLine(com.xtri6.grimpipes.packet.Packets.LineInfo info) {
        if (Minecraft.getInstance().screen instanceof LineScreen screen) {
            screen.show(info);
        }
    }

    public static void openTagFilter(InteractionHand hand) {
        Minecraft.getInstance().setScreen(new TagFilterScreen(hand));
    }

    public static void openGuide() {
        Minecraft.getInstance().setScreen(new GuideScreen());
    }
}
