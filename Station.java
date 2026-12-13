package com.cyberradio.station;

/**
 * Una estación de radio (una entrada de stations.json). Inmutable.
 *
 * @param id             identificador único: minúsculas, números, '_' o '-' (máx. 32). Es lo que viaja por la red.
 * @param name           nombre visible en el menú
 * @param streamUrl      URL http(s) del stream de audio (MP3 de Icecast/Shoutcast)
 * @param logoUrl        logo: URL http(s), "file:ruta" (relativa a config/cyberradio/) o "builtin:nombre"
 * @param color          color de acento neón (RGB, 0xRRGGBB)
 * @param lyricsUrl      letras (.lrc/.txt con marcas de tiempo, o JSON con "syncedLyrics"): URL http(s) o "file:ruta" dentro de config/cyberradio/; la URL admite {artist} y {title}. "" si no hay
 * @param lyricsOffsetMs ajuste fino del reloj de letras en ms (puede ser negativo)
 * @param loop           true = archivo MP3 finito en bucle, sincronizado por el reloj del servidor
 * @param durationSeconds duración del archivo (solo modo loop); 0 = desconocida
 */
public record Station(String id, String name, String streamUrl, String logoUrl, int color,
                      String lyricsUrl, int lyricsOffsetMs, boolean loop, int durationSeconds) {

    public boolean hasLyrics() {
        return lyricsUrl != null && !lyricsUrl.isBlank();
    }

    /** La URL de letras depende de la canción actual (usa {artist} o {title}). */
    public boolean lyricsNeedTitle() {
        return hasLyrics() && (lyricsUrl.contains("{title}") || lyricsUrl.contains("{artist}"));
    }
}
