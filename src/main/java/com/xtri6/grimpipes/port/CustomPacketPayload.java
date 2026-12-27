package com.xtri6.grimpipes.port;

import net.minecraft.resources.ResourceLocation;

/** A packet of this mod. */
public interface CustomPacketPayload {
    record Type<T extends CustomPacketPayload>(ResourceLocation id) {
    }

    Type<? extends CustomPacketPayload> type();
}
