package com.cyberradio.network;

import com.cyberradio.CyberRadio;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Servidor -> cliente: estado REAL de la radio de ese jugador. El servidor lo manda al entrar y tras cada
 * petición del cliente; la interfaz siempre refleja lo que dice este paquete.
 *
 * @param stationId      estación activa ("" = ninguna)
 * @param volume         volumen 0-100
 * @param enabled        radio encendida
 * @param sessionStartMs instante (reloj del SERVIDOR, epoch ms) en que empezó la sesión de esa estación,
 *                       es decir, cuando se sintonizó el primer oyente. 0 si no hay sesión.
 * @param serverNowMs    reloj del servidor al enviar el paquete (el cliente calcula su desfase con él)
 */
public record RadioStatePayload(String stationId, int volume, boolean enabled, long sessionStartMs, long serverNowMs)
        implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<RadioStatePayload> TYPE =
            new CustomPacketPayload.Type<>(CyberRadio.id("radio_state"));

    public static final StreamCodec<ByteBuf, RadioStatePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), RadioStatePayload::stationId,
            ByteBufCodecs.VAR_INT, RadioStatePayload::volume,
            ByteBufCodecs.BOOL, RadioStatePayload::enabled,
            ByteBufCodecs.VAR_LONG, RadioStatePayload::sessionStartMs,
            ByteBufCodecs.VAR_LONG, RadioStatePayload::serverNowMs,
            RadioStatePayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
