package com.dz.visual;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;

// Aggiornamento da solo (Daniel 13/12: "si installino in automatico gli aggiornamenti").
// Legge la release "visual-robot" del repo app-install (note: "versione 1.N"); se N e piu nuovo scarica l'APK e lo installa
// con PackageInstaller. Da Android 12 chiede di NON volere il tocco (USER_ACTION_NOT_REQUIRED): Android lo concede solo se
// l'installazione precedente l'ha fatta questa stessa app, quindi il primo aggiornamento puo chiedere "Installa", i successivi no
// (da verificare sui telefoni). Senza permesso "installa app sconosciute" Android chiede anche quello, una volta.
final class Aggiorna {
  private Aggiorna() { }

  static final String URL_REL = "https://api.github.com/repos/milkbarandcoffe-web/app-install/releases/tags/visual-robot";
  static volatile String stato = "";
  static volatile long ultimo = 0;

  // Da chiamare in un thread di rete. Ritorna un testo per la riga di stato.
  static String controlla(Context ctx, boolean forza) {
    long ora = System.currentTimeMillis();
    if (!forza && ora - ultimo < 60 * 60 * 1000L) return stato;
    ultimo = ora;
    try {
      HttpURLConnection c = (HttpURLConnection) new URL(URL_REL).openConnection();
      c.setConnectTimeout(15000);
      c.setReadTimeout(15000);
      c.setRequestProperty("Accept", "application/vnd.github+json");
      c.setRequestProperty("User-Agent", "VisualRobot/" + BuildConfig.VERSION_NAME);
      if (c.getResponseCode() != 200) return stato = "controllo aggiornamenti: HTTP " + c.getResponseCode();
      JSONObject j = new JSONObject(Rete.leggi(c.getInputStream()));
      Matcher m = Pattern.compile("versione 1\\.(\\d+)").matcher(j.optString("body", ""));
      if (!m.find()) return stato = "controllo aggiornamenti: versione non letta";
      int online = Integer.parseInt(m.group(1));
      if (online <= BuildConfig.VERSION_CODE) return stato = "";
      String apk = "";
      JSONArray a = j.optJSONArray("assets");
      for (int i = 0; a != null && i < a.length(); i++) {
        JSONObject o = a.optJSONObject(i);
        if (o != null && o.optString("name", "").toLowerCase().endsWith(".apk")) { apk = o.optString("browser_download_url", ""); break; }
      }
      if (!apk.startsWith("https://")) return stato = "controllo aggiornamenti: APK non trovato";
      stato = "scarico la versione 1." + online + "...";
      installa(ctx, apk);
      return stato = "installo la versione 1." + online + "...";
    } catch (Exception e) {
      return stato = "aggiornamento: " + e.getMessage();
    }
  }

  static void installa(Context ctx, String url) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setInstanceFollowRedirects(true);
    c.setConnectTimeout(15000);
    c.setReadTimeout(60000);
    c.setRequestProperty("User-Agent", "VisualRobot/" + BuildConfig.VERSION_NAME);
    if (c.getResponseCode() != 200) throw new Exception("download HTTP " + c.getResponseCode());
    long tot = c.getContentLengthLong();
    PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
    PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
    sp.setAppPackageName(ctx.getPackageName());
    if (Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
    int id = pi.createSession(sp);
    PackageInstaller.Session s = pi.openSession(id);
    try {
      try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("app.apk", 0, tot > 0 ? tot : -1)) {
        byte[] x = new byte[65536];
        int n;
        while ((n = in.read(x)) > 0) out.write(x, 0, n);
        s.fsync(out);
      }
      Intent i = new Intent(ctx, EsitoAggiornamento.class);
      int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
      s.commit(PendingIntent.getBroadcast(ctx, id, i, fl).getIntentSender());
    } catch (Exception e) {
      s.abandon();
      throw e;
    } finally {
      s.close();
    }
  }
}
