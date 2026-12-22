package com.dz.webcam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MuLawTest {
  @Test public void andataERitorno() {
    for (int x = -32768; x <= 32767; x += 7) {
      int y = MuLaw.leggi(MuLaw.codifica((short) x));
      assertTrue(x + " -> " + y, Math.abs(x - y) <= Math.abs(x) * 0.04 + 8);
    }
  }
  @Test public void silenzio() { assertEquals(0, MuLaw.leggi(MuLaw.codifica((short) 0))); }
}
