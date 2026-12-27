package com.xtri6.grimpipes.network;

import java.util.Optional;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.xtri6.grimpipes.Registration;

import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * The advancement trigger {@code grimpipes:deed}: something a player did with pipes, with a number where that
 * makes sense (items moved, pipes in a line). An advancement asks for a deed and, optionally, a minimum.
 */
public final class Deeds extends SimpleCriterionTrigger<Deeds.Instance> {
    public static final String PLACE = "place";
    public static final String SET_INPUT = "set_input";
    public static final String PASTE = "paste_settings";
    public static final String TAG_RULES = "tag_rules";
    public static final String READ_GUIDE = "read_guide";
    public static final String INSPECT = "inspect_line";
    public static final String PAINT_LINE = "paint_line";
    public static final String SPOOL = "spool_line";
    public static final String BUNDLE = "bundle";
    public static final String CARD = "card";
    public static final String LINK = "link";
    public static final String LINK_DIMENSIONS = "link_dimensions";
    public static final String SORTER = "sorter";
    public static final String LINE_SIZE = "line_size";
    public static final String ITEMS_MOVED = "items_moved";

    /** Lines shorter than this never count towards the "huge network" advancement. */
    static final int BIG_LINE = 1000;

    public record Instance(Optional<ContextAwarePredicate> player, String deed, long min) implements SimpleInstance {
        static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                Codec.STRING.fieldOf("deed").forGetter(Instance::deed),
                Codec.LONG.optionalFieldOf("min", 0L).forGetter(Instance::min)).apply(i, Instance::new));
    }

    @Override
    public Codec<Instance> codec() {
        return Instance.CODEC;
    }

    public static void done(@Nullable Player player, String deed, long value) {
        if (player instanceof ServerPlayer sp) {
            Registration.DEEDS.get().trigger(sp, i -> i.deed().equals(deed) && value >= i.min());
        }
    }

    /** For things that happen on their own: credited to whoever placed the pipe, if they are online. */
    static void byOwner(MinecraftServer server, @Nullable UUID owner, String deed, long value) {
        ServerPlayer player = owner == null ? null : server.getPlayerList().getPlayer(owner);
        if (player != null) {
            done(player, deed, value);
        }
    }
}
