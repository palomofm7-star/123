package com.cyberradio.network;

import com.cyberradio.CyberRadio;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Cliente -> servidor: "quiero escuchar esta estación" ("" = ninguna). */
public record SelectStationPayload(String stationId) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SelectStationPayload> TYPE =
            new CustomPacketPayload.Type<>(CyberRadio.id("select_station"));

    public static final StreamCodec<ByteBuf, SelectStationPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), SelectStationPayload::stationId,
            SelectStationPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
