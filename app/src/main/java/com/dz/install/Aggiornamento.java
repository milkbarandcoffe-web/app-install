// ROBOT B: aggiornamento dell'APK da solo (17/12/2026, richiesta utente: "anche il robot B deve aggiornarsi da solo, nel telefono
// del robot non devo piu andarci"). Prima l'APK si aggiornava solo a mano (APPINSTALL-X > ⚙ > Aggiorna l'app > conferma di Android).
// Ogni 3 ore (o col comando aggiorna_app dalla pagina ROBOT) legge la release su GitHub (stesso link di MainActivity); se c'e una
// versione piu nuova e il browser del robot e libero la installa:
//   - Android 12+: chiede di installare SENZA conferma (setRequireUserAction): vale quando l'app si aggiorna da sola ed e lei
//     ad averla installata l'ultima volta; la prima volta Android puo chiedere lo stesso la conferma;
//   - se Android chiede la conferma, la finestra si apre e il robot B (Guardiano) preme "Aggiorna/Installa" da solo.
// Dopo l'installazione Android riapre il browser (AvvioRobot, MY_PACKAGE_REPLACED) e riaccende il robot B.
package com.dz.install;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Aggiornamento extends BroadcastReceiver {
  static final String ESITO = "com.dz.install.ROBOTB_ESITO";
  static final long OGNI_MS = 3 * 60 * 60 * 1000L;
  static volatile String stato = "";
  static volatile boolean lavora = false;
  static volatile long ultimoControllo = 0, iniziato = 0;

  static boolean inCorso() { return lavora || (iniziato > 0 && SystemClock.elapsedRealtime() - iniziato < 5 * 60 * 1000L); }

  // Dal giro del robot B: al massimo ogni 3 ore, solo se il ponte lo permette (IMPOSTAZIONI APK_AUTO, di base si).
  static void forseControlla(Context g, boolean permesso) {
    if (!permesso) return;
    long ora = SystemClock.elapsedRealtime();
    if (ultimoControllo != 0 && ora - ultimoControllo < OGNI_MS) return;
    controlla(g, false);
  }

  static void controlla(Context g, boolean subito) {
    if (lavora) return;
    lavora = true;
    ultimoControllo = SystemClock.elapsedRealtime();
    new Thread(() -> {
      try {
        String[] r = release(BuildConfig.APP_ID);
        String mia = Guardiano.versione(g);
        if (r == null) { stato = "versione online non letta"; return; }
        if (!MainActivity.piuNuova(r[0], mia)) { stato = "aggiornato (" + mia + ")"; if (!controllore(g, false) && !webcam(g, false)) serverStampa(g); return; }
        // Il browser sta facendo un lavoro (ordine, remind): si aspetta. Al massimo 10 minuti, poi si riprova al giro dopo.
        for (int i = 0; i < 60; i++) {
          BrowserActivity b = BrowserActivity.attiva;
          if (b == null || !b.eseguo) break;
          stato = "versione " + r[0] + " trovata: aspetto che il robot finisca il lavoro";
          Thread.sleep(10000);
        }
        BrowserActivity b = BrowserActivity.attiva;
        if (b != null && b.eseguo) { ultimoControllo = SystemClock.elapsedRealtime() - OGNI_MS + 15 * 60 * 1000L; return; }
        stato = "scarico la versione " + r[0];
        iniziato = SystemClock.elapsedRealtime();
        installa(g, r[1], g.getPackageName());
        stato = "installo la versione " + r[0];
      } catch (Exception e) {
        stato = "aggiornamento non riuscito: " + e.getMessage();
      } finally {
        lavora = false;
      }
    }).start();
  }

  // {versione, link dell'APK} dalla release GitHub (tag = APP_ID), come MainActivity.releaseOnline.
  static String[] release(String tag) {
    try {
      HttpURLConnection c = (HttpURLConnection) new URL(MainActivity.URL_REL + Uri.encode(tag)).openConnection();
      c.setConnectTimeout(15000);
      c.setReadTimeout(15000);
      c.setRequestProperty("Accept", "application/vnd.github+json");
      c.setRequestProperty("User-Agent", "DZApp-robotB");
      if (c.getResponseCode() != 200) return null;
      ByteArrayOutputStream b = new ByteArrayOutputStream();
      try (InputStream in = c.getInputStream()) {
        byte[] x = new byte[8192];
        int n;
        while ((n = in.read(x)) > 0) b.write(x, 0, n);
      }
      JSONObject j = new JSONObject(b.toString("UTF-8"));
      Matcher m = Pattern.compile("versione (\\d+(?:\\.\\d+)+)").matcher(j.optString("body", ""));
      String apk = "";
      JSONArray a = j.optJSONArray("assets");
      for (int i = 0; a != null && i < a.length(); i++) {
        JSONObject o = a.optJSONObject(i);
        if (o != null && o.optString("name", "").toLowerCase().endsWith(".apk")) { apk = o.optString("browser_download_url", ""); break; }
      }
      if (!m.find() || !apk.startsWith("https://")) return null;
      return new String[] {m.group(1), apk};
    } catch (Exception e) { return null; }
  }

  // 22/12/2026 (Daniel: "uno installa l'altro"): il robot browser scarica e installa il ROBOT CONTROLLORE (release robot-b dello stesso
  // repo). Comando VG installa_controllore. La conferma di Android la preme il guardiano, come per gli aggiornamenti.
  // Dopo la prima volta lo tiene aggiornato qui, ogni 3 ore insieme al resto: il controllore non ha bisogno di permessi in piu.
  static void installaControllore(Context c) { chiesto("controllore", () -> controllore(c, true)); }
  // 22/12/2026 (Daniel: webcam per la lievitazione): stessa strada per ROBOT WEBCAM (webcam/, release robot-webcam). Comando VG installa_webcam.
  static void installaWebcam(Context c) { chiesto("webcam", () -> webcam(c, true)); }
  static void chiesto(String nome, Runnable r) {
    if (inCorso()) { stato = nome + ": aspetto la fine di un altro aggiornamento, riprova"; return; }
    lavora = true;
    new Thread(() -> { try { r.run(); } finally { lavora = false; } }).start();
  }
  static boolean controllore(Context c, boolean obbligo) { return compagno(c, "controllore", Guardiano.CONTROLLORE, "robot-b", obbligo); }
  static boolean webcam(Context c, boolean obbligo) { return compagno(c, "webcam", "com.dz.webcam", "robot-webcam", obbligo); }
  // 23/12/2026 (Daniel: "un altro APK che pensa solo ed esclusivamente alla stampa"): SERVER-STAMPA (stampa/, release server-stampa). Sul telefono
  // robot lo installa da solo una volta; se poi qualcuno lo toglie non lo rimette. Dopo lo tiene aggiornato come gli altri.
  static boolean serverStampa(Context c) {
    android.content.SharedPreferences p = c.getSharedPreferences("abx", Context.MODE_PRIVATE);
    boolean ce = true;
    try { c.getPackageManager().getPackageInfo("com.dz.stampa", 0); } catch (Exception e) { ce = false; }
    if (ce && !p.getBoolean("serverStampa", false)) p.edit().putBoolean("serverStampa", true).apply();
    return compagno(c, "server di stampa", "com.dz.stampa", "server-stampa", !ce && p.getBoolean("robot", false) && !p.getBoolean("serverStampa", false));
  }
  // obbligo = anche se non c'e ancora o e gia aggiornato. true = installazione partita.
  static boolean compagno(Context c, String nome, String pacchetto, String tag, boolean obbligo) {
    String mio = "";
    try { mio = c.getPackageManager().getPackageInfo(pacchetto, 0).versionName; } catch (Exception e) { if (!obbligo) return false; }
    try {
      String[] r = release(tag);
      if (r == null) { if (obbligo) stato = nome + ": versione online non letta"; return false; }
      if (!obbligo && !MainActivity.piuNuova(r[0], mio)) return false;
      stato = nome + ": scarico la versione " + r[0];
      installa(c, r[1], pacchetto);
      stato = nome + ": installo la versione " + r[0];
      return true;
    } catch (Exception e) { stato = nome + " non installato: " + e.getMessage(); return false; }
  }

  static volatile long confermaFino = 0; // fino a quando (elapsedRealtime) si puo premere Aggiorna/Installa: lo legge il controllore

  static void installa(Context ctx, String url, String pacchetto) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setInstanceFollowRedirects(true);
    c.setConnectTimeout(15000);
    c.setReadTimeout(60000);
    c.setRequestProperty("User-Agent", "DZApp-robotB");
    int code = c.getResponseCode();
    if (code != 200) throw new Exception("download HTTP " + code);
    long tot = c.getContentLengthLong();
    PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
    PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
    sp.setAppPackageName(pacchetto);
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
      Intent i = new Intent(ctx, Aggiornamento.class).setAction(ESITO).setPackage(ctx.getPackageName());
      int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
      s.commit(PendingIntent.getBroadcast(ctx, id, i, fl).getIntentSender());
    } catch (Exception e) {
      s.abandon();
      throw e;
    } finally {
      s.close();
    }
  }

  // Esito dell'installazione. Conferma chiesta da Android: si apre la finestra e il robot B la preme (Guardiano.onAccessibilityEvent).
  @Override
  @SuppressWarnings("deprecation")
  public void onReceive(Context ctx, Intent it) {
    if (it == null || !ESITO.equals(it.getAction())) return;
    int st = it.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
    if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
      Intent conferma = Build.VERSION.SDK_INT >= 33 ? it.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class) : (Intent) it.getParcelableExtra(Intent.EXTRA_INTENT);
      if (conferma == null) { stato = "Android chiede la conferma ma non la apre"; return; }
      Guardiano g = Guardiano.attivo;
      if (g != null) g.aspettaInstalla();
      confermaFino = SystemClock.elapsedRealtime() + 2 * 60 * 1000L;
      stato = "Android chiede la conferma: la preme il robot B";
      try { ctx.startActivity(conferma.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
      catch (Exception e) { stato = "finestra di conferma non aperta: " + e.getMessage(); }
    } else if (st == PackageInstaller.STATUS_SUCCESS) {
      stato = "installata";
    } else {
      String m = it.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
      stato = "installazione non riuscita" + (m != null ? ": " + m : "") + " (" + st + ")";
      iniziato = 0;
    }
  }
}
