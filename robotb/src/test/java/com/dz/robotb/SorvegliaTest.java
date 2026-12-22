package com.dz.robotb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.dz.robotb.Sorveglia.Azione;
import com.dz.robotb.Sorveglia.Segni;

import org.junit.Test;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntFunction;

public class SorvegliaTest {
  static final long MIN = 60000, GIORNO = 1766000000000L;

  static Segni sano() { Segni s = new Segni(); s.risponde = s.robot = s.aperto = s.condividi = true; return s; }
  static Segni muto() { Segni s = new Segni(); s.robot = true; return s; }
  static Segni chiuso() { Segni s = sano(); s.aperto = false; return s; }
  static Segni pagina() { Segni s = sano(); s.etaPagina = 10 * MIN; return s; }

  // minuto -> azione, un giro ogni 20 s
  static Map<Integer, Azione> gira(Sorveglia r, int minuti, boolean ponte, boolean rete, IntFunction<Segni> f) {
    Map<Integer, Azione> m = new TreeMap<>();
    for (int i = 0; i <= minuti * 3; i++) {
      Azione a = r.passo(1000 + i * 20000L, GIORNO + i * 20000L, f.apply(i / 3), ponte, rete);
      if (a != Azione.NIENTE) m.put(i / 3, a);
    }
    return m;
  }

  @Test public void sanoNonSiTocca() { assertTrue(gira(new Sorveglia(MIN), 120, true, true, t -> sano()).isEmpty()); }

  @Test public void bloccato_5_10_20() {
    assertEquals("{5=RIAPRI, 10=CHIUDI_E_APRI, 20=RIAVVIA_TELEFONO, 35=CHIUDI_E_APRI, 50=CHIUDI_E_APRI}",
      gira(new Sorveglia(MIN), 60, true, true, t -> muto()).toString());
    assertEquals("{5=RIAPRI, 10=CHIUDI_E_APRI}", gira(new Sorveglia(MIN), 15, true, true, t -> pagina()).toString());
  }

  @Test public void senzaInternetNienteRiavvioTelefono() {
    assertTrue(!gira(new Sorveglia(MIN), 120, false, false, t -> muto()).containsValue(Azione.RIAVVIA_TELEFONO));
  }

  @Test public void telefonoAlMassimoOgni6Ore() {
    Map<Integer, Azione> m = gira(new Sorveglia(MIN), 24 * 60, true, true, t -> muto());
    int prima = -100000;
    for (Map.Entry<Integer, Azione> e : m.entrySet()) if (e.getValue() == Azione.RIAVVIA_TELEFONO) {
      assertTrue(e.getKey() - prima >= 360);
      prima = e.getKey();
    }
    assertTrue(prima > 0);
    Sorveglia r = new Sorveglia(MIN);
    r.riavvioTelefono = GIORNO - 60 * MIN;   // appena riavviato, dopo il riavvio e ancora fermo
    assertTrue(!gira(r, 120, true, true, t -> muto()).containsValue(Azione.RIAVVIA_TELEFONO));
  }

  @Test public void chiusoDopoDueMinuti() {
    assertEquals("{2=APRI}", gira(new Sorveglia(MIN), 30, true, true, t -> t < 3 ? chiuso() : sano()).toString());
  }

  @Test public void fermatoDaDanielNonSiTocca() {
    Segni s = sano(); s.condividi = false; s.etaPonte = 600 * MIN;
    assertTrue(gira(new Sorveglia(MIN), 120, true, true, t -> s).isEmpty());
  }

  @Test public void ponteFermoPerTuttiNonSiTocca() {
    Segni s = sano(); s.etaPonte = 60 * MIN;
    assertTrue(gira(new Sorveglia(MIN), 120, false, true, t -> s).isEmpty());
    assertEquals(Azione.RIAPRI, gira(new Sorveglia(MIN), 6, true, true, t -> s).get(5));
  }

  @Test public void mentreLavoraOAggiornaNo() {
    Segni l = sano(); l.lavora = true; l.etaPonte = 8 * MIN;
    assertTrue(gira(new Sorveglia(MIN), 60, true, true, t -> l).isEmpty());
    Segni a = chiuso(); a.aggiorna = true;
    assertTrue(gira(new Sorveglia(MIN), 60, true, true, t -> a).isEmpty());
    Segni n = chiuso(); n.robot = false;
    assertTrue(gira(new Sorveglia(MIN), 60, true, true, t -> n).isEmpty());
  }

  @Test public void siRibloccaSubitoAllora_sale() {   // riparte 1 minuto e si riblocca: non ricomincia da capo
    Map<Integer, Azione> m = gira(new Sorveglia(MIN), 12, true, true, t -> t == 5 || t == 6 ? sano() : pagina());
    assertEquals(Azione.CHIUDI_E_APRI, m.get(10));
  }
}
