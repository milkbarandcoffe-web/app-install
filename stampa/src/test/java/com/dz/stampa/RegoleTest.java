package com.dz.stampa;

import static org.junit.Assert.*;

import org.junit.Test;

public class RegoleTest {
  @Test public void attesaCresceEsiFerma() {
    assertEquals(2000, Servizio.attesa(1));
    assertEquals(30000, Servizio.attesa(5));
    assertEquals(30000, Servizio.attesa(500));
  }

  @Test public void elencoUscitiRestaIntero() {
    StringBuilder s = new StringBuilder(",");
    for (int i = 0; i < 400; i++) s.append(String.format("x%032d", i)).append(',');
    String x = Memoria.accorcia(s.toString());
    assertTrue(x.length() <= 8000 && x.startsWith(",x") && x.endsWith(String.format(",x%032d,", 399)));
    for (String id : x.substring(1).split(",")) assertEquals(33, id.length());
  }

  @Test public void rispostaDiErrore() {
    try { Posta.leggi("Errore: Codice sbagliato."); fail(); } catch (Exception e) { assertEquals("Errore: Codice sbagliato.", e.getMessage()); }
    try { Posta.leggi("<!DOCTYPE html>"); fail(); } catch (Exception e) { assertTrue(e.getMessage().contains("Google")); }
  }

  @Test public void bigliettoARighe() {
    assertEquals(java.util.Arrays.asList("aaa bbb", "cccc"), Stampa.aCapo("aaa bbb cccc", 8));
    assertEquals("EUR 1", new String(Stampa.codifica("€ 1")));
  }
}
