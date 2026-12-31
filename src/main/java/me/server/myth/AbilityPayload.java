package me.server.myth;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record AbilityPayload(int ability) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<AbilityPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("myth", "ability"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AbilityPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, AbilityPayload::ability, AbilityPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
