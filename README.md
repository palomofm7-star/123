# CyberRadio

Radio online en streaming para **Minecraft 1.21.1 · NeoForge 21.1.x · Java 21**, con menú y HUD cyberpunk (neón cian/magenta, glitch, scanlines), espectro de audio FFT en tiempo real, letras sincronizadas, efectos con los bajos y estado sincronizado entre jugadores.

> **Estado de verificación (léelo antes de compilar):** el motor de audio (decodificación MP3, metadatos ICY, FFT, letras, salto sincronizado, reconexión) está probado con 40 comprobaciones automáticas. El código de red y de interfaz está contrastado contra el código fuente de NeoForge 1.21.1, pero **no he podido ejecutar `./gradlew build` ni abrir Minecraft** desde mi entorno (sin acceso a los repositorios Maven). Si el primer `build` marca algún error, pégame el mensaje: serán ajustes pequeños. Detalle en la sección [10](#10-qué-se-ha-verificado-y-qué-no).

---

## Índice

1. [Qué incluye](#1-qué-incluye)
2. [Estructura del proyecto](#2-estructura-del-proyecto)
3. [Compilar y ejecutar, paso a paso](#3-compilar-y-ejecutar-paso-a-paso)
4. [Configurar estaciones](#4-configurar-estaciones-stationsjson)
5. [Probarlo sin internet](#5-probarlo-sin-internet)
6. [Uso en el juego](#6-uso-en-el-juego)
7. [Multijugador: diseño](#7-multijugador-cómo-está-diseñado)
8. [Configuración del cliente](#8-configuración-del-cliente)
9. [Lo que no se puede hacer exactamente como se pidió](#9-lo-que-no-se-puede-hacer-exactamente-como-se-pidió-y-la-alternativa)
10. [Qué se ha verificado (y qué no)](#10-qué-se-ha-verificado-y-qué-no)
11. [Solución de problemas](#11-solución-de-problemas)
12. [Extender el mod](#12-extender-el-mod)
13. [Licencias](#13-licencias)

---

## 1. Qué incluye

- **Estaciones** definidas por ti en `config/cyberradio/stations.json`: id, nombre, URL de streaming, logo, color neón y letras opcionales.
- **Audio en streaming real** (HTTP/HTTPS, Icecast y Shoutcast, MP3) en un hilo propio, que **se mezcla** con el audio de Minecraft sin sustituirlo (sale por una línea de audio del sistema, independiente de OpenAL).
- **Menú overlay (tecla `I`)**: cuadros con logo y nombre arriba (la elegida, más grande, con borde neón y glitch), flechas ← → con transición animada, espectro FFT y volumen (barra + botones +/−) abajo, y panel de letras con degradado transparente abajo a la izquierda.
- **HUD compacto opcional** (`hudMode`): solo con el menú abierto o siempre visible.
- **Efectos con los bajos** (viñeta, temblor leve, brillo de bordes, partículas y destello opcional), configurables.
- **Sincronización multijugador** con paquetes `CustomPayload`: cada jugador elige su estación; el servidor guarda el estado y un reloj de sesión por estación.
- **"SIN SEÑAL"** con glitch y estática cuando el stream cae, con reintento automático (2, 4, 8, 16, 30 s).
- **Lectura de listas `.pls` / `.m3u`**, Shoutcast antiguo (`ICY 200 OK`) y mensajes claros para formatos no soportados (AAC, Ogg, HLS, páginas web).
- Tipografía futurista **Orbitron**, textos en **es_es / es_mx / es_ar / es_cl / es_ec / es_uy / es_ve** y **en_us**.

---

## 2. Estructura del proyecto

```
cyberradio/
├─ build.gradle · gradle.properties · settings.gradle   Gradle (ModDevGradle) + JLayer en Jar-in-Jar
├─ gradlew · gradlew.bat · gradle/wrapper/              Wrapper de Gradle (no hay que instalar Gradle)
├─ README.md · LICENSE · THIRD_PARTY_NOTICES.md
├─ docs/stations.example.json                           Ejemplo de stations.json
├─ tools/
│  ├─ test_radio_server.py                              Servidor de radio de PRUEBA (live, loop, ICY, .pls, ...)
│  ├─ gen_test_mp3.py                                   Genera un MP3 de prueba de 10 s
│  └─ test_lyrics.lrc                                   Letra de ejemplo para ese MP3
└─ src/main/
   ├─ templates/META-INF/neoforge.mods.toml             Metadatos del mod (Gradle rellena los ${...})
   ├─ resources/
   │  ├─ cyberradio/stations_default.json               Se copia a config/ en el primer arranque
   │  └─ assets/cyberradio/
   │     ├─ lang/                                       en_us.json, es_es.json (+ variantes hispanoamericanas)
   │     ├─ font/                                       cyber.json, orbitron.ttf, OFL.txt
   │     └─ textures/gui/{stations,hud}/                Logos y texturas del HUD (placeholders)
   └─ java/com/cyberradio/
      ├─ CyberRadio.java            @Mod común: registra paquetes y eventos de servidor
      ├─ CyberRadioClient.java      @Mod(dist = CLIENT): config, teclas, capas del HUD, eventos
      ├─ Config.java · HudMode.java Configuración del cliente (ModConfigSpec)
      ├─ station/                   Station (record) · StationRegistry (lee y valida el JSON)
      ├─ network/                   4 paquetes + ModNetwork (registro)
      ├─ server/RadioServer.java    Estado por jugador y sesiones por estación
      └─ client/
         ├─ ClientRadio.java        Controlador: UI optimista + reconciliación con el servidor
         ├─ AudioManager.java       Fachada de audio, volumen, FFT y letras actuales
         ├─ ClientEvents · KeyBindings · ClientHooks · LyricsLoader
         ├─ audio/                  StreamPlayer · FftAnalyzer · IcyInputStream · PcmRing · JavaSoundSink · AudioSink
         ├─ net/                    Http (con respaldo para Shoutcast v1) · NetIO
         ├─ lyrics/                 LrcParser · LyricsTrack
         └─ gui/                    RadioScreen · RadioHudLayer · EffectsLayer · BassEffects · LyricsView
                                    SpectrumView · LogoManager · CyberDraw · CyberTheme · Visuals
```

Correspondencia con lo que pedía el encargo:

| Pieza solicitada | Clase(s) |
|---|---|
| Main mod class | `CyberRadio` (común) y `CyberRadioClient` (solo cliente, con `@Mod(dist = Dist.CLIENT)`) |
| Configuración | `Config` (cliente) y `station/StationRegistry` (`stations.json`) |
| Gestor de audio | `client/AudioManager` + `client/audio/StreamPlayer` |
| Gestor de estaciones | `station/StationRegistry` y `client/ClientRadio` |
| Paquetes de red | `network/*` (cambiar estación, volumen, encender/apagar, estado) y `server/RadioServer` |
| Pantalla del menú (`Screen`) | `client/gui/RadioScreen` |
| Overlay del HUD (`GuiGraphics`) | `RadioHudLayer` y `EffectsLayer`, registrados con **`RegisterGuiLayersEvent`** (el sistema de capas de NeoForge 1.21.1, que sustituye a `RenderGuiEvent.Post` para esto) |
| Manejador de teclas (`KeyMapping`) | `client/KeyBindings` + `client/ClientEvents` |
| Analizador FFT | `client/audio/FftAnalyzer` |

Separación cliente/servidor: en 1.21.1 no hacen falta proxies ni `DistExecutor`. Se usan **dos clases `@Mod`** con el mismo id (una común y otra con `dist = CLIENT`) y todo lo que toca clases del cliente vive bajo `com.cyberradio.client`, que nunca se referencia desde código común salvo dentro de la lambda del paquete servidor→cliente (`ModNetwork` → `ClientHooks`), que solo se ejecuta en el cliente.

---

## 3. Compilar y ejecutar, paso a paso

### Requisitos
- **JDK 21** (por ejemplo Temurin/Adoptium). Comprueba con `java -version`.
- Conexión a internet la primera vez: Gradle descarga Minecraft, NeoForge y JLayer (puede tardar varios minutos y ocupar ~1 GB).
- No hace falta instalar Gradle: el proyecto trae el *wrapper*.

### Compilar el .jar
1. Abre una terminal en la carpeta `cyberradio/`.
2. Ejecuta:
   - Linux / macOS: `chmod +x gradlew` (solo si hace falta) y luego `./gradlew build`
   - Windows: `gradlew.bat build`
3. El mod queda en **`build/libs/cyberradio-1.0.0.jar`** (lleva JLayer dentro, no hay que instalar nada más).
4. Cópialo a la carpeta `mods/` de una instancia de **NeoForge 21.1.x para Minecraft 1.21.1**.

### Probar en desarrollo
| Comando | Qué hace |
|---|---|
| `./gradlew runClient` | Abre Minecraft con el mod (carpeta `run/`). |
| `./gradlew runServer` | Servidor dedicado de desarrollo. La primera vez se detiene pidiendo el EULA: edita `run/eula.txt` y pon `eula=true`. |

En **IntelliJ IDEA**: *File → Open* sobre `build.gradle` → *Open as Project*; al sincronizar aparecen las configuraciones `runClient` y `runServer`.

Para conectar el cliente de desarrollo al servidor de desarrollo, el cliente va con una cuenta sin autenticar, así que pon **`online-mode=false`** en `run/server.properties` y conéctate a `localhost`. Para probar la sincronización entre **dos jugadores** lo más cómodo es dos instancias de tu launcher con el `.jar` ya compilado, ambas conectadas a ese servidor.

---

## 4. Configurar estaciones (`stations.json`)

En el primer arranque se crea **`config/cyberradio/stations.json`** con 3 estaciones **ficticias** (NEON FM, GLITCH 88, CHROME WAVE). Sus URLs (`tu-servidor.example`) no existen: verás "SIN SEÑAL" hasta que pongas streams reales. Tras editar el archivo, pulsa **`R`** en el menú (o reinicia). Los errores del archivo se muestran en rojo arriba del menú y en `logs/latest.log` (busca `stations.json`).

```json
{
  "stations": [
    {
      "id": "neon_fm",
      "name": "NEON FM",
      "streamUrl": "https://mi-servidor.com:8000/neonfm.mp3",
      "logoUrl": "builtin:neon",
      "color": "#00F0FF"
    },
    {
      "id": "chrome_wave",
      "name": "CHROME WAVE",
      "streamUrl": "https://mi-servidor.com/chromewave.mp3",
      "logoUrl": "file:logos/chrome.png",
      "color": "#B26BFF",
      "mode": "loop",
      "durationSeconds": 213,
      "lyricsUrl": "file:lyrics/chromewave.lrc",
      "lyricsOffsetMs": -200
    }
  ]
}
```

| Campo | Obligatorio | Descripción |
|---|---|---|
| `id` | sí (o `name`) | Identificador único: se normaliza a minúsculas, números, `_` y `-` (máx. 32). **Es lo que viaja por la red**, así que todos los jugadores de un servidor deben usar los mismos ids (reparte el mismo `stations.json`). |
| `name` | no | Nombre visible (por defecto, el id). |
| `streamUrl` | **sí** | URL `http://` o `https://` de un **stream MP3**, o de una lista `.pls`/`.m3u` que apunte a uno. (`url` también vale.) |
| `logoUrl` | no | `builtin:neon` · `builtin:glitch` · `builtin:chrome` (incluidos), `file:ruta.png` (dentro de `config/cyberradio/`) o una URL `http(s)` a PNG/JPG/GIF/BMP. Se reescala a 128×128. Sin logo, o si falla, se usa uno genérico. |
| `color` | no | Color de acento neón `#RRGGBB` (por defecto cian). Tiñe bordes, brillos y el nombre. |
| `lyricsUrl` | no | Letras `.lrc`/`.txt` con marcas `[mm:ss.xx]`: URL `http(s)` o `file:ruta` (dentro de `config/cyberradio/`). También vale una respuesta JSON con el campo `syncedLyrics`. La URL admite `{artist}` y `{title}` (ver sección 9). |
| `lyricsOffsetMs` | no | Ajuste fino del reloj de letras en ms (negativo = antes). |
| `mode` | no | `live` (por defecto) o `loop` (archivo MP3 en bucle sincronizado por el reloj del servidor). |
| `durationSeconds` | solo `loop` | Duración exacta del archivo. Sin ella, el modo `loop` empieza por el principio y no sincroniza. |

**Formatos de audio:** MP3 (MPEG-1/2/2.5 capa III, CBR o VBR). **No** se soportan AAC/AAC+, Ogg/Vorbis/Opus, FLAC ni HLS (`.m3u8`): el menú muestra "SIN SEÑAL" con el motivo y no reintenta. Casi todas las emisoras Icecast/Shoutcast ofrecen un *mount* MP3.

---

## 5. Probarlo sin internet

El proyecto incluye un servidor de radio de prueba (Python 3) que emula Icecast.

```bash
pip install lameenc                         # solo para generar el MP3 de prueba
python3 tools/gen_test_mp3.py test.mp3      # 10 s: 1 kHz y luego 2 kHz, con bombo de 60 Hz
python3 tools/test_radio_server.py test.mp3 --lrc tools/test_lyrics.lrc
```

Añade estas dos estaciones a `stations.json` y pulsa `R` en el menú:

```json
{ "id": "test_live", "name": "TEST LIVE", "streamUrl": "http://localhost:8000/live",
  "logoUrl": "builtin:neon", "color": "#00F0FF" },
{ "id": "test_loop", "name": "TEST LOOP", "streamUrl": "http://localhost:8000/file.mp3",
  "logoUrl": "builtin:chrome", "color": "#B26BFF", "mode": "loop", "durationSeconds": 10,
  "lyricsUrl": "http://localhost:8000/lyrics.lrc" }
```

Qué deberías ver:

- **TEST LIVE**: el espectro marca un pico a ~1 kHz y, a los 5 s, salta a ~2 kHz; los bajos disparan los efectos (viñeta, temblor, partículas); en "ahora suena" aparece el título ICY (`Test Artist - Neon Rain`).
- **TEST LOOP**: la letra aparece abajo a la izquierda y sigue la canción; al terminar los 10 s vuelve a empezar. Si entras con un segundo jugador a mitad, **empieza en el mismo punto** que el primero (modo `loop`).
- Mata el servidor (`Ctrl+C`): aparece **SIN SEÑAL** con glitch y estática; al volver a lanzarlo, reconecta solo.
- Otras rutas de prueba: `/stream.pls`, `/stream.m3u` (listas que sí funcionan) y `/aac`, `/hls.m3u8`, `/page.html` (formatos no soportados: deben mostrar SIN SEÑAL con el motivo).

Para una emisora real de prueba, busca un stream MP3 directo de cualquier emisora que lo publique (Icecast/Shoutcast) y pégalo en `streamUrl`. No he podido probar emisoras reales desde mi entorno.

---

## 6. Uso en el juego

| Entrada | Acción |
|---|---|
| **`I`** | Abre/cierra el menú (cámbiala en *Controles → CyberRadio* si choca con otro mod). |
| **← / →**, rueda sobre las tarjetas, clic en una tarjeta | Cambia de estación (la animación es inmediata; el audio cambia al dejar de pulsar ~0,2 s). Sintonizar enciende la radio. |
| **↑ / ↓**, rueda abajo, botones **− / +**, clic o arrastre en la barra | Volumen (paso configurable). |
| **M** o botón **ON/OFF** | Enciende o apaga (al apagar se cierra la conexión). |
| **R** o botón **R** | Recarga `stations.json`. |
| **Enter** | Fuerza una reconexión inmediata. |
| **Esc** o **`I`** | Cierra el menú. |

Teclas opcionales (sin asignar por defecto, en *Controles → CyberRadio*): encender/apagar, estación siguiente/anterior y volumen ±, para usar la radio sin abrir el menú.

**HUD fuera del menú** (`hudMode` en la configuración):
- `MENU_ONLY` *(por defecto)*: espectro, volumen y letras solo con el menú abierto.
- `ALWAYS`: además, un bloque compacto abajo a la derecha (estación, mini-espectro, volumen) y las letras abajo a la izquierda, siempre que la radio esté encendida. No se dibuja con el menú abierto.
- `OFF`: solo el menú.

Arriba a la izquierda del menú se indica si estás **SINCRONIZADO** con un servidor que tiene el mod o en **MODO LOCAL** (servidor sin el mod).

---

## 7. Multijugador: cómo está diseñado

**Decisión de diseño:** cada jugador elige su propia estación (estado por jugador). El servidor lleva además una **sesión por estación**: el instante (reloj del servidor) en que se sintonizó el primer oyente.

```
Jugador A ── SelectStation("neon_fm") ──▶ SERVIDOR ── RadioState(neon_fm, vol, on, inicioSesión, horaServidor) ──▶ Jugador A
Jugador B ── SelectStation("neon_fm") ──▶ SERVIDOR ── RadioState(…, MISMO inicioSesión, …)                      ──▶ Jugador B
                        cada cliente descarga el audio directamente de la URL de la estación
```

| Paquete | Sentido | Contenido |
|---|---|---|
| `cyberradio:select_station` | cliente → servidor | id de estación (`""` = ninguna) |
| `cyberradio:set_volume` | cliente → servidor | volumen 0-100 |
| `cyberradio:set_enabled` | cliente → servidor | encendida / apagada |
| `cyberradio:radio_state` | servidor → cliente | estación, volumen, encendida, inicio de sesión, hora del servidor |

- **La interfaz refleja el estado real del servidor.** Al pulsar, la UI cambia al instante (optimista) y el cliente envía la petición agrupada; cuando llega `radio_state`, la UI se alinea con él. Si el servidor no responde en 3 s o rechaza el cambio, la UI vuelve al estado real.
- **El servidor no se fía del cliente:** valida el id con `^[a-z0-9_-]{1,32}$`, limita el volumen a 0-100 y descarta peticiones de un mismo tipo a más de ~12 por segundo.
- **Los paquetes son opcionales** (`.optional()`): un cliente con el mod puede entrar a un servidor vanilla (usa el *modo local*) y un cliente vanilla puede entrar a un servidor con el mod.
- **Persistencia:** el estado del servidor vive en memoria. El cliente recuerda su última estación, volumen y encendido (en `cyberradio-client.toml`) y los reenvía al entrar.
- **Misma estación = mismo punto de la canción:** en `mode: "loop"` cada cliente salta al byte del archivo que corresponde a `horaServidor − inicioSesión` (con HTTP `Range`, saltando la etiqueta ID3). En radios en directo, todos reciben ya el mismo flujo en vivo (ver sección 9 para los matices).

---

## 8. Configuración del cliente

Archivo `config/cyberradio-client.toml` (también en *Mods → CyberRadio → Configurar*).

| Clave | Por defecto | Descripción |
|---|---|---|
| `hudMode` | `MENU_ONLY` | `OFF` · `MENU_ONLY` · `ALWAYS` |
| `volumeStep` | `5` | Paso de volumen (1-25). |
| `followMasterVolume` | `true` | Multiplica por el volumen general de Minecraft. |
| `cyberFont` | `true` | Tipografía Orbitron. Si se ve rara a tu tamaño de GUI, ponlo en `false`. |
| `spectrumBars` | `48` | Barras del espectro (16-96). |
| `lyricsEnabled` | `true` | Mostrar el panel de letras. |
| `effects.enabled` | `true` | Interruptor general de los efectos de bajos. |
| `effects.intensity` | `1.0` | 0 = ninguno · 2 = máximo. |
| `effects.bassSensitivity` | `1.0` | Más alto = reacciona con golpes más suaves. |
| `effects.vignette` / `shake` / `glow` / `particles` | `true` | Viñeta, temblor leve del HUD/menú (no mueve la cámara), brillo de bordes, partículas. |
| `effects.flash` | **`false`** | Destello de pantalla. Desactivado a propósito: los destellos pueden afectar a personas sensibles a la luz. |
| `state.*` | — | Última estación/volumen/encendido (se actualiza solo). |

---

## 9. Lo que no se puede hacer exactamente como se pidió (y la alternativa)

| Requisito | Realidad | Alternativa implementada |
|---|---|---|
| "Todos escuchan lo mismo al mismo tiempo" con un stream **en directo** | El servidor de Minecraft no retransmite audio: cada cliente se conecta a la emisora. Un directo ya es común a todos, pero cada oyente va unos segundos desfasado (el "burst" inicial de Icecast, búferes). No se puede alinear al milisegundo sin que el servidor re-emita el audio. | El servidor sincroniza **estado y reloj de sesión**. Para sincronía real hay **`mode: "loop"`** (archivo finito): todos saltan al mismo punto con HTTP `Range`. |
| HLS ("si es HLS, usar una librería adecuada") | JLayer solo decodifica MP3, y HLS es AAC en segmentos TS. | Se detecta y se avisa con un mensaje claro. Usa el *mount* MP3 de la emisora o retranscodifica con ffmpeg a un Icecast MP3. Se pueden añadir decodificadores (ver sección 12). |
| AAC / Ogg / Opus | Igual: solo MP3. | Mensaje claro, sin reintentos infinitos. |
| Letras sincronizadas en una radio **en directo** | Un LRC es de *una* canción; una radio en directo emite cualquiera. | Las letras siguen la posición del archivo en `loop`; en directo, el reloj se reinicia en cada cambio de título (metadatos ICY) y la `lyricsUrl` admite `{artist}`/`{title}` para consultar un servicio de letras por canción. Un servicio como LRCLIB devuelve JSON con `syncedLyrics`, que se entiende — formato que recuerdo de su documentación, compruébalo; no he podido probarlo desde mi entorno. El desajuste típico es de uno o dos segundos: usa `lyricsOffsetMs`. |
| Mezclarse con el audio de Minecraft | Se mezcla, pero a nivel de sistema operativo (Java Sound), no dentro de OpenAL. | Consecuencia: sale por el **dispositivo de audio predeterminado del sistema**, no por el que elijas en las opciones de sonido de Minecraft. El volumen sí sigue al volumen general de Minecraft. |
| `java.desktop` | Java Sound y `ImageIO` (logos por URL) lo necesitan. Un launcher con un runtime recortado podría no tenerlo. | Si falta, el estado muestra "audio no disponible" y no se reintenta. El JDK 21 de desarrollo sí lo trae. |

---

## 10. Qué se ha verificado (y qué no)

**Verificado con pruebas automáticas** (decodificación MP3 real con JLayer contra un servidor HTTP de prueba, usando una tarjeta de sonido simulada):
FFT (440 Hz, 1 kHz y 5 kHz detectados en su barra), detector de bajos (12 golpes en 6 s para 12 reales, tras corregir un doble disparo que encontré), analizador LRC (offset, varias marcas por línea, marcas por palabra), metadatos ICY (UTF-8 y ISO-8859-1), streaming en vivo con el espectro sincronizado con lo que *suena* (no con lo que se decodifica), reloj de letras, **salto por `Range` al byte correcto saltándose una etiqueta ID3 de 4 KB**, reinicio del bucle sin tratarlo como error, Shoutcast antiguo (`ICY 200 OK`, que `HttpURLConnection` rechaza), listas `.pls`/`.m3u`, rechazo claro de AAC/HLS/HTML y reconexión tras caída del servidor. Resultado: **40/40**.

**Contrastado con el código fuente de NeoForge 1.21.1** (firmas exactas): `PayloadRegistrar` (`optional()`, `playToServer/ToClient`), `RegisterPayloadHandlersEvent.registrar(String)`, `RegisterGuiLayersEvent`, `LayeredDraw.Layer`, `ClientTickEvent.Post`, `ClientPlayerNetworkEvent.LoggingIn/Out`, `KeyMapping` con `IKeyConflictContext`, `ModContainer.registerConfig`, `ConfigurationScreen`, `hasChannel`, y las sobrecargas de `GuiGraphics.blit/fillGradient/drawString` que usa NeoForge.

**No verificado** (no tengo acceso a Maven/Minecraft desde mi entorno):
- Que `./gradlew build` compile a la primera. Los errores que pueden aparecer son de nombres de métodos de Minecraft en la interfaz (`GuiGraphics`, `Screen`, `NativeImage`), que escribí de memoria de la API 1.21.1 y solo en parte pude contrastar.
- Las coordenadas Maven de JLayer: `com.googlecode.soundlibs:jlayer:1.0.1.4` (si Gradle no la resuelve, busca el artefacto `jlayer` en search.maven.org y ajusta `jlayer_version`).
- El aspecto real en pantalla (tamaños de la tipografía, posiciones) y la salida por una tarjeta de sonido real.
- Emisoras reales de internet.

---

## 11. Solución de problemas

| Síntoma | Causa probable | Qué hacer |
|---|---|---|
| **SIN SEÑAL** + `HTTP 404/403` | URL incorrecta o emisora que bloquea | Prueba la URL en el navegador/VLC. Algunas emisoras exigen otro *mount* o `;` al final (`http://host:puerto/;`). |
| **SIN SEÑAL** + `formato no soportado` | AAC/Ogg/HLS/página web | Usa un stream MP3 directo. |
| **SIN SEÑAL** + `tiempo de espera agotado` / `servidor desconocido` | Red caída, DNS, firewall | Reintenta con Enter; revisa la URL. |
| **SIN SEÑAL** + `audio no disponible` | Falta Java Sound en el runtime | Usa un JDK/JRE completo 21 en tu launcher. |
| Estado "EN VIVO" pero no se oye | Volumen general de Minecraft a 0 (con `followMasterVolume`), volumen de la radio a 0, o dispositivo de salida del sistema | Sube ambos volúmenes; recuerda que sale por el dispositivo predeterminado del sistema. |
| Logo genérico | Falló la descarga/lectura | Mira `logs/latest.log` (`No se pudo cargar el logo`). Usa PNG/JPG; `file:` solo dentro de `config/cyberradio/`. |
| Texto raro o borroso | La fuente Orbitron a tu escala de GUI | `cyberFont = false`. |
| La tecla `I` no abre el menú | Choque con otro mod | *Controles → CyberRadio*. |
| El menú se ve apretado | Ventana muy baja | El diseño se adapta desde ~200 px de alto de GUI; sube la resolución o baja la escala de GUI. |
| Error de Gradle: no resuelve `jlayer` | Sin red / coordenadas | Ver sección 10. |
| Conflicto de clases `javazoom` con otro mod | Otro mod incluye JLayer sin reubicar | Quita ese mod o reubica el paquete (Shadow). |

Los mensajes del reproductor llevan el prefijo `[stream]` en `logs/latest.log`.

---

## 12. Extender el mod

- **Otro códec (AAC, Ogg...):** lo único específico de MP3 es el bucle de decodificación de `StreamPlayer.runOnce()` (JLayer → PCM de 16 bits). La salida (`AudioSink`), el anillo PCM para el FFT, la red y los metadatos ya son independientes. Añade un decodificador que produzca el mismo PCM y elige por `Content-Type`.
- **Estaciones comunes del servidor:** reparte el mismo `stations.json` (por ejemplo dentro de un modpack, en `config/cyberradio/`). Si prefieres que el servidor mande la lista, añade un paquete servidor→cliente con las estaciones y úsalo en lugar de `StationRegistry` en modo sincronizado.
- **Persistir el estado en el servidor:** sustituye los mapas en memoria de `RadioServer` por *Data Attachments* de NeoForge.
- **Contador de oyentes por estación:** `RadioServer` ya conoce `listeners` de cada sesión; basta un paquete que lo difunda y mostrarlo en las tarjetas.

---

## 13. Licencias

Código del mod: **MIT** (`LICENSE`). Incluye **JLayer** (LGPL 2.1, sin modificar, en Jar-in-Jar) y la tipografía **Orbitron** (SIL OFL 1.1). Detalles en `THIRD_PARTY_NOTICES.md`.
