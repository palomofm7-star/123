#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Genera un MP3 de prueba de 10 s para probar CyberRadio sin internet:
  - 1ª mitad (0-5 s): tono de 1 kHz;  2ª mitad (5-10 s): tono de 2 kHz  -> permite ver que el salto del modo "loop" cae donde debe
  - bombo de 60 Hz a 2 golpes por segundo                                  -> dispara los efectos de bajos
  - etiqueta ID3v2 de 4 KB al principio                                    -> comprueba que se salta bien

Requiere:  pip install lameenc
Uso:       python3 gen_test_mp3.py [salida.mp3]
"""
import math
import struct
import sys

import lameenc

RATE, DUR = 44100, 10.0
out = sys.argv[1] if len(sys.argv) > 1 else "test.mp3"

pcm = bytearray()
for n in range(int(RATE * DUR)):
    t = n / RATE
    f = 1000.0 if t < 5.0 else 2000.0
    s = 0.25 * math.sin(2 * math.pi * f * t)
    tk = t % 0.5
    s += 0.7 * math.exp(-tk / 0.08) * math.sin(2 * math.pi * 60 * tk)
    v = int(max(-1.0, min(1.0, s)) * 32767 * 0.9)
    pcm += struct.pack("<hh", v, v)

enc = lameenc.Encoder()
enc.set_bit_rate(128)
enc.set_in_sample_rate(RATE)
enc.set_channels(2)
enc.set_quality(2)
mp3 = enc.encode(bytes(pcm)) + enc.flush()

size = 4000
tag = b"ID3\x03\x00\x00" + bytes([(size >> 21) & 0x7F, (size >> 14) & 0x7F, (size >> 7) & 0x7F, size & 0x7F]) + b"\0" * size
with open(out, "wb") as f:
    f.write(tag + mp3)
print("Creado %s (%d bytes, 10 s, 128 kbps CBR)" % (out, len(tag + mp3)))
