package com.habitrain.core.mixin.rest;

import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(ClientboundPlayerInfoUpdatePacket.class)
public interface RestAreaPlayerInfoPacketAccessor {
    @Accessor("entries")
    @Mutable
    void habitrain$setEntries(List<ClientboundPlayerInfoUpdatePacket.Entry> entries);
}
