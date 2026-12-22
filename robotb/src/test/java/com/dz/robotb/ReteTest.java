package com.dz.robotb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReteTest {
  static final long T = 1797980000000L, S = 20000, MIN = 60000;

  @Test public void diarioSegnaSoloICambiVeri() {
    Diario d = new Diario("");
    assertFalse(d.passo(T, true, 'S', true));
    assertFalse(d.passo(T + S, true, 'A', true));       // un giro solo: passaggio, non si segna
    assertFalse(d.passo(T + 2 * S, true, 'S', true));
    assertTrue(d.passo(T + 3 * S, false, 'S', true));
    assertFalse(d.passo(T + 4 * S, false, 'N', false));
    assertTrue(d.passo(T + 5 * S, false, 'N', false));
    assertEquals((T + 3 * S) + ":cavo-;" + (T + 4 * S) + ":rete:N;" + (T + 4 * S) + ":net-", d.testo());
    assertEquals(T + 4 * S, d.daQuando);
  }

  @Test public void mandateSiTolgonoLeNuoveRestano() {
    Diario d = new Diario("");
    d.passo(T, true, 'S', true); d.passo(T + S, false, 'S', true);
    String t = d.testo();
    d.passo(T + 2 * S, true, 'S', true);
    d.mandate(t);
    assertEquals((T + 2 * S) + ":cavo+", d.testo());
    assertEquals(d.testo(), new Diario(d.testo() + ";rotta;").testo());
  }

  @Test public void telefonoSpento() {
    Diario d = new Diario("");
    assertFalse(d.avvio(T, T + MIN));                    // riavvio normale
    assertFalse(d.avvio(0, T));
    assertTrue(d.avvio(T, T + 60 * MIN));
    assertEquals(T + ":spento;" + (T + 60 * MIN) + ":avvio", d.testo());
  }

  @Test public void nonCresceSenzaFine() {
    Diario d = new Diario("");
    for (int i = 0; i < 500; i++) d.passo(T + i * S, i % 2 == 0, 'S', true);
    assertEquals(Diario.MAX, d.voci.size());
  }

  @Test public void qualeRete() {
    assertEquals('S', Ritorno.stato("10.0.50.77", "10.0.50.151"));
    assertEquals('A', Ritorno.stato("10.0.5.77", "10.0.50.151"));
    assertEquals('A', Ritorno.stato("192.168.1.20", "10.0.50.151"));
    assertEquals('N', Ritorno.stato("", "10.0.50.151"));
    assertEquals('?', Ritorno.stato("192.168.1.20", ""));
  }

  @Test public void ritornoSemprePiuDiRado() {
    Ritorno r = new Ritorno(MIN);
    StringBuilder b = new StringBuilder();
    for (int i = 0; i <= 100 * 3; i++) if (r.tocca(i * S, true, true)) b.append(i / 3).append(' ');
    assertEquals("3 8 18 38 68 98 ", b.toString());
    assertFalse(r.tocca(101 * MIN, false, true));        // tornato: si ricomincia da capo
    assertFalse(r.tocca(102 * MIN, true, true));
    assertTrue(r.tocca(105 * MIN, true, true));
    assertFalse(r.tocca(200 * MIN, true, false));        // il robot lavora: si aspetta
    assertTrue(r.tocca(201 * MIN, true, true));
  }
}
