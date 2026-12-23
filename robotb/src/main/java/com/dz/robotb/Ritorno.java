// Quando riportare il telefono sulla Wi-Fi della stampante (23/12/2026, Daniel). Android passa da solo a un'altra Wi-Fi salvata se la prima
// sparisce, ma poi ci resta: i biglietti non uscirebbero. Un'app non puo piu cambiare Wi-Fi (Android 10+), quindi il controllore apre le
// impostazioni e tocca il nome della rete. Prima prova dopo 3 minuti, poi sempre piu di rado: se la rete non c'e il robot non perde tempo.
package com.dz.robotb;

final class Ritorno {
  static final int[] MINUTI = {3, 5, 10, 20, 30};
  final long min;
  private long da = -1;
  private int prove = 0;

  Ritorno(long minutoMs) { min = minutoMs; }

  // altra = il telefono sta su una Wi-Fi che non e quella della stampante; libero = robot acceso, browser fermo, nessuno sta usando lo schermo.
  synchronized boolean tocca(long ora, boolean altra, boolean libero) {
    if (!altra) { da = -1; prove = 0; return false; }
    if (da < 0) da = ora;
    if (!libero || ora - da < MINUTI[Math.min(prove, MINUTI.length - 1)] * min) return false;
    da = ora; prove++;
    return true;
  }

  // Stessa rete = stessi primi tre numeri dell'indirizzo (10.0.50.x).
  static char stato(String mio, String stampante) {
    if (mio == null || mio.isEmpty()) return 'N';
    if (stampante == null || !stampante.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return '?';
    return mio.startsWith(stampante.substring(0, stampante.lastIndexOf('.') + 1)) ? 'S' : 'A';
  }
}
