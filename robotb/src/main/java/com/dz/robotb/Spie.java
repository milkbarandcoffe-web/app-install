// Lampi a schermo spento (23/12/2026, Daniel): verde ogni minuto = tutto bene; arancione ogni 20 s = manca la foto di una torta da ritirare
// presto; rosso ogni 20 s = problema grosso. Vince il piu grave. Un verde falso e peggio di nessun verde: nel dubbio niente lampo.
// Niente Android qui dentro: si prova da solo (SpieTest).
package com.dz.robotb;

final class Spie {
  enum Colore {
    NIENTE(0, 0, 0f), VERDE(60000, 0xFF00C853, 0.3f), ARANCIO(20000, 0xFFFF8F00, 1f), ROSSO(20000, 0xFFD50000, 1f),
    BIANCO(0, 0xFFFFFFFF, 1f),   // non e un lampo: avviso fisso con beep (Guardiano.giroBianco)
    MANINA(0, 0xFFFFC1DC, 0.6f); // rosa, per non confonderla con lampi e avvisi: la manina che saluta (Guardiano.saluta)
    final long ogni; final int tinta; final float luce;
    Colore(long o, int t, float l) { ogni = o; tinta = t; luce = l; }
  }

  static final long VECCHIA_MS = 15 * 60000L;   // ORDINI-X guarda gli ordini ogni 5 minuti: oltre 15 non si sa piu niente

  // guasto = da quanto il browser e fermo; etaPonte = da quanto il controllore non riceve risposta; etaOrdini = eta del controllo degli
  // ordini (-1 = mai arrivato); rosso e arancio = testi arrivati dal ponte ("" = niente).
  static Colore scegli(boolean robot, Sorveglia.Segni s, boolean sano, long guasto, long etaPonte, long min, long etaOrdini, String rosso, String arancio, boolean carica) {
    if (!robot || s.aggiorna) return Colore.NIENTE;
    if (guasto >= 10 * min || etaPonte >= 10 * min) return Colore.ROSSO;
    boolean fresco = etaOrdini >= 0 && etaOrdini < VECCHIA_MS;
    if (fresco && !rosso.isEmpty()) return Colore.ROSSO;
    if (fresco && !arancio.isEmpty()) return Colore.ARANCIO;
    return fresco && sano && s.condividi && guasto == 0 && etaPonte < 90000 && carica ? Colore.VERDE : Colore.NIENTE;
  }

  // Avvisi bianchi a rotazione: tre toni, scritta nera leggibile su tutti. Lo stesso nome tiene il suo tono e due vicini non sono mai uguali.
  static final int[] GRIGI = { 0xFFFFFFFF, 0xFFD2D2D2, 0xFFA6A6A6 };
  static int grigio(int posto, int quanti) { return GRIGI[posto > 0 && posto == quanti - 1 && posto % 3 == 0 ? 1 : posto % 3]; }

  // La manina che saluta (23/12/2026, Daniel "ogni tanto una manina che saluta"): una volta per fascia, a un minuto diverso ogni giorno.
  // Se in quei 25 minuti il robot non e libero, il saluto si salta. minuto = minuti dalla mezzanotte; -1 = adesso niente.
  static final int[] FASCE = { 9, 11, 14, 16 };
  static int inizio(long giorno, int i) { return FASCE[i] * 60 + (int) Math.floorMod((giorno * 7 + i) * 7919L, 90L); }
  static int fascia(long giorno, int minuto) {
    for (int i = 0; i < FASCE.length; i++) { int da = inizio(giorno, i); if (minuto >= da && minuto < da + 25) return i; }
    return -1;
  }

  private Spie() { }
}
