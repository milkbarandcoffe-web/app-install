// Regole del ROBOT CONTROLLORE: quando il robot browser e fermo e cosa fare. Niente Android qui dentro: si prova da solo (SorvegliaTest).
// Minuti approvati da Daniel il 22/12/2026: browser fermo 5 = riapri, 10 = chiudi a forza e riapri, 20 = riavvia il telefono.
// Browser CHIUSO (non bloccato): riaperto dopo 2 minuti, come faceva gia il guardiano vecchio.
// 5 e non 3: dopo 3 minuti il browser prova gia a sbloccarsi da solo (BrowserActivity.passo). L'avviso a 30 minuti lo manda Claude-X
// (robotGuardia, IMPOSTAZIONI AVVISO_MUTO_MIN = 30).
package com.dz.robotb;

final class Sorveglia {
  enum Azione {
    NIENTE(""), APRI("browser riaperto"), RIAPRI("browser bloccato: chiuso e riaperto"),
    CHIUDI_E_APRI("browser bloccato: chiuso a forza e riaperto"), RIAVVIA_TELEFONO("telefono riavviato");
    final String testo;
    Azione(String t) { testo = t; }
  }

  // Ultima risposta del robot browser. eta... = ms dall'ultimo segno di vita di quella parte.
  static final class Segni {
    boolean risponde, robot, aperto, condividi, lavora, aggiorna;
    long etaGiro, etaPagina, etaPonte;
  }

  static final long RIAVVIO_OGNI_MS = 6 * 60 * 60 * 1000L;   // al massimo un riavvio del telefono ogni 6 ore (ore vere)
  final long min;
  long riavvioTelefono = 0;                                   // ora vera (currentTimeMillis) dell'ultimo riavvio
  private long guastoDa = -1, sanoDa = -1, chiusoDa = -1, ultimaAzione = -1;
  private int livello = 0;                                    // 1 = riaperto, 2 = chiuso a forza, 3 = telefono

  Sorveglia(long minutoMs) { min = minutoMs; }

  synchronized long guastoDaMs(long ora) { return guastoDa < 0 ? 0 : Math.max(0, ora - guastoDa); }

  // Il ponte conta solo se il controllore ci parla e il browser no: se non risponde a nessuno dei due, riaprire non serve.
  // CONDIVIDI spento = Daniel ha fermato il robot col tasto verde: non e un guasto.
  boolean sano(Segni s, boolean ponteMioOk) {
    if (!s.risponde || !s.aperto) return false;
    if (s.etaGiro > min || s.etaPagina > min * 3 / 2) return false;
    return !(s.condividi && !s.lavora && ponteMioOk && s.etaPonte > 2 * min);
  }

  synchronized Azione passo(long ora, long oraVera, Segni s, boolean ponteMioOk, boolean rete) {
    if (!s.robot || s.aggiorna) { azzera(); return Azione.NIENTE; }
    if (sano(s, ponteMioOk)) {
      chiusoDa = -1;
      if (guastoDa < 0) return Azione.NIENTE;
      if (sanoDa < 0) sanoDa = ora;
      if (ora - sanoDa >= 3 * min) azzera();                  // solo dopo 3 minuti buoni si ricomincia da capo
      return Azione.NIENTE;
    }
    sanoDa = -1;
    if (guastoDa < 0) guastoDa = ora;
    boolean chiuso = s.risponde && !s.aperto;
    if (!chiuso) chiusoDa = -1; else if (chiusoDa < 0) chiusoDa = ora;
    long t = ora - guastoDa;
    if (livello >= 1 && ultimaAzione >= 0 && ora - ultimaAzione < 2 * min) return Azione.NIENTE;   // tempo per ripartire

    if (livello < 3 && t >= 20 * min) {
      livello = 3;
      ultimaAzione = ora;
      if (rete && puoRiavviare(oraVera)) { riavvioTelefono = oraVera; return Azione.RIAVVIA_TELEFONO; }
      return Azione.CHIUDI_E_APRI;
    }
    if (livello < 2 && t >= 10 * min) { livello = 2; ultimaAzione = ora; return Azione.CHIUDI_E_APRI; }
    if (livello < 1 && t >= 5 * min) { livello = 1; ultimaAzione = ora; return chiuso ? Azione.APRI : Azione.RIAPRI; }
    if (chiuso && ora - chiusoDa >= 2 * min) { chiusoDa = ora; return Azione.APRI; }
    if (livello == 3 && ora - ultimaAzione >= 15 * min) {      // ancora fermo: si riprova ogni 15 minuti
      ultimaAzione = ora;
      if (rete && puoRiavviare(oraVera)) { riavvioTelefono = oraVera; return Azione.RIAVVIA_TELEFONO; }
      return Azione.CHIUDI_E_APRI;
    }
    return Azione.NIENTE;
  }

  // Orologio del telefono spostato indietro: l'ultimo riavvio sembra nel futuro, si riparte da adesso.
  private boolean puoRiavviare(long oraVera) {
    if (riavvioTelefono > oraVera) riavvioTelefono = oraVera;
    return riavvioTelefono == 0 || oraVera - riavvioTelefono >= RIAVVIO_OGNI_MS;
  }

  private void azzera() { guastoDa = sanoDa = chiusoDa = ultimaAzione = -1; livello = 0; }
}
