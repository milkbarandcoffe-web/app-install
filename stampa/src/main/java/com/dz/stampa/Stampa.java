// SERVER-STAMPA - idea e sviluppo by Daniel Zavan
// Copia di app/.../Stampa.java (robot browser): stessi byte sulla carta. Se si cambia una, cambiare anche l'altra.
// 14/12/2026 (richiesta utente: "il robot deve fare da server di stampa al posto del PC"): comande ESC/POS sulla Preconti Bar
// (stampante termica di iPratico, 48 caratteri per riga) mandate in rete dal telefono robot. Stessi byte dell'agente PRINT-X del PC
// (AgentPy: comanda_bytes, raster_bytes, invia_rete). Il robot deve stare sulla Wi-Fi della stampante (ZAVAN-iPratico_2000).
package com.dz.stampa;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

final class Stampa {
  static final int COLONNE = 48;
  static final byte[] ESC_INIT = {0x1b, '@'}, ESC_BOLD1 = {0x1b, 'E', 1}, ESC_BOLD0 = {0x1b, 'E', 0};
  static final byte[] ESC_CENTRO = {0x1b, 'a', 1}, ESC_SINISTRA = {0x1b, 'a', 0};
  static final byte[] GS_GRANDE = {0x1d, '!', 0x11}, GS_NORMALE = {0x1d, '!', 0}, GS_TAGLIO = {0x1d, 'V', 0x42, 0};

  private Stampa() { }

  // Un lavoro "comanda" di PRINT-X: manda i byte (copie 1-5) a ip:porta. Errore = eccezione col motivo.
  static void comanda(JSONObject j) throws Exception {
    if (j.has("errore")) throw new Exception(j.optString("errore"));
    JSONObject d = j.optJSONObject("dati");
    if (d == null) d = new JSONObject();
    String ip = d.optString("ip", "").trim();
    int porta = d.optInt("porta", 9100);
    if (!ip.matches("^\\d{1,3}(\\.\\d{1,3}){3}$")) throw new Exception("IP della Preconti Bar non valido: " + ip);
    byte[] dati = bytes(d);
    int copie = Math.max(1, Math.min(5, j.optInt("copie", 1)));
    for (int i = 0; i < copie; i++) invia(ip, porta, dati, d.optString("wifi", ""));
  }

  static byte[] bytes(JSONObject d) throws Exception {
    JSONObject r = d.optJSONObject("raster");
    return r != null ? raster(r) : testo(d);
  }

  // Foglietto come immagine (bit per riga, 1 = nero): GS v 0 a strisce di 128 righe, poi taglio.
  static byte[] raster(JSONObject r) throws Exception {
    int w = r.optInt("w"), h = r.optInt("h");
    String b64 = r.optString("b64", "");
    if (b64.isEmpty()) throw new Exception("immagine della comanda non arrivata dal ponte");
    byte[] px = Base64.decode(b64, Base64.DEFAULT);
    int wb = w / 8;
    if (w <= 0 || w % 8 != 0 || px.length != wb * h) throw new Exception("immagine della comanda non valida");
    ByteArrayOutputStream b = new ByteArrayOutputStream();
    b.write(ESC_INIT); b.write(ESC_CENTRO);
    for (int y = 0; y < h; y += 128) {
      int n = Math.min(128, h - y);
      b.write(new byte[]{0x1d, 'v', '0', 0, (byte) (wb % 256), (byte) (wb / 256), (byte) (n % 256), (byte) (n / 256)});
      b.write(px, y * wb, n * wb);
    }
    b.write(ESC_SINISTRA); b.write(GS_TAGLIO);
    return b.toByteArray();
  }

