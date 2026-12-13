package com.cyberradio.client.audio;

/** Estado del stream de audio, visible para la interfaz. */
public enum StreamStatus {
    /** Radio apagada o sin estación. */
    IDLE,
    /** Abriendo la conexión HTTP. */
    CONNECTING,
    /** Conectado; llenando el búfer inicial. */
    BUFFERING,
    /** Sonando. */
    PLAYING,
    /** Error de red o de decodificación; se reintenta solo con espera creciente. */
    NO_SIGNAL
}
