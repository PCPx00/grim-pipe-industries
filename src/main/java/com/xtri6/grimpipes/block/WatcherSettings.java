package com.xtri6.grimpipes.block;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * What a Reaper Watcher looks for. {@code strand} is a pipe type index, or -1 for the first one it finds.
 * With {@code low}, it warns when the line's blocks together hold fewer than {@code amount} of {@code item};
 * otherwise when the line gets stuck.
 */
public record WatcherSettings(String name, int strand, boolean low, int amount, ItemStack item, boolean message) {
    public static final int MAX_NAME = 32;
    public static final int MAX_AMOUNT = 1_000_000;
    public static final WatcherSettings DEFAULT = new WatcherSettings("", -1, false, 64, ItemStack.EMPTY, true);

    public static final StreamCodec<RegistryFriendlyByteBuf, WatcherSettings> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(MAX_NAME), WatcherSettings::name, ByteBufCodecs.VAR_INT, WatcherSettings::strand,
            ByteBufCodecs.BOOL, WatcherSettings::low, ByteBufCodecs.VAR_INT, WatcherSettings::amount,
            ItemStack.OPTIONAL_STREAM_CODEC, WatcherSettings::item, ByteBufCodecs.BOOL, WatcherSettings::message, WatcherSettings::new);
}
