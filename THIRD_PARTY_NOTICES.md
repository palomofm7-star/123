# Avisos de terceros

El código de CyberRadio es MIT (ver `LICENSE`). El mod incluye o usa lo siguiente:

| Componente | Licencia | Cómo se incluye |
|---|---|---|
| **JLayer** (`com.googlecode.soundlibs:jlayer`, decodificador MP3, paquete `javazoom.jl.*`) | GNU LGPL 2.1 | Sin modificar, como jar independiente dentro del jar del mod (Jar-in-Jar, `META-INF/jarjar/`), de modo que puede sustituirse por otra versión compatible. |
| **Orbitron** (tipografía, `assets/cyberradio/font/orbitron.ttf`) | SIL Open Font License 1.1 — Copyright 2018 The Orbitron Project Authors (https://github.com/theleagueof/orbitron) | Sin modificar. El texto completo de la licencia está en `assets/cyberradio/font/OFL.txt` y debe acompañar a la fuente si la redistribuyes. |
| Texturas de `assets/cyberradio/textures/` | MIT (propias) | Generadas para el proyecto; son marcadores de posición que puedes reemplazar. |
| Minecraft / NeoForge | — | No se incluyen; son dependencias de compilación y ejecución. |

Esto es información general, no asesoramiento legal: si vas a distribuir el mod, revisa las licencias originales.
