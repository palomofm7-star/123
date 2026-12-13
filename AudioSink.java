package com.cyberradio.client.audio;

/**
 * Salida de audio PCM de 16 bits, estéreo, little-endian.
 * Es una interfaz para poder sustituir la tarjeta de sonido por una simulada en las pruebas.
 */
public interface AudioSink {
    /** Abre la salida (sin empezar a reproducir todavía). */
    void open(int sampleRate) throws Exception;

    /** Empieza a reproducir lo que haya en el búfer. */
    void start();

    /** Escribe PCM. Bloquea mientras el búfer de salida esté lleno (así el hilo sigue el ritmo real del audio). */
    void write(byte[] data, int off, int len);

    /** Frames (4 bytes) ya escritos que TODAVÍA no han sonado. Sirve para sincronizar espectro y letras con lo que se oye. */
    long bufferedFrames();

    /** Corta el sonido al instante (descarta el búfer). Puede llamarse desde cualquier hilo. */
    void silence();

    /** Libera la salida. */
    void close();
}
