package com.xtri6.grimpipes.port;

import java.util.Optional;
import java.util.function.BiConsumer;

import com.xtri6.grimpipes.GrimPipes;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** The mod's network channel. */
public final class Net {
    private final SimpleChannel channel;
    private int next;
    private static Net instance;

    /** Who a packet came from. On the client there is no sender. */
    public record Context(ServerPlayer player) {
    }

    /** The server and every player need the same {@code version}. */
    public Net(String version) {
        channel = NetworkRegistry.newSimpleChannel(new ResourceLocation(GrimPipes.MODID, "main"), () -> version, version::equals, version::equals);
        instance = this;
    }

    public <T extends CustomPacketPayload> void playToServer(CustomPacketPayload.Type<T> type, Class<T> cls, StreamCodec<T> codec, BiConsumer<T, Context> handler) {
        channel.registerMessage(next++, cls, (m, b) -> codec.encode(b, m), codec::decode, (m, ctx) -> {
            ServerPlayer player = ctx.get().getSender();
            ctx.get().enqueueWork(() -> {
                if (player != null) {
                    handler.accept(m, new Context(player));
                }
            });
            ctx.get().setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public <T extends CustomPacketPayload> void playToClient(CustomPacketPayload.Type<T> type, Class<T> cls, StreamCodec<T> codec, BiConsumer<T, Context> handler) {
        channel.registerMessage(next++, cls, (m, b) -> codec.encode(b, m), codec::decode, (m, ctx) -> {
            ctx.get().enqueueWork(() -> handler.accept(m, null));
            ctx.get().setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendToServer(CustomPacketPayload msg) {
        instance.channel.sendToServer(msg);
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload msg) {
        if (player.connection != null) { // fake players have no client
            instance.channel.send(PacketDistributor.PLAYER.with(() -> player), msg);
        }
    }

    public static void sendToAllPlayers(CustomPacketPayload msg) {
        instance.channel.send(PacketDistributor.ALL.noArg(), msg);
    }
}
