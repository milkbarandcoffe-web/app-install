// Diario del ROBOT CONTROLLORE: quando va via la corrente al cavo, quando cambia la Wi-Fi, quando manca internet. Niente Android qui dentro.
// 23/12/2026 (Daniel: "se manca la wifi di iPratico... vuol dire che manca corrente oppure che c'e un problema al wifi"): mentre il telefono
// non puo parlare si segna cosa succede; appena il ponte risponde lo manda e l'avviso dice la causa vera (Claude-X, robotGuardia).
// Voci "ms:codice" (ora vera): cavo- cavo+  rete:S (Wi-Fi della stampante) rete:A (un'altra) rete:N (nessuna)  net- net+  spento avvio
package com.dz.robotb;

import java.util.ArrayList;
import java.util.List;

final class Diario {
  static final int MAX = 60;
  final List<String> voci = new ArrayList<>();
  private String cavo = "", rete = "", net = "";            // ultimo valore segnato
  private String reteNuova = "", netNuova = "";             // visto una volta: si segna se al giro dopo e ancora cosi (i passaggi durano pochi secondi)
  private long reteDa = 0, netDa = 0;
  long daQuando = 0;                                        // da quando il telefono sta sulla rete segnata

  Diario(String salvato) {
    for (String v : (salvato == null ? "" : salvato).split(";")) if (v.matches("\\d{13}:[\\w:+-]{1,12}")) voci.add(v);
  }

  // Un giro. rete = S, A, N oppure ? (non si sa: non si segna). true = c'e qualcosa di nuovo da salvare.
  synchronized boolean passo(long ora, boolean carica, char r, boolean internet) {
    int prima = voci.size();
    String c = carica ? "cavo+" : "cavo-";
    if (!c.equals(cavo)) { if (!cavo.isEmpty()) segna(ora, c); cavo = c; }
    if (r != '?') {
      String x = "rete:" + r;
      if (x.equals(rete)) reteNuova = "";
      else if (rete.isEmpty()) { rete = x; daQuando = ora; }
      else if (x.equals(reteNuova)) { rete = x; daQuando = reteDa; reteNuova = ""; segna(reteDa, x); }
      else { reteNuova = x; reteDa = ora; }
    }
    String n = internet ? "net+" : "net-";
    if (n.equals(net)) netNuova = "";
    else if (net.isEmpty()) net = n;
    else if (n.equals(netNuova)) { net = n; netNuova = ""; segna(netDa, n); }
    else { netNuova = n; netDa = ora; }
    return voci.size() != prima;
  }

  // All'avvio del telefono: vivo = ultima ora in cui era acceso, acceso = quando e ripartito. Meno di 3 minuti = riavvio normale, non si segna.
  synchronized boolean avvio(long vivo, long acceso) {
    if (vivo <= 0 || acceso - vivo < 3 * 60000L) return false;
    segna(vivo, "spento"); segna(acceso, "avvio");
    return true;
  }

  private void segna(long t, String c) {
    voci.add(t + ":" + c);
    while (voci.size() > MAX) voci.remove(0);
  }

  synchronized String testo() { return String.join(";", voci); }
  // Arrivate al ponte: via, tranne quelle segnate nel frattempo.
  synchronized void mandate(String t) { for (String v : t.split(";")) voci.remove(v); }
}
