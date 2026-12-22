// ROBOT B (guardiano di ROBOT-X) dentro APPINSTALL-X - idea e sviluppo by Daniel Zavan
// 17/12/2026 (richiesta utente: "il visualizzatore deve essere una cosa non interna al robot, in modo che io col visualizzatore
// potrei sbloccare, premere qualcosa"; "anche il robot B deve aggiornarsi da solo, nel telefono del robot non devo piu andarci").
// Il 16/12 alle 23:21 il browser del robot si e appeso: non chiedeva piu comandi e il visualizzatore (che passa dai comandi del
// browser) non poteva fare niente. Il robot B e un servizio di accessibilita di Android: lo tiene in vita Android stesso (anche
// se il browser si blocca o l'app va in crash, Android lo riavvia), e ha la sua strada verso il ponte (cmd "guardia"):
//   - foto dello SCHERMO INTERO (takeScreenshot, Android 11+): nessuna finestra di consenso, al contrario di AnyDesk;
//   - tocchi / scorri / indietro / home / scrivi su qualsiasi app (dispatchGesture, azioni globali);
//   - RIAVVIA BROWSER (chiude e riapre il browser del robot), RIAVVIA APP (chiude tutto il processo: Android riaccende il
//     robot B e lui riapre il browser);
//   - browser del robot chiuso da piu di 2 minuti in modalita robot: lo riapre da solo;
//   - aggiornamento dell'APK da solo (Aggiornamento.java): controlla ogni 3 ore, installa quando il browser e libero; se
//     Android chiede la conferma, il robot B preme da solo "Aggiorna/Installa" nella finestra di installazione (solo in quei
//     2 minuti e solo nell'installatore di pacchetti).
// Ogni giro manda al ponte: vivo, versione APK, Android, accessibilita accesa. Se il ponte non ha notizie (accessibilita spenta
// da Samsung, telefono spento) lo dicono la pagina ROBOT di PIENISSIMO-X e il Telegram di Claude-X.
// Si accende UNA volta a mano: Impostazioni > Accessibilita > App installate > APPINSTALL-X ROBOT B > attiva
// (Android 13+: prima Info app > ⋮ > "Consenti impostazioni con restrizioni").
package com.dz.install;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
import android.app.ActivityManager;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.Handler;
import android.os.StatFs;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.webkit.CookieManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Guardiano extends AccessibilityService {
  static volatile Guardiano attivo;
  static final long LENTO_MS = 20000, VELOCE_MS = 2500, BROWSER_FUORI_MS = 2 * 60 * 1000L;
  final Handler h = new Handler(Looper.getMainLooper());
  final ExecutorService rete = Executors.newSingleThreadExecutor();
  SharedPreferences prefs;
  boolean inGiro = false, vuoleFoto = false, apkAuto = true;
  long browserVistoMorto = 0, ultimaFoto = 0;
  String fotoPronta = null;   // JPEG base64 da mandare al giro dopo
  final JSONArray esiti = new JSONArray();
  volatile long premiInstallaFino = 0;   // finestra in cui il robot B puo premere "Aggiorna" nell'installatore

  // 22/12/2026 (Daniel: 2 APK separati): il lavoro del guardiano lo fa ora il ROBOT CONTROLLORE (robotb/, com.dz.robotb), che chiede lo
  // stato a questa app ogni 20 s (RobotStato). Finche si fa sentire, qui non si fa niente; se tace da 2 minuti questo guardiano riprende.
  static final String CONTROLLORE = "com.dz.robotb";
  static final long CONTROLLORE_MS = 2 * 60 * 1000L;
  static volatile long vistoControllore = 0;
  static boolean passivo() { return vistoControllore > 0 && SystemClock.elapsedRealtime() - vistoControllore < CONTROLLORE_MS; }
  static boolean controlloreInstallato(Context c) {
    try { c.getPackageManager().getPackageInfo(CONTROLLORE, 0); return true; } catch (Exception e) { return false; }
  }

  final Runnable giro = new Runnable() { @Override public void run() { giro(); } };

  @Override
  protected void onServiceConnected() {
    super.onServiceConnected();
    attivo = this;
    prefs = getSharedPreferences("abx", MODE_PRIVATE);
    if (vistoControllore == 0 && controlloreInstallato(this)) vistoControllore = SystemClock.elapsedRealtime(); // 2 minuti per farsi sentire
    h.removeCallbacks(giro);
    h.postDelayed(giro, 3000);
    // Dopo RIAVVIA APP (processo chiuso dal robot B): browser riaperto subito. Altrimenti (aggiornamento, crash) dopo 2 minuti.
    if (prefs.getBoolean("robotb_riapri", false)) {
      prefs.edit().putBoolean("robotb_riapri", false).apply();
      h.postDelayed(() -> { if (robot() && BrowserActivity.attiva == null) apriBrowser(); }, 3000);
    }
    h.postDelayed(this::controllaBrowser, 8000);
  }

  @Override
  public void onDestroy() {
    if (attivo == this) attivo = null;
    h.removeCallbacksAndMessages(null);
    rete.shutdownNow();
    super.onDestroy();
  }

  @Override public void onInterrupt() { }

  boolean robot() { return prefs != null && prefs.getBoolean("robot", false); }
  String ponte() { return prefs.getString("ponte", "").trim(); }
  String pin() { return prefs.getString("pin", "").trim(); }

  // ---------- giro col ponte ----------
  void giro() {
    if (!robot() || ponte().isEmpty() || pin().isEmpty()) { h.postDelayed(giro, LENTO_MS * 3); return; }
    if (inGiro) return;
    inGiro = true;
    Aggiornamento.forseControlla(this, apkAuto);
    if (passivo()) { inGiro = false; h.removeCallbacks(giro); h.postDelayed(giro, LENTO_MS); return; }
    controllaBrowser();
    final JSONObject corpo = new JSONObject();
    try {
      corpo.put("k", pin());
      corpo.put("cmd", "guardia");
      corpo.put("apk", versione(this));
      corpo.put("sdk", Build.VERSION.SDK_INT);
      corpo.put("modello", Build.MANUFACTURER + " " + Build.MODEL);
      corpo.put("dev", BrowserActivity.idTelefono(this));
      corpo.put("foto_ok", Build.VERSION.SDK_INT >= 30);
      BrowserActivity b = BrowserActivity.attiva;
      corpo.put("browser", b == null ? "chiuso" : b.eseguo ? "lavora" : "libero");
      corpo.put("agg", (controlloreInstallato(this) ? "CONTROLLORE SEPARATO MUTO, lavora la riserva. " : "") + Aggiornamento.stato);
      synchronized (esiti) {
        if (esiti.length() > 0) { corpo.put("esiti", new JSONArray(esiti.toString())); while (esiti.length() > 0) esiti.remove(0); }
      }
      if (fotoPronta != null) { corpo.put("foto", fotoPronta); fotoPronta = null; }
      long ora = SystemClock.elapsedRealtime();
      if (ora - ultimaSalute >= SALUTE_MS) { ultimaSalute = ora; corpo.put("salute", salute()); }
    } catch (Exception e) { }
    final String url = ponte(), biscotti = biscotti(url);
    if (rete.isShutdown()) return;
    rete.execute(() -> {
      JSONObject r = posta(url, biscotti, corpo);
      h.post(() -> { inGiro = false; risposta(r); });
    });
  }

  // 18/12/2026 (Daniel, controllo del telefono robot): salute mandata al ponte una volta al minuto (ROBOT-X 0.5.3 la scrive in
  // IMPOSTAZIONI GB_SALUTE e avvisa nel REGISTRO se c'e un problema). Solo letture: batteria, temperatura, RAM, spazio, ore accese.
  static final long SALUTE_MS = 60000;
  long ultimaSalute = -SALUTE_MS;
  JSONObject salute() {
    JSONObject s = new JSONObject();
    try {
      Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
      if (bi != null) {
        int liv = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), sc = bi.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        if (liv >= 0 && sc > 0) s.put("bat", liv * 100 / sc);
        s.put("carica", bi.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
        int t = bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        if (t != Integer.MIN_VALUE) s.put("temp", t / 10.0);
      }
    } catch (Exception e) { }
    try {
      ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
      ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
      am.getMemoryInfo(mi);
      s.put("ram", mi.availMem / 1048576L);
    } catch (Exception e) { }
    try { s.put("spazio", new StatFs(Environment.getDataDirectory().getPath()).getAvailableBytes() / 1048576L); } catch (Exception e) { }
    try { s.put("ore", SystemClock.elapsedRealtime() / 3600000L); } catch (Exception e) { }
    return s;
  }

  void risposta(JSONObject r) {
    boolean veloce = false;
    if (r != null && r.optBoolean("ok")) {
      apkAuto = r.optBoolean("apkAuto", true);
      vuoleFoto = r.optBoolean("foto", false);
      JSONArray a = r.optJSONArray("azioni");
      for (int i = 0; a != null && i < a.length(); i++) esegui(a.optJSONObject(i));
      if (a != null && a.length() > 0) veloce = true;
      if (vuoleFoto) { veloce = true; foto(); }
    }
    h.removeCallbacks(giro);
    h.postDelayed(giro, veloce ? VELOCE_MS : LENTO_MS);
  }

  // POST {k, cmd, ...} al link /exec del ponte: Google risponde con un redirect (302) che si segue a mano (come il browser).
  static JSONObject posta(String url, String biscotti, JSONObject corpo) {
    try {
      byte[] dati = corpo.toString().getBytes(StandardCharsets.UTF_8);
      HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
      if (biscotti != null && !biscotti.isEmpty()) c.setRequestProperty("Cookie", biscotti);
      c.setInstanceFollowRedirects(false);
      c.setConnectTimeout(15000);
      c.setReadTimeout(30000);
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
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        code = c.getResponseCode();
      }
      InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      int l;
      while (in != null && (l = in.read(buf)) > 0) o.write(buf, 0, l);
      c.disconnect();
      return new JSONObject(o.toString("UTF-8"));
    } catch (Exception e) { return null; }
  }

  // Le chiamate al ponte portano i cookie Google della WebView (come il browser: il ponte e "accesso con account Google").
  static String biscotti(String u) {
    try { String k = CookieManager.getInstance().getCookie(u); return k == null ? "" : k; } catch (Exception e) { return ""; }
  }

  static String versione(Context c) {
    try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { return "0"; }
  }

  void esito(JSONObject a, boolean ok, String msg) {
    try {
      JSONObject e = new JSONObject();
      e.put("riga", a.optInt("riga"));
      e.put("ok", ok);
      e.put("msg", msg);
      synchronized (esiti) { esiti.put(e); }
    } catch (Exception x) { }
  }

  // ---------- azioni di Daniel (pagina ROBOT di PIENISSIMO-X, righe VG-... del foglio del robot) ----------
  void esegui(JSONObject a) {
    if (a == null) return;
    String cmd = a.optString("cmd"), t = a.optString("testo");
    try {
      switch (cmd) {
        case "tocca": {
          String[] p = t.split(",");
          float x = Float.parseFloat(p[0].trim()), y = Float.parseFloat(p[1].trim());
          sveglia();
          tocca(x, y, x, y, 80, a);
          return;
        }
        case "scorri": {
          boolean giu = !"su".equals(t.trim());
          sveglia();
          tocca(0.5f, giu ? 0.75f : 0.3f, 0.5f, giu ? 0.3f : 0.75f, 350, a);
          return;
        }
        case "indietro": esito(a, performGlobalAction(GLOBAL_ACTION_BACK), "indietro"); return;
        case "home": esito(a, performGlobalAction(GLOBAL_ACTION_HOME), "home"); return;
        case "recenti": esito(a, performGlobalAction(GLOBAL_ACTION_RECENTS), "app recenti"); return;
        case "notifiche": esito(a, performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS), "tendina notifiche"); return;
        case "scrivi": esito(a, scrivi(t), "testo scritto"); return;
        case "sveglia": sveglia(); esito(a, true, "schermo acceso"); return;
        case "riavvia": riavviaBrowser(a); return;
        case "riavvia_app": esito(a, true, "app chiusa: Android riaccende il robot B, che riapre il browser"); h.postDelayed(this::chiudiProcesso, 3000); return;
        case "aggiorna_app": esito(a, true, "controllo aggiornamento APK"); Aggiornamento.controlla(this, true); return;
        case "installa_controllore": esito(a, true, "scarico e installo il ROBOT CONTROLLORE"); Aggiornamento.installaControllore(this); return;
        case "riavvia_telefono": riavviaTelefono(a); return;
        case "lista_app": esito(a, true, listaApp()); return;
        case "disattiva_app": disattivaApp(a, t); return;
        default: esito(a, false, "comando del robot B sconosciuto: " + cmd);
      }
    } catch (Exception e) { esito(a, false, cmd + ": " + e.getMessage()); }
  }

  // x, y = frazioni dello schermo intero (come la foto del robot B).
  void tocca(float x0, float y0, float x1, float y1, long ms, JSONObject a) {
    DisplayMetrics m = schermo();
    Path p = new Path();
    p.moveTo(x0 * m.widthPixels, y0 * m.heightPixels);
    if (x1 != x0 || y1 != y0) p.lineTo(x1 * m.widthPixels, y1 * m.heightPixels);
    GestureDescription g = new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, ms)).build();
    boolean ok = dispatchGesture(g, new GestureResultCallback() {
      @Override public void onCompleted(GestureDescription d) { esito(a, true, "fatto"); }
      @Override public void onCancelled(GestureDescription d) { esito(a, false, "tocco annullato da Android"); }
    }, h);
    if (!ok) esito(a, false, "tocco non partito");
  }

  @SuppressWarnings("deprecation")
  DisplayMetrics schermo() {
    DisplayMetrics m = new DisplayMetrics();
    ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(m);
    return m;
  }

  boolean scrivi(String t) {
    AccessibilityNodeInfo r = getRootInActiveWindow();
    AccessibilityNodeInfo f = r == null ? null : r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
    if (f == null) return false;
    Bundle b = new Bundle();
    b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, t);
    return f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
  }

  // Schermo spento = foto nera e tocchi persi: lo si sveglia per qualche secondo (come il comando "schermo acceso").
  @SuppressWarnings("deprecation")
  void sveglia() {
    try {
      PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
      if (pm.isInteractive()) return;
      PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "dzinstall:robotb");
      wl.acquire(8000);
    } catch (Exception e) { }
  }

  // ---------- foto dello schermo intero (Android 11+, nessuna finestra di consenso) ----------
  void foto() {
    if (Build.VERSION.SDK_INT < 30) return;
    long ora = SystemClock.uptimeMillis();
    if (ora - ultimaFoto < 2000) return;
    ultimaFoto = ora;
    sveglia();
    try {
      takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
        @Override public void onSuccess(ScreenshotResult s) {
          try {
            Bitmap hw = Bitmap.wrapHardwareBuffer(s.getHardwareBuffer(), s.getColorSpace());
            if (hw == null) return;
            Bitmap b = hw.copy(Bitmap.Config.ARGB_8888, false);
            hw.recycle();
            s.getHardwareBuffer().close();
            float k = Math.min(1f, 1080f / Math.max(b.getWidth(), b.getHeight()));
            Bitmap x = k < 1f ? Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true) : b;
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            x.compress(Bitmap.CompressFormat.JPEG, 55, o);
            fotoPronta = Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
          } catch (Exception e) { }
        }
        @Override public void onFailure(int code) { }
      });
    } catch (Exception e) { }
  }

  // ---------- browser del robot ----------
  void riavviaBrowser(JSONObject a) {
    BrowserActivity b = BrowserActivity.attiva;
    if (b != null) {
      try { b.runOnUiThread(b::finish); } catch (Exception e) { }
    }
    h.postDelayed(() -> {
      if (BrowserActivity.attiva != null && BrowserActivity.attiva == b) {
        // Il browser non si e chiuso (pagina bloccata): si chiude tutta l'app, Android riaccende il robot B.
        esito(a, true, "browser bloccato: chiudo tutta l'app, si riapre da sola");
        h.postDelayed(this::chiudiProcesso, 2500);
        return;
      }
      apriBrowser();
      esito(a, true, "browser riaperto");
    }, 4000);
  }

  void apriBrowser() {
    try {
      startActivity(new Intent(this, BrowserActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
    } catch (Exception e) { }
  }

  // Robot senza browser da piu di 2 minuti: lo si riapre (dopo un aggiornamento, un crash o una chiusura per sbaglio).
  void controllaBrowser() {
    if (passivo()) return;
    if (!robot() || ponte().isEmpty() || pin().isEmpty()) return;
    if (BrowserActivity.attiva != null) { browserVistoMorto = 0; return; }
    long ora = SystemClock.elapsedRealtime();
    if (browserVistoMorto == 0) { browserVistoMorto = ora; return; }
    if (ora - browserVistoMorto < BROWSER_FUORI_MS) return;
    if (Aggiornamento.inCorso()) return;
    browserVistoMorto = ora;
    apriBrowser();
  }

  void chiudiProcesso() {
    prefs.edit().putBoolean("robotb_riapri", true).commit();
    android.os.Process.killProcess(android.os.Process.myPid());
  }

  // 18/12/2026 (richiesta Daniel: "Lista app", "Aggiungi apk"): elenco delle app del telefono in un colpo, senza fermare il
  // robot e senza scorrere Impostazioni con le foto. Una riga per app: nome|pacchetto|ON/OFF|sistema/utente. Prese le app
  // che Impostazioni > Applicazioni mostra: installate dall'utente, di sistema aggiornate o con icona, e tutte le disattivate.
  // Il foglio tiene l'esito lungo solo se comincia con "APP " (RobotB.gs 0.5.6).
  String listaApp() {
    android.content.pm.PackageManager pm = getPackageManager();
    List<android.content.pm.ApplicationInfo> tutte = pm.getInstalledApplications(0);
    java.util.ArrayList<String> righe = new java.util.ArrayList<>();
    for (android.content.pm.ApplicationInfo ai : tutte) {
      boolean sistema = (ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
      boolean aggiornata = (ai.flags & android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
      boolean icona = pm.getLaunchIntentForPackage(ai.packageName) != null;
      if (sistema && !aggiornata && !icona && ai.enabled) continue;
      String nome;
      try { nome = String.valueOf(pm.getApplicationLabel(ai)).replace('|', ' ').replace('\n', ' ').trim(); } catch (Exception e) { nome = ai.packageName; }
      righe.add(nome + "|" + ai.packageName + "|" + (ai.enabled ? "ON" : "OFF") + "|" + (sistema ? "sistema" : "utente"));
    }
    java.util.Collections.sort(righe, String.CASE_INSENSITIVE_ORDER);
    StringBuilder sb = new StringBuilder("APP " + righe.size() + " (di " + tutte.size() + " pacchetti)");
    for (String r : righe) sb.append('\n').append(r);
    return sb.toString();
  }

  // 18/12/2026 (Daniel: "preferisco il nuovo APK"): spegne le app che non servono al robot senza coordinate. testo = pacchetti
  // separati da virgola (max 20 per comando, cosi l'esito arriva prima dei 3 minuti). Per ogni app: pagina Info app di Android,
  // tasto "Disattiva" e conferma "Disabilita applicazione" cercati per scritta, poi controllo vero (PackageManager). Le app che
  // servono al robot sono protette. Alla fine torna il browser del robot. Esito con "APP " davanti (il foglio lo tiene lungo).
  static final java.util.Set<String> APP_PROTETTE = new java.util.HashSet<>(java.util.Arrays.asList(
    "com.dz.install.dz_app", CONTROLLORE, "com.google.android.webview", "com.google.android.gms", "com.android.vending",
    "com.samsung.android.honeyboard", "com.android.settings", "com.samsung.accessibility", "com.anydesk.adcontrol.ad1",
    "com.google.android.tts", "com.samsung.SMT", "com.google.android.networkstack", "com.samsung.android.fast",
    "com.google.android.documentsui", "com.osp.app.signin", "com.samsung.android.lool"));
  void disattivaApp(JSONObject a, String t) {
    java.util.ArrayList<String> pk = new java.util.ArrayList<>();
    for (String x : (t == null ? "" : t).split("[,;\\s]+")) if (!x.trim().isEmpty() && pk.size() < 20) pk.add(x.trim());
    if (pk.isEmpty()) { esito(a, false, "disattiva_app: scrivi i pacchetti nel TESTO, separati da virgola"); return; }
    sveglia();
    StringBuilder sb = new StringBuilder("APP disattiva " + pk.size());
    disattivaPasso(a, pk, 0, sb);
  }
  void disattivaPasso(JSONObject a, java.util.ArrayList<String> pk, int i, StringBuilder sb) {
    if (i >= pk.size()) { apriBrowser(); esito(a, true, sb.toString()); h.post(giro); return; }
    String p = pk.get(i);
    Boolean on = appAccesa(p);
    if (APP_PROTETTE.contains(p)) { sb.append('\n').append(p).append("|protetta, lasciata"); disattivaPasso(a, pk, i + 1, sb); return; }
    if (on == null) { sb.append('\n').append(p).append("|non installata"); disattivaPasso(a, pk, i + 1, sb); return; }
    if (!on) { sb.append('\n').append(p).append("|gia spenta"); disattivaPasso(a, pk, i + 1, sb); return; }
    try {
      startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + p))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    } catch (Exception e) { sb.append('\n').append(p).append("|pagina non aperta"); disattivaPasso(a, pk, i + 1, sb); return; }
    h.postDelayed(() -> {
      boolean tasto = premiTesto(new String[] {"Disattiva", "Disabilita", "Disable"});
      h.postDelayed(() -> {
        if (tasto) premiTesto(new String[] {"Disabilita applicazione", "Disattiva applicazione", "Disable app"});
        h.postDelayed(() -> {
          Boolean ora = appAccesa(p);
          sb.append('\n').append(p).append(ora != null && !ora ? "|SPENTA" : (tasto ? "|non spenta (conferma non trovata)" : "|Android non la fa spegnere"));
          disattivaPasso(a, pk, i + 1, sb);
        }, 1500);
      }, 1500);
    }, 2500);
  }
  Boolean appAccesa(String p) {
    try { return getPackageManager().getApplicationInfo(p, 0).enabled; } catch (Exception e) { return null; }
  }

  // ---------- 18/12/2026 (Daniel): riavvio del TELEFONO dal robot B ----------
  // Prova del 18/12 alle 16:04 fatta a tocchi (tendina > spegnimento > Riavvia > Riavvia): ripartiti da soli robot B, browser e
  // back office in 3-4 minuti. Qui senza coordinate: menu di spegnimento con l'azione di Android, poi "Riavvia" cercato per scritta
  // in tutte le finestre e premuto (Samsung chiede di toccarlo due volte). L'esito parte PRIMA del riavvio (giro subito),
  // i tocchi dopo 6 secondi. Se "Riavvia" non si trova in 4 tentativi si chiude il menu (indietro).
  void riavviaTelefono(JSONObject a) {
    sveglia();
    esito(a, true, "riavvio del telefono: parte fra 6 secondi");
    h.post(giro);
    h.postDelayed(() -> {
      if (!performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)) return;
      h.postDelayed(() -> premiRiavvia(0), 2000);
    }, 6000);
  }
  void premiRiavvia(int volta) {
    if (volta >= 4) { performGlobalAction(GLOBAL_ACTION_BACK); return; }
    premiTesto(new String[] {"Riavvia", "Riavvio", "Restart"});
    h.postDelayed(() -> premiRiavvia(volta + 1), 2500);
  }
  boolean premiTesto(String[] testi) {
    java.util.ArrayList<AccessibilityNodeInfo> radici = new java.util.ArrayList<>();
    try { for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) { AccessibilityNodeInfo r = w.getRoot(); if (r != null) radici.add(r); } } catch (Exception e) { }
    AccessibilityNodeInfo ra = getRootInActiveWindow(); if (ra != null) radici.add(ra);
    for (AccessibilityNodeInfo r : radici) for (String t : testi) {
      List<AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByText(t);
      for (AccessibilityNodeInfo n : l) {
        if (n == null || !n.isEnabled()) continue;
        CharSequence tx = n.getText();
        if (tx == null || !tx.toString().trim().equalsIgnoreCase(t)) continue;
        AccessibilityNodeInfo c = n;
        while (c != null && !c.isClickable()) c = c.getParent();
        if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
      }
    }
    return false;
  }

  // ---------- conferma dell'aggiornamento (solo nell'installatore di Android, solo subito dopo averlo chiesto) ----------
  void aspettaInstalla() { premiInstallaFino = SystemClock.uptimeMillis() + 2 * 60 * 1000L; }

  @Override
  public void onAccessibilityEvent(AccessibilityEvent e) {
    if (e == null || SystemClock.uptimeMillis() > premiInstallaFino) return;
    CharSequence pk = e.getPackageName();
    if (pk == null || !pk.toString().contains("packageinstaller")) return;
    AccessibilityNodeInfo r = getRootInActiveWindow();
    if (r == null) return;
    for (String t : new String[] {"Aggiorna", "Installa", "Update", "Install"}) {
      List<AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByText(t);
      for (AccessibilityNodeInfo n : l) {
        if (n == null || !n.isEnabled()) continue;
        CharSequence tx = n.getText();
        if (tx == null || !tx.toString().trim().equalsIgnoreCase(t)) continue;
        AccessibilityNodeInfo c = n;
        while (c != null && !c.isClickable()) c = c.getParent();
        if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { premiInstallaFino = 0; Aggiornamento.stato = "confermato dal robot B"; return; }
      }
    }
  }
}
