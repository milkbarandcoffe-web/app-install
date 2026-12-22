// Manda foto e audio a ORDINI-X (Webcam.gs): strada a parte, non tocca il ponte, il foglio COMANDI e i lucchetti dei robot degli ordini.
// Ogni chiamata porta il gettone della visione in corso (vale pochi minuti, niente PIN sul telefono) e torna che cosa vuole la pagina.
package com.dz.webcam;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class Posta {
  final String url, gettone;
  Posta(String url, String gettone) { this.url = url; this.gettone = gettone; }

  void errore(String e) {
    try { manda(new JSONObject().put("err", e)); } catch (Exception x) { }
  }

  // null = non arrivato.
  JSONObject manda(JSONObject corpo) {
    HttpURLConnection c = null;
    try {
      byte[] dati = corpo.put("cmd", "webcam").put("t", gettone).toString().getBytes(StandardCharsets.UTF_8);
      c = apri(url);
      c.setRequestMethod("POST");
      c.setDoOutput(true);
      c.setFixedLengthStreamingMode(dati.length);
      c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
      try (OutputStream o = c.getOutputStream()) { o.write(dati); }
      int code = c.getResponseCode();
      for (int i = 0; i < 5 && code >= 300 && code < 400; i++) {   // Google risponde con un 302 da seguire in GET
        String dove = c.getHeaderField("Location");
        c.disconnect();
        if (dove == null) return null;
        c = apri(dove);
        code = c.getResponseCode();
      }
      if (code != 200) return null;
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      try (InputStream in = c.getInputStream()) {
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
      }
      return new JSONObject(o.toString("UTF-8"));
    } catch (Exception e) { return null; }
    finally { if (c != null) c.disconnect(); }
  }

  static HttpURLConnection apri(String u) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
    c.setInstanceFollowRedirects(false);
    c.setConnectTimeout(10000);
    c.setReadTimeout(20000);
    return c;
  }
}
