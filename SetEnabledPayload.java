package com.cyberradio.network;

import com.cyberradio.CyberRadio;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Cliente -> servidor: radio encendida (true) o apagada (false). */
public record SetEnabledPayload(boolean enabled) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SetEnabledPayload> TYPE =
            new CustomPacketPayload.Type<>(CyberRadio.id("set_enabled"));

    public static final StreamCodec<ByteBuf, SetEnabledPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, SetEnabledPayload::enabled,
            SetEnabledPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
