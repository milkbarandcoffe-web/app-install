package com.dz.visual;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import org.json.JSONObject;

// Chiamate al ponte ROBOT-X (doPost JSON). Google risponde al POST con un 302 verso googleusercontent: si segue a mano con GET.
final class Rete {
  private Rete() { }

  static JSONObject post(String url, JSONObject corpo, int timeoutMs) {
    try {
      byte[] dati = corpo.toString().getBytes(StandardCharsets.UTF_8);
      HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
      BrowserActivity.biscotti(c, url); // accesso Google fatto nel browser dell'app (Impostazioni > Accedi a Google)
      c.setInstanceFollowRedirects(false);
      c.setConnectTimeout(15000);
      c.setReadTimeout(timeoutMs);
      c.setRequestMethod("POST");
      c.setDoOutput(true);
      c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
      try (OutputStream o = c.getOutputStream()) { o.write(dati); }
      int code = c.getResponseCode();
      for (int i = 0; i < 5 && code >= 300 && code < 400; i++) {
        String dove = c.getHeaderField("Location");
        c.disconnect();
        if (dove == null) break;
        c = (HttpURLConnection) new URL(dove).openConnection();
        BrowserActivity.biscotti(c, dove);
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(15000);
        c.setReadTimeout(timeoutMs);
        code = c.getResponseCode();
      }
      String t = leggi(code < 400 ? c.getInputStream() : c.getErrorStream());
      c.disconnect();
      try { return new JSONObject(t); }
      catch (Exception e) {
        boolean html = t.contains("<html") || t.contains("<!DOCTYPE");
        return errore(html ? "il ponte chiede l'accesso Google (HTTP " + code + "): ⚙ > Accedi a Google" : "risposta non valida (HTTP " + code + ")");
      }
    } catch (Exception e) {
      return errore(e.getMessage() == null ? e.toString() : e.getMessage());
    }
  }

  static String leggi(InputStream in) throws Exception {
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    byte[] b = new byte[16384];
    int n;
    while (in != null && (n = in.read(b)) > 0) o.write(b, 0, n);
    if (in != null) in.close();
    return o.toString("UTF-8");
  }

  static JSONObject errore(String m) {
    try { return new JSONObject().put("ok", false).put("msg", m); } catch (Exception e) { return new JSONObject(); }
  }
}
