package com.dz.robotb;

import static org.junit.Assert.assertEquals;

import com.dz.robotb.Spie.Colore;
import org.junit.Test;

public class SpieTest {
  static final long MIN = 60000;
  final Sorveglia.Segni s = new Sorveglia.Segni();
  { s.risponde = s.robot = s.aperto = s.condividi = true; }

  Colore c(boolean sano, long guasto, long ponte, long ordini, String rosso, String arancio, boolean carica) {
    return Spie.scegli(true, s, sano, guasto, ponte, MIN, ordini, rosso, arancio, carica);
  }

  @Test public void verdeSoloSeTuttoBene() {
    assertEquals(Colore.VERDE, c(true, 0, 1000, MIN, "", "", true));
    assertEquals("browser fermo da poco", Colore.NIENTE, c(false, MIN, 1000, MIN, "", "", true));
    assertEquals("ponte zitto da 2 minuti", Colore.NIENTE, c(true, 0, 2 * MIN, MIN, "", "", true));
    assertEquals("ordini mai controllati", Colore.NIENTE, c(true, 0, 1000, -1, "", "", true));
    assertEquals("controllo ordini vecchio", Colore.NIENTE, c(true, 0, 1000, 16 * MIN, "", "", true));
    assertEquals("cavo senza corrente", Colore.NIENTE, c(true, 0, 1000, MIN, "", "", false));
    s.condividi = false;
    assertEquals("robot in pausa", Colore.NIENTE, c(true, 0, 1000, MIN, "", "", true));
  }

  @Test public void salutiPochiEDiGiorno() {
    for (long g = 20000; g < 20400; g++) {
      java.util.Set<Integer> visti = new java.util.TreeSet<>();
      for (int m = 0; m < 1440; m++) {
        int f = Spie.fascia(g, m);
        if (f < 0) continue;
        visti.add(f);
        org.junit.Assert.assertTrue("orario " + m, m >= 9 * 60 && m < 18 * 60);
      }
      assertEquals("quattro al giorno", Spie.FASCE.length, visti.size());
    }
    org.junit.Assert.assertNotEquals("minuto diverso ogni giorno", Spie.inizio(20000, 0), Spie.inizio(20001, 0));
  }

  @Test public void vinceIlPiuGrave() {
    assertEquals(Colore.ARANCIO, c(true, 0, 1000, MIN, "", "Rossi", true));
    assertEquals(Colore.ROSSO, c(true, 0, 1000, MIN, "ordine non entrato", "Rossi", true));
    assertEquals("arancio vecchio", Colore.NIENTE, c(true, 0, 1000, 16 * MIN, "", "Rossi", true));
  }

  @Test public void rossoAncheSenzaPonte() {
    assertEquals(Colore.ROSSO, c(true, 0, 10 * MIN, 16 * MIN, "", "", true));
    assertEquals(Colore.ROSSO, c(false, 10 * MIN, 1000, MIN, "", "", true));
  }

  @Test public void robotSpentoOInAggiornamento() {
    assertEquals(Colore.NIENTE, Spie.scegli(false, s, false, 60 * MIN, 60 * MIN, MIN, -1, "x", "x", true));
    s.aggiorna = true;
    assertEquals(Colore.NIENTE, c(false, 60 * MIN, 60 * MIN, MIN, "x", "x", true));
  }

  @Test public void grigiVicinoSempreDiversi() {
    assertEquals(0xFFFFFFFF, Spie.grigio(0, 1));
    for (int n = 2; n < 15; n++) for (int i = 0; i < n; i++)
      org.junit.Assert.assertNotEquals(n + " avvisi, posto " + i, Spie.grigio(i, n), Spie.grigio((i + 1) % n, n));
  }
}
