// Richieste a PRINT-X (doGet: collega, srvpending, srvdone, srvgiro). Google risponde con un 302 da seguire.
package com.dz.stampa;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

final class Posta {
  private Posta() { }

  // coppie = nome, valore, nome, valore... Nessuna risposta valida = eccezione col motivo.
  static JSONObject chiedi(String... coppie) throws Exception {
    StringBuilder u = new StringBuilder(BuildConfig.SERVER);
    for (int i = 0; i < coppie.length; i += 2)
      u.append(i == 0 ? '?' : '&').append(coppie[i]).append('=').append(URLEncoder.encode(coppie[i + 1] == null ? "" : coppie[i + 1], "UTF-8"));
    HttpURLConnection c = apri(u.toString());
    try {
      int code = c.getResponseCode();
      for (int i = 0; i < 5 && code >= 300 && code < 400; i++) {
        String dove = c.getHeaderField("Location");
        c.disconnect();
        if (dove == null) throw new Exception("PRINT-X: risposta senza indirizzo");
        c = apri(dove);
        code = c.getResponseCode();
      }
      if (code != 200) throw new Exception("PRINT-X non risponde (HTTP " + code + ")");
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      try (InputStream in = c.getInputStream()) {
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
      }
      return leggi(o.toString("UTF-8"));
    } finally { c.disconnect(); }
  }

  // PRINT-X in errore risponde testo semplice "Errore: motivo"; Google una pagina HTML.
  static JSONObject leggi(String t) throws Exception {
    t = t.trim();
    if (t.startsWith("{")) return new JSONObject(t);
    throw new Exception(t.startsWith("<") ? "PRINT-X: pagina di errore di Google" : t.length() > 200 ? t.substring(0, 200) : t);
  }

  static HttpURLConnection apri(String u) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
    c.setInstanceFollowRedirects(false);
    c.setConnectTimeout(10000);
    c.setReadTimeout(45000);   // PRINT-X aspetta fino a 20 secondi il prossimo biglietto
    return c;
  }
}
