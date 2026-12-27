package com.xtri6.grimpipes.port;

import java.util.List;
import java.util.function.Function;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import io.netty.handler.codec.DecoderException;

/** The values the mod's packets are made of. */
public final class ByteBufCodecs {
    public static final StreamCodec<Integer> VAR_INT = StreamCodec.of(FriendlyByteBuf::writeVarInt, FriendlyByteBuf::readVarInt);
    public static final StreamCodec<Long> VAR_LONG = StreamCodec.of(FriendlyByteBuf::writeVarLong, FriendlyByteBuf::readVarLong);
    public static final StreamCodec<Boolean> BOOL = StreamCodec.of(FriendlyByteBuf::writeBoolean, FriendlyByteBuf::readBoolean);
    public static final StreamCodec<BlockPos> BLOCK_POS = StreamCodec.of(FriendlyByteBuf::writeBlockPos, FriendlyByteBuf::readBlockPos);
    public static final StreamCodec<GlobalPos> GLOBAL_POS = StreamCodec.of(FriendlyByteBuf::writeGlobalPos, FriendlyByteBuf::readGlobalPos);
    public static final StreamCodec<ItemStack> ITEM = StreamCodec.of(FriendlyByteBuf::writeItem, FriendlyByteBuf::readItem);
    public static final StreamCodec<Component> TEXT = StreamCodec.of(FriendlyByteBuf::writeComponent, FriendlyByteBuf::readComponent);
    /** Reads with Minecraft's own size limit, so a player can't send a huge tag. */
    public static final StreamCodec<CompoundTag> COMPOUND_TAG = StreamCodec.of(FriendlyByteBuf::writeNbt, buf -> {
        CompoundTag t = buf.readNbt();
        return t == null ? new CompoundTag() : t;
    });

    private ByteBufCodecs() {
    }

    public static StreamCodec<String> stringUtf8(int max) {
        return StreamCodec.of((b, s) -> b.writeUtf(s, max), b -> b.readUtf(max));
    }

    public static <T> Function<StreamCodec<T>, StreamCodec<List<T>>> list(int max) {
        return codec -> StreamCodec.of((b, l) -> {
            b.writeVarInt(l.size());
            l.forEach(v -> codec.encode(b, v));
        }, b -> {
            int n = b.readVarInt();
            if (n < 0 || n > max) {
                throw new DecoderException(n + " entries, at most " + max + " allowed");
            }
            List<T> out = new java.util.ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                out.add(codec.decode(b));
            }
            return out;
        });
    }
}