  // Comanda a righe: "# " grande centrato, "* " grassetto, "-" riga di separazione.
  static byte[] testo(JSONObject d) throws Exception {
    ByteArrayOutputStream b = new ByteArrayOutputStream();
    b.write(ESC_INIT);
    List<String> righe = new ArrayList<>();
    JSONArray a = d.optJSONArray("righe");
    if (a != null) for (int i = 0; i < a.length(); i++) righe.add(a.optString(i));
    else for (String x : d.optString("righe", "").split("\n")) righe.add(x);
    for (String r0 : righe) {
      String r = r0.replaceAll("\\s+$", "");
      if (r.trim().equals("-")) { b.write(ESC_SINISTRA); for (int i = 0; i < COLONNE; i++) b.write('-'); b.write('\n'); }
      else if (r.startsWith("# ")) {
        b.write(ESC_CENTRO); b.write(ESC_BOLD1); b.write(GS_GRANDE);
        for (String x : aCapo(r.substring(2).trim(), COLONNE / 2)) { b.write(codifica(x)); b.write('\n'); }
        b.write(GS_NORMALE); b.write(ESC_BOLD0); b.write(ESC_SINISTRA);
      } else if (r.startsWith("* ")) {
        b.write(ESC_BOLD1);
        for (String x : aCapo(r.substring(2).trim(), COLONNE)) { b.write(codifica(x)); b.write('\n'); }
        b.write(ESC_BOLD0);
      } else for (String x : aCapo(r, COLONNE)) { b.write(codifica(x)); b.write('\n'); }
    }
    b.write(new byte[]{'\n', '\n', '\n', '\n'});
    b.write(GS_TAGLIO);
    return b.toByteArray();
  }

  static List<String> aCapo(String testo, int larg) {
    List<String> out = new ArrayList<>();
    String riga = "";
    for (String parola : testo.split(" ", -1)) {
      while (parola.length() > larg) {
        if (!riga.isEmpty()) { out.add(riga); riga = ""; }
        out.add(parola.substring(0, larg));
        parola = parola.substring(larg);
      }
      if (riga.isEmpty()) riga = parola;
      else if (riga.length() + 1 + parola.length() <= larg) riga += " " + parola;
      else { out.add(riga); riga = parola; }
    }
    out.add(riga);
    return out;
  }

  static final String[][] SOST = {{"€", "EUR"}, {"’", "'"}, {"‘", "'"}, {"“", "\""}, {"”", "\""}, {"–", "-"}, {"—", "-"}, {"…", "..."},
    {"È", "E'"}, {"À", "A'"}, {"Ì", "I'"}, {"Ò", "O'"}, {"Ù", "U'"}};

  // Codifica cp437 come il PC (à è é ì ò ù); se il telefono non la conosce, ISO-8859-1.
  static byte[] codifica(String t) {
    for (String[] s : SOST) t = t.replace(s[0], s[1]);
    StringBuilder sb = new StringBuilder();
    for (char c : t.toCharArray()) if (c >= ' ') sb.append(c);
    Charset cs;
    try { cs = Charset.forName("IBM437"); } catch (Exception e) { cs = Charset.forName("ISO-8859-1"); }
    return sb.toString().getBytes(cs);
  }

  // Manda i byte; stampante occupata (es. iPratico) = riprova 5 volte ogni 3 s.
  // Nessuna risposta (rete sbagliata o stampante spenta): bastano 2 prove, la comanda resta in attesa in PRINT-X.
  static void invia(String ip, int porta, byte[] dati, String wifi) throws Exception {
    Exception ultimo = null;
    for (int i = 0; i < 5; i++) {
      try (Socket s = new Socket()) {
        s.connect(new InetSocketAddress(ip, porta), 8000);
        OutputStream o = s.getOutputStream();
        o.write(dati);
        o.flush();
        Thread.sleep(500);
        return;
      } catch (java.net.SocketTimeoutException e) { ultimo = e; if (i >= 1) break; Thread.sleep(3000);
      } catch (Exception e) { ultimo = e; Thread.sleep(3000); }
    }
    throw new Exception("Preconti Bar " + ip + ":" + porta + " non raggiungibile (il telefono e sulla Wi-Fi " + (wifi.isEmpty() ? "della stampante" : wifi) + "?): " + (ultimo == null ? "" : ultimo.getMessage()));
  }
}
