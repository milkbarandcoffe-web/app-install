// Audio compresso a 8 bit per campione (G.711 mu-law): meta peso, e la pagina attacca i pezzi uno all'altro senza buchi.
package com.dz.webcam;

final class MuLaw {
  static byte codifica(short x) {
    int s = x, segno = 0;
    if (s < 0) { s = -s; segno = 0x80; }
    s = Math.min(s, 32635) + 0x84;
    int e = 7;
    for (int m = 0x4000; (s & m) == 0 && e > 0; m >>= 1) e--;
    return (byte) ~(segno | (e << 4) | ((s >> (e + 3)) & 0x0F));
  }

  // Uguale alla lettura della pagina (paginarobot.html, camSuono).
  static int leggi(byte b) {
    int u = ~b & 0xFF, v = ((((u & 0x0F) << 3) + 0x84) << ((u >> 4) & 7)) - 0x84;
    return (u & 0x80) != 0 ? -v : v;
  }
}
