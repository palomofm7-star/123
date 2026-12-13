package com.cyberradio.network;

import com.cyberradio.CyberRadio;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Cliente -> servidor: volumen deseado (0-100). El servidor lo limita a ese rango. */
public record SetVolumePayload(int volume) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SetVolumePayload> TYPE =
            new CustomPacketPayload.Type<>(CyberRadio.id("set_volume"));

    public static final StreamCodec<ByteBuf, SetVolumePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SetVolumePayload::volume,
            SetVolumePayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
