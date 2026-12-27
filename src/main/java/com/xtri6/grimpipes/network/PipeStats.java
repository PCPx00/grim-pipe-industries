package com.xtri6.grimpipes.network;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

/** How many items each player's pipes have moved in this world, saved with it. Only used for advancements. */
public final class PipeStats extends SavedData {
    private static final String NAME = "grimpipes_stats";
    private final Map<UUID, Long> items = new HashMap<>();

    private static PipeStats get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(PipeStats::new, PipeStats::load), NAME);
    }

    static void add(MinecraftServer server, Map<UUID, Long> moved) {
        PipeStats stats = get(server);
        moved.forEach((owner, n) -> {
            long total = stats.items.merge(owner, n, Long::sum);
            Deeds.byOwner(server, owner, Deeds.ITEMS_MOVED, total);
        });
        stats.setDirty();
    }

    public static long total(MinecraftServer server, UUID owner) {
        return get(server).items.getOrDefault(owner, 0L);
    }

    /** Catches up a player whose pipes passed a milestone while they were away. */
    public static void check(ServerPlayer player) {
        long total = get(player.server).items.getOrDefault(player.getUUID(), 0L);
        if (total > 0) {
            Deeds.done(player, Deeds.ITEMS_MOVED, total);
        }
    }

    private static PipeStats load(CompoundTag tag, HolderLookup.Provider registries) {
        PipeStats stats = new PipeStats();
        CompoundTag list = tag.getCompound("Items");
        for (String key : list.getAllKeys()) {
            try {
                stats.items.put(UUID.fromString(key), list.getLong(key));
            } catch (IllegalArgumentException ignored) {
                // not a player id: skip it
            }
        }
        return stats;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag list = new CompoundTag();
        items.forEach((owner, n) -> list.putLong(owner.toString(), n));
        tag.put("Items", list);
        return tag;
    }
}
