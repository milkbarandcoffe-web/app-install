// Lampi a schermo spento (23/12/2026, Daniel): verde ogni minuto = tutto bene; arancione ogni 20 s = manca la foto di una torta da ritirare
// presto; rosso ogni 20 s = problema grosso. Vince il piu grave. Un verde falso e peggio di nessun verde: nel dubbio niente lampo.
// Niente Android qui dentro: si prova da solo (SpieTest).
package com.dz.robotb;

final class Spie {
  enum Colore {
    NIENTE(0, 0), VERDE(60000, 0xFF00C853), ARANCIO(20000, 0xFFFF8F00), ROSSO(20000, 0xFFD50000),
    BIANCO(0, 0xFFFFFFFF);   // non e un lampo: avviso fisso con beep (Guardiano.giroBianco)
    final long ogni; final int tinta;
    Colore(long o, int t) { ogni = o; tinta = t; }
  }

  static final float LUCE = 0.05f;              // quasi al minimo, uguale per lampi e avvisi (Daniel 25/12)
  static final int LAMPO_MS = 300;              // un flash (Daniel 25/12); si cambia a distanza col comando "lampo"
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

  private Spie() { }
}
