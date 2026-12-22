package com.dz.robotb;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;

// Aggiornamento da solo del ROBOT CONTROLLORE: release "robot-b" del repo app-install (note: "versione 1.N"), come VISUAL ROBOT.
// Ogni 3 ore, o col comando VG aggiorna_controllore. Se Android chiede la conferma la preme il controllore stesso (Guardiano).
final class Aggiorna {
  private Aggiorna() { }

  static final String URL_REL = "https://api.github.com/repos/milkbarandcoffe-web/app-install/releases/tags/robot-b";
  static volatile String stato = "";
  static volatile long ultimo = 0;
  static volatile boolean lavora = false;

  static void forseControlla(Guardiano g) {
    if (!g.apkAuto || (ultimo != 0 && SystemClock.elapsedRealtime() - ultimo < 3 * 60 * 60 * 1000L)) return;
    controlla(g);
  }
  static void controlla(Context ctx) {
    if (lavora) return;
    lavora = true;
    ultimo = SystemClock.elapsedRealtime();
    new Thread(() -> { try { prova(ctx); } finally { lavora = false; } }).start();
  }

  private static String prova(Context ctx) {
    try {
      HttpURLConnection c = (HttpURLConnection) new URL(URL_REL).openConnection();
      c.setConnectTimeout(15000);
      c.setReadTimeout(15000);
      c.setRequestProperty("Accept", "application/vnd.github+json");
      c.setRequestProperty("User-Agent", "RobotControllore/" + BuildConfig.VERSION_NAME);
      if (c.getResponseCode() != 200) return stato = "controllo aggiornamenti: HTTP " + c.getResponseCode();
      JSONObject j = new JSONObject(leggi(c.getInputStream()));
      Matcher m = Pattern.compile("versione 1\\.(\\d+)").matcher(j.optString("body", ""));
      if (!m.find()) return stato = "controllo aggiornamenti: versione non letta";
      int online = Integer.parseInt(m.group(1));
      if (online <= BuildConfig.VERSION_CODE) return stato = "aggiornato";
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
    c.setRequestProperty("User-Agent", "RobotControllore/" + BuildConfig.VERSION_NAME);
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

  static String leggi(InputStream in) throws Exception {
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    byte[] b = new byte[8192];
    int n;
    while ((n = in.read(b)) > 0) o.write(b, 0, n);
    return o.toString("UTF-8");
  }
}
