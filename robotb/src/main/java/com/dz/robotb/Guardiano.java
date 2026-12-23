// ROBOT CONTROLLORE - idea e sviluppo by Daniel Zavan
// 22/12/2026 (Daniel: "2 APK separati: robot browser, che lavora in Pienissimo, e un robot controllore che avvii e faccia tutto il resto").
// Prima era Guardiano.java dentro APPINSTALL-X: stesso processo e stesso filo del browser, quindi si bloccava con lui.
// Qui due fili separati:
//   - sorveglia: ogni 20 s chiede al robot browser i segni di vita (RobotStato di APPINSTALL-X) e, se serve, lo riapre, lo chiude a
//     forza (RobotFreno) o riavvia il telefono. Le regole e i minuti stanno in Sorveglia.java. Lavora anche senza internet;
//   - ponte: stesso cmd "guardia" di prima (foglio COMANDI righe VG-..., GB_VIVO, GB_SALUTE, foto, giro ordini di ROBOT-X 0.5.11).
// Il ponte vuole l'accesso Google: i cookie li passa il robot browser; qui resta l'ultima copia, cifrata (Cassaforte.java).
// Anche gli aggiornamenti: li scarica e installa il robot browser (Aggiornamento.java), che ha gia il permesso; qui si preme la conferma.
// Senza il controllore, dopo 2 minuti riprende da solo il guardiano vecchio dentro APPINSTALL-X (riserva).
package com.dz.robotb;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.ContentProviderClient;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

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
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class Guardiano extends AccessibilityService {
  static final String BROWSER = "com.dz.install.dz_app", BROWSER_PAGINA = "com.dz.install.BrowserActivity", TAG = "ROBOTB", WEBCAM = "com.dz.webcam";
  static final long LENTO_MS = 20000, VELOCE_MS = 2500, SALUTE_MS = 60000;
  static volatile Guardiano attivo;
  final Handler h = new Handler(Looper.getMainLooper());
  final ScheduledExecutorService filoSorveglia = Executors.newSingleThreadScheduledExecutor(), filoPonte = Executors.newSingleThreadScheduledExecutor();
  final ExecutorService filoDomande = Executors.newCachedThreadPool();
  final Sorveglia regole = new Sorveglia(BuildConfig.MINUTO_MS);
  final JSONArray esiti = new JSONArray();
  final Ritorno ritorno = new Ritorno(BuildConfig.MINUTO_MS);
  Diario diario;
  volatile String stampanteIp = "", stampanteWifi = "";   // dove sta la stampante: arriva dal ponte (PRINT-X, pagina PC E DYMO)
  volatile boolean reteTorna = true;
  volatile long schermoUsato = -10 * 60000L;   // elapsedRealtime: ultima foto o tocco chiesto da fuori
  SharedPreferences prefs;
  Cassaforte cassaforte;
  PowerManager.WakeLock sveglio;
  Future<Bundle> domanda;                       // ultima domanda al robot browser: se e ancora appesa non se ne fanno altre
  volatile Sorveglia.Segni segni = new Sorveglia.Segni();
  volatile String ponte = "", pin = "", dev = "", biscotti = "", versioneBrowser = "?", aggBrowser = "", nota = "";
  volatile boolean robot = false, apkAuto = true;
  volatile long ponteOk = 0, premiFino = 0;     // elapsedRealtime
  volatile String fotoPronta = null;
  long ultimaSalute = -SALUTE_MS, ultimaFoto = 0;
  ScheduledFuture<?> prossimoPonte;

  @Override
  protected void onServiceConnected() {
    super.onServiceConnected();
    attivo = this;
    prefs = getSharedPreferences("robotb", MODE_PRIVATE);
    cassaforte = new Cassaforte(prefs);
    JSONObject c = cassaforte.leggi();
    ponte = c.optString("ponte"); pin = c.optString("pin"); dev = c.optString("dev"); biscotti = c.optString("biscotti");
    robot = prefs.getBoolean("robot", false);
    regole.riavvioTelefono = prefs.getLong("riavvio", 0);
    stampanteIp = prefs.getString("stIp", ""); stampanteWifi = prefs.getString("stWifi", "");
    diario = new Diario(prefs.getString("diario", ""));
    long acceso = SystemClock.elapsedRealtime();
    if (acceso < 10 * 60000L && diario.avvio(prefs.getLong("vivo", 0), System.currentTimeMillis() - acceso)) prefs.edit().putString("diario", diario.testo()).apply();
    filoSorveglia.scheduleWithFixedDelay(this::sorveglia, 1000, Math.min(LENTO_MS, BuildConfig.MINUTO_MS / 3), TimeUnit.MILLISECONDS);
    zitte = prefs.getString("spieZitte", "");
    registerReceiver(accesoSpento, new IntentFilter(Intent.ACTION_SCREEN_ON));
    h.postDelayed(giroSpie, 5000);
    girosubito();
    Log.i(TAG, "acceso, versione " + BuildConfig.VERSION_NAME);
  }

  @Override
  public void onDestroy() {
    if (attivo == this) attivo = null;
    togliImpronta();
    togliVelo();
    zittoVoce();
    try { unregisterReceiver(accesoSpento); } catch (Exception e) { }
    h.removeCallbacksAndMessages(null);
    filoSorveglia.shutdownNow();
    filoPonte.shutdownNow();
    filoDomande.shutdownNow();
    if (sveglio != null && sveglio.isHeld()) sveglio.release();
    super.onDestroy();
  }

  @Override public void onInterrupt() { }

  // ---------- sorveglianza del robot browser ----------
  void sorveglia() {
    try {
      Sorveglia.Segni s = leggi();
      segni = s;
      if (s.risponde && s.robot != robot) { robot = s.robot; prefs.edit().putBoolean("robot", robot).apply(); }
      if (!s.risponde) s.robot = robot;         // non risponde: vale l'ultima cosa che si sa
      tieniSveglio(robot);
      giroRete(s);
      if (SystemClock.elapsedRealtime() < premiFino) h.post(this::premiInstalla);
      long ora = SystemClock.elapsedRealtime();
      Sorveglia.Azione a = regole.passo(ora, System.currentTimeMillis(), s, ponteOk > 0 && ora - ponteOk < 90000, rete());
      if (a == Sorveglia.Azione.NIENTE) return;
      nota = a.testo + " " + new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ITALY).format(new java.util.Date());
      Log.i(TAG, "azione " + a + " guasto da ms " + regole.guastoDaMs(ora));
      switch (a) {
        case APRI: apriBrowser(); break;
        case RIAPRI: chiediAlBrowser("chiudi", null, 5000); Thread.sleep(4000); apriBrowser(); break;
        case CHIUDI_E_APRI: freno(); Thread.sleep(3000); apriBrowser(); break;
        case RIAVVIA_TELEFONO: h.post(() -> riavviaTelefono(null)); break;
        default:
      }
    } catch (InterruptedException e) { Thread.currentThread().interrupt();
    } catch (Exception e) { Log.w(TAG, "sorveglia: " + e); }
  }

  Sorveglia.Segni leggi() {
    Sorveglia.Segni s = new Sorveglia.Segni();
    Bundle x = new Bundle();
    x.putBoolean("apkAuto", apkAuto);
    Bundle b = chiediAlBrowser("stato", x, 8000);
    if (b == null) return s;
    s.risponde = true;
    s.robot = b.getBoolean("robot");
    s.aperto = b.getBoolean("aperto");
    s.condividi = b.getBoolean("condividi");
    s.lavora = b.getBoolean("lavora");
    s.aggiorna = b.getBoolean("aggiorna");
    s.etaGiro = b.getLong("etaGiro");
    s.etaPagina = b.getLong("etaPagina");
    s.etaPonte = b.getLong("etaPonte");
    versioneBrowser = b.getString("versione", "?");
    aggBrowser = b.getString("agg", "");
    premiFino = Math.max(premiFino, b.getLong("conferma"));
    String p = b.getString("ponte", ""), k = b.getString("pin", ""), d = b.getString("dev", ""), c = b.getString("biscotti", "");
    if (!s.robot || p.isEmpty()) return s;
    if (c.isEmpty() && p.equals(ponte)) c = biscotti;   // browser chiuso: si tiene l'ultimo accesso buono
    if (!p.equals(ponte) || !k.equals(pin) || !d.equals(dev) || !c.equals(biscotti)) {
      ponte = p; pin = k; dev = d; biscotti = c;
      cassaforte.scrivi(p, k, d, c);
    }
    return s;
  }

  // Client "unstable": se il browser muore durante la domanda, Android non chiude anche il controllore.
  Bundle chiediAlBrowser(String metodo, Bundle extra, long ms) {
    if (domanda != null && !domanda.isDone()) return null;
    domanda = filoDomande.submit(() -> chiama(BROWSER + ".robot", metodo, extra));
    try { return domanda.get(ms, TimeUnit.MILLISECONDS); } catch (Exception e) { return null; }
  }
  Bundle chiama(String porta, String metodo, Bundle extra) {
    ContentProviderClient c = null;
    try {
      c = getContentResolver().acquireUnstableContentProviderClient(porta);
      return c == null ? null : c.call(metodo, null, extra);
    } catch (Exception e) { return null; }
    finally { if (c != null) c.close(); }
  }
  boolean freno() {
    Future<Bundle> f = filoDomande.submit(() -> chiama(BROWSER + ".freno", "ferma", null));
    try { Bundle b = f.get(15000, TimeUnit.MILLISECONDS); Log.i(TAG, "freno: " + (b == null ? "nessuna risposta" : "chiusi " + b.getInt("chiusi"))); return b != null; }
    catch (Exception e) { Log.w(TAG, "freno: " + e); return false; }
  }

  void apriBrowser() {
    try {
      startActivity(new Intent().setComponent(new ComponentName(BROWSER, BROWSER_PAGINA)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
    } catch (Exception e) { Log.w(TAG, "apri: " + e); }
  }

  boolean rete() {
    try {
      ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
      NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
      return n != null && n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    } catch (Exception e) { return false; }
  }

  // ---------- corrente e Wi-Fi (Diario.java, Ritorno.java) ----------
  long vivoScritto = 0;
  void giroRete(Sorveglia.Segni s) {
    try {
      long ora = SystemClock.elapsedRealtime(), vera = System.currentTimeMillis();
      char r = Ritorno.stato(mioIp(), stampanteIp);
      SharedPreferences.Editor e = prefs.edit();
      boolean scrivi = diario.passo(vera, inCarica(), r, rete());
      if (scrivi) e.putString("diario", diario.testo());
      if (ora - vivoScritto >= 60000) { vivoScritto = ora; e.putLong("vivo", vera); scrivi = true; }
      if (scrivi) e.apply();
      boolean libero = robot && s.risponde && s.aperto && !s.lavora && !s.aggiorna && ora - schermoUsato > 3 * BuildConfig.MINUTO_MS;
      if (ritorno.tocca(ora, r == 'A' && reteTorna && !stampanteWifi.isEmpty(), libero)) h.post(() -> tornaRete(stampanteWifi));
    } catch (Exception e) { Log.w(TAG, "rete: " + e); }
  }
  boolean inCarica() {
    Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    return bi == null || bi.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
  }
  // Indirizzo del telefono sulla Wi-Fi ("" = nessuna Wi-Fi). Non serve il permesso posizione, che servirebbe per leggere il nome della rete.
  String mioIp() {
    ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
    android.net.Network n = cm.getActiveNetwork();
    android.net.LinkProperties l = n == null ? null : cm.getLinkProperties(n);
    if (l == null) return "";
    for (android.net.LinkAddress a : l.getLinkAddresses()) if (a.getAddress() instanceof java.net.Inet4Address) return a.getAddress().getHostAddress();
    return "";
  }

  // Apre l'elenco delle Wi-Fi e tocca quella della stampante, poi rimette davanti il browser. Se non e in elenco non tocca niente.
  void tornaRete(String wifi) {
    Log.i(TAG, "torno sulla Wi-Fi " + wifi);
    svegliaPer(40000);
    aSchermoAcceso(() -> {
      try {
        startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
      } catch (Exception e) { Log.w(TAG, "Wi-Fi: " + e); return; }
      h.postDelayed(() -> cercaRete(wifi, 0), 7000);
    }, () -> { nota = "Wi-Fi " + wifi + ": lo schermo non si accende"; Log.w(TAG, nota); });
  }
  void cercaRete(String wifi, int volta) {
    boolean trovata = premiRete(wifi);
    if (!trovata && volta < 6) {   // l'elenco puo comparire tardi: prima si aspetta, poi si scorre
      if (volta >= 2) for (AccessibilityNodeInfo r : impostazioni()) scorri(r, 0);
      h.postDelayed(() -> cercaRete(wifi, volta + 1), 2000);
      return;
    }
    if (!trovata && BuildConfig.DEBUG) Log.w(TAG, "si vede: " + vista());
    boolean aPosto = !trovata && "SM-A137F".equals(Build.MODEL) && nascoste() && toccaPrimaRete();
    h.postDelayed(() -> {
      if (robot) apriBrowser();
      boolean ok = Ritorno.stato(mioIp(), stampanteIp) == 'S';
      nota = (ok ? "tornato sulla Wi-Fi " + wifi : "Wi-Fi " + wifi + (trovata ? " toccata, non ancora collegata" : aPosto ? " toccata a posizione, non ancora collegata" : " non trovata")) + " "
        + new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ITALY).format(new java.util.Date());
      Log.i(TAG, nota);
      girosubito();
    }, trovata || aPosto ? 10000 : 500);
  }
  // Android puo non far leggere la pagina Wi-Fi ai servizi di accessibilita (visto sul telefono simulato con Android 14: finestra davanti,
  // contenuto vuoto). Allora si tocca la prima rete disponibile: sul Samsung A13 le reti salvate stanno in cima (visto 23/12/2026) e salvate
  // sono solo quella della stampante e la riserva. Se e un'altra chiede la password: il browser torna davanti e non succede niente.
  // SOLO su quel modello: altrove nello stesso punto puo esserci l'interruttore del Wi-Fi (successo sul telefono simulato: rimasto senza rete).
  static final float RETE_X = 0.40f, RETE_Y = 0.494f;
  boolean nascoste() {
    try {
      for (android.view.accessibility.AccessibilityWindowInfo w : getWindows())
        if (w.isActive() && w.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) return w.getRoot() == null;
    } catch (Exception e) { Log.w(TAG, "finestre: " + e); }
    return false;
  }
  boolean toccaPrimaRete() {
    DisplayMetrics m = schermo();
    float x = RETE_X * m.widthPixels, y = RETE_Y * m.heightPixels;
    Path p = new Path();
    p.moveTo(x, y);
    return dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, 80)).build(), new GestureResultCallback() {
      @Override public void onCompleted(GestureDescription d) { improntina(x, y); }
    }, h);
  }
  List<AccessibilityNodeInfo> impostazioni() {
    List<AccessibilityNodeInfo> l = new java.util.ArrayList<>();
    try {
      for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) {
        AccessibilityNodeInfo r = w.getRoot();
        if (r != null && r.getPackageName() != null && r.getPackageName().toString().contains("settings")) l.add(r);
      }
    } catch (Exception e) { Log.w(TAG, "finestre: " + e); }
    return l;
  }
  String vista() {
    StringBuilder b = new StringBuilder();
    try {
      for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) {
        AccessibilityNodeInfo r = w.getRoot();
        b.append('[').append(w.getTitle()).append(", tipo ").append(w.getType()).append(w.isActive() ? ", attiva" : "").append(", ").append(r == null ? "senza contenuto" : r.getPackageName()).append("] ");
        if (r != null) testi(r, b, 0);
      }
    } catch (Exception e) { b.append(e); }
    return b.length() > 1500 ? b.substring(0, 1500) : b.toString();
  }
  void testi(AccessibilityNodeInfo n, StringBuilder b, int fondo) {
    if (n == null || fondo > 25) return;
    if (n.getText() != null) b.append(n.getText()).append(" | ");
    if (n.getContentDescription() != null) b.append('(').append(n.getContentDescription()).append(") ");
    for (int i = 0; i < n.getChildCount(); i++) testi(n.getChild(i), b, fondo + 1);
  }
  // Il nome intero, o la descrizione che comincia col nome ("NOME, protetta, segnale forte").
  boolean premiRete(String wifi) {
    for (AccessibilityNodeInfo r : impostazioni()) for (AccessibilityNodeInfo n : r.findAccessibilityNodeInfosByText(wifi)) {
      String t = n.getText() == null ? "" : n.getText().toString().trim(), d = n.getContentDescription() == null ? "" : n.getContentDescription().toString().trim();
      if (!t.equals(wifi) && !d.equals(wifi) && !d.startsWith(wifi + ",")) continue;
      AccessibilityNodeInfo c = n;
      while (c != null && !c.isClickable()) c = c.getParent();
      if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
    }
    return false;
  }
  boolean scorri(AccessibilityNodeInfo n, int fondo) {
    if (n == null || fondo > 25) return false;
    if (n.isScrollable() && n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return true;
    for (int i = 0; i < n.getChildCount(); i++) if (scorri(n.getChild(i), fondo + 1)) return true;
    return false;
  }

  // ---------- lampi a schermo spento (Spie.java) ----------
  // Il lampo: velo colorato pronto, schermo acceso per un attimo, schermo rispento. Mai mentre il browser lavora o a schermo gia acceso
  // (webcam, qualcuno che usa il telefono). ORDINI-X dice rosso e arancio (ROBOT-X, risposta di "guardia"); il resto lo sa il telefono.
  volatile String spiaRosso = "", zitte = "";            // zitte = chiavi degli arancioni gia toccati, "|k1|k2|"
  volatile JSONArray spiaArancio = new JSONArray();      // [{k: chiave, t: nome dell'ordine}]
  volatile JSONArray spiaBianco = new JSONArray();       // [{k: chiave, t: scritta}]: vaschette chantilly chieste dai clienti
  volatile int volumeBeep = 60;                          // 0-100, dal foglio del robot (BEEP_VOLUME)
  volatile long azioneUsata = -10 * 60000L;              // elapsedRealtime: ultimo comando da fuori (non le foto, che l'avviso devono vederlo)
  volatile int beepMin = 10;                             // minuti fra un beep di promemoria e l'altro, dal foglio del robot (BEEP_MIN)
  String biancoSu = "";                                  // chiave dell'avviso bianco davanti adesso, "" = nessuno
  String biancoUlt = "";                                 // ultimo mostrato: se il browser lavora in mezzo si riparte da li
  int biancoPos = 0;                                     // il suo posto in elenco
  long biancoDal = 0;                                    // elapsedRealtime da quando si vede
  long biancoCambio = 0;                                 // elapsedRealtime da quando e un avviso DIVERSO da quello di prima: subito dopo il tocco non vale
  final java.util.Set<String> biancoVisti = new java.util.HashSet<>();   // gia annunciati col beep
  boolean eraSpento = false;                             // lo schermo era spento prima dell'avviso: dopo il tocco si rispegne
  long ultimoBeep = -10 * 60000L;
  volatile long spiaOrdini = 0;                          // elapsedRealtime del controllo ordini, 0 = mai arrivato
  long ultimoLampo = 0, acceso0 = SystemClock.elapsedRealtime();
  android.widget.TextView velo;
  boolean lampo = false;                                 // il velo e quello di un lampo: poi si rispegne
  PowerManager.WakeLock lampoWl;

  void leggiSpie(JSONObject x) {
    if (x == null) return;                               // ROBOT-X vecchio: niente verde
    spiaRosso = x.optString("rosso");
    JSONArray l = x.optJSONArray("arancio");
    spiaArancio = l == null ? new JSONArray() : l;
    JSONArray bi = x.optJSONArray("bianco");
    spiaBianco = bi == null ? new JSONArray() : bi;
    volumeBeep = Math.max(0, Math.min(100, x.optInt("volume", 60)));
    beepMin = Math.max(1, x.optInt("beepMin", 10));
    long eta = x.optLong("eta", -1);
    spiaOrdini = eta < 0 ? 0 : SystemClock.elapsedRealtime() - eta;
    StringBuilder b = new StringBuilder("|");            // si ricordano solo i toccati ancora in elenco
    for (JSONArray a : new JSONArray[] { spiaArancio, spiaBianco })
      for (int i = 0; i < a.length(); i++) { String k = a.optJSONObject(i).optString("k"); if (zitte.contains("|" + k + "|")) b.append(k).append('|'); }
    if (!b.toString().equals(zitte)) { zitte = b.toString(); prefs.edit().putString("spieZitte", zitte).apply(); }
  }
  String arancio() {
    StringBuilder b = new StringBuilder();
    JSONArray l = spiaArancio;
    for (int i = 0; i < l.length(); i++) { JSONObject o = l.optJSONObject(i); if (!zitte.contains("|" + o.optString("k") + "|")) b.append(b.length() > 0 ? "\n" : "").append(o.optString("t")); }
    return b.toString();
  }
  void zittisci() {
    JSONArray l = spiaArancio;
    for (int i = 0; i < l.length(); i++) zitta(l.optJSONObject(i).optString("k"));
    Log.i(TAG, "arancione toccato");
  }
  void zitta(String k) {
    if (zitte.contains("|" + k + "|")) return;
    zitte = (zitte.isEmpty() ? "|" : zitte) + k + "|";
    prefs.edit().putString("spieZitte", zitte).apply();
  }

  // ---------- avviso bianco (23/12/2026, Daniel): un cliente ha chiesto la vaschetta di chantilly ----------
  // Schermo acceso con la scritta finche qualcuno la tocca. Piu di uno (Daniel 23/12 13:15): a rotazione, 10 secondi l'uno, in tre toni dal bianco
  // al grigio, con "1 di 3"; un tocco toglie solo quello che si vede. Nel primo secondo e mezzo il tocco non conta: era per quello di prima.
  // Un beep quando ne arriva uno nuovo, poi un promemoria ogni beepMin minuti (ogni 30 secondi era insopportabile, Rosy 23/12).
  // Mentre il browser lavora (o arrivano comandi da fuori) la scritta si toglie e torna dopo.
  static final long GIRO_MS = 10000, TOCCO_MS = 1500;
  java.util.List<JSONObject> bianchi() {
    java.util.List<JSONObject> r = new java.util.ArrayList<>();
    JSONArray l = spiaBianco;
    for (int i = 0; i < l.length(); i++) { JSONObject o = l.optJSONObject(i); if (o != null && !zitte.contains("|" + o.optString("k") + "|")) r.add(o); }
    return r;
  }
  static int posto(java.util.List<JSONObject> l, String k) {
    for (int i = 0; i < l.size(); i++) if (l.get(i).optString("k").equals(k)) return i;
    return -1;
  }
  // true = c'e un avviso bianco aperto: niente lampi
  boolean giroBianco() {
    java.util.List<JSONObject> l = bianchi();
    if (!robot || l.isEmpty()) { biancoVisti.clear(); biancoUlt = ""; biancoPos = 0; if (!biancoSu.isEmpty()) chiudiBianco(); return false; }
    long ora = SystemClock.elapsedRealtime();
    boolean nuovo = false;
    for (JSONObject o : l) nuovo |= biancoVisti.add(o.optString("k"));
    if (nuovo || ora - ultimoBeep >= beepMin * BuildConfig.MINUTO_MS) { ultimoBeep = ora; beep(); }
    if (saluto) { eraSpento = eraSpento || salutoDaSpento; togliVelo(); }   // la manina non copre mai un avviso
    if (lampo) return true;                              // finisce il lampo, poi tocca a questo
    Sorveglia.Segni s = segni;
    if (s.lavora || s.aggiorna || ora - azioneUsata < 15000 || ora < riavvioFino) { if (!biancoSu.isEmpty()) togliVelo(); return true; }
    boolean davanti = velo != null && !biancoSu.isEmpty();
    int n = l.size(), p = posto(l, biancoUlt);
    if (p < 0) p = biancoPos % n;                        // appena toccato: tocca a quello che ne ha preso il posto
    else if (davanti && ora - biancoDal >= GIRO_MS - 2500) p = (p + 1) % n;
    JSONObject o = l.get(p);
    String k = o.optString("k"), t = (n > 1 ? (p + 1) + " di " + n + "\n\n" : "") + o.optString("t") + "\n\nTocca = fatto";
    boolean spento = !schermoAcceso();
    if (!davanti) {
      mostraVelo(Spie.Colore.BIANCO, t);
      velo.setOnClickListener(x -> toccatoBianco());
      if (spento) eraSpento = true;
      tieniAcceso();
    } else {
      if (!t.contentEquals(velo.getText())) velo.setText(t);
      if (spento) tieniAcceso();
    }
    velo.setBackgroundColor(Spie.grigio(p, n));
    if (!davanti || !k.equals(biancoSu)) { biancoDal = ora; Log.i(TAG, "bianco mostrato " + k + " " + (p + 1) + "/" + n); }
    if (!k.equals(biancoUlt)) biancoCambio = ora;
    biancoSu = biancoUlt = k;
    biancoPos = p;
    return true;
  }
  void toccatoBianco() {
    if (biancoSu.isEmpty() || SystemClock.elapsedRealtime() - biancoCambio < TOCCO_MS) { Log.i(TAG, "bianco: tocco troppo presto"); return; }
    String k = biancoSu;
    java.util.List<JSONObject> l = bianchi();
    int p = posto(l, k);
    if (p >= 0) nota = "fatto " + l.get(p).optString("t").replaceAll("\\s+", " ") + " " + new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ITALY).format(new java.util.Date());
    zitta(k);
    Log.i(TAG, "bianco toccato " + k);
    if (bianchi().isEmpty()) chiudiBianco(); else { togliVelo(); h.postDelayed(this::giroBianco, 800); }
  }
  void tieniAcceso() {
    if (lampoWl != null && lampoWl.isHeld()) lampoWl.release();
    lampoWl = accendi(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "robotb:bianco", 0);
  }
  // Tutto a riposo: se lo schermo era spento si rispegne come dopo un lampo (solo a browser libero).
  void chiudiBianco() {
    boolean spegni = eraSpento;
    eraSpento = false;
    if (velo == null || !spegni) { togliVelo(); return; }
    biancoSu = "";
    lampo = true;
    fineLampo();
  }
  void beep() {
    if (volumeBeep == 0) return;
    try {
      android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
      int a = android.media.AudioManager.STREAM_ALARM;   // il telefono e in muto per le notifiche: vale il volume della sveglia
      am.setStreamVolume(a, Math.max(1, Math.round(am.getStreamMaxVolume(a) * volumeBeep / 100f)), 0);
      android.media.ToneGenerator t = new android.media.ToneGenerator(a, android.media.ToneGenerator.MAX_VOLUME);
      t.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 600);
      h.postDelayed(t::release, 1200);
      Log.i(TAG, "beep");
    } catch (Exception e) { Log.w(TAG, "beep: " + e); }
  }

  Spie.Colore coloreSpia() {
    long ora = SystemClock.elapsedRealtime();
    Sorveglia.Segni s = segni;
    long etaPonte = ora - (ponteOk > 0 ? ponteOk : acceso0);
    return Spie.scegli(robot, s, regole.sano(s, etaPonte < 90000), regole.guastoDaMs(ora), etaPonte, BuildConfig.MINUTO_MS,
      spiaOrdini == 0 ? -1 : ora - spiaOrdini, spiaRosso, arancio(), inCarica());
  }
  boolean schermoAcceso() { return ((PowerManager) getSystemService(POWER_SERVICE)).isInteractive(); }

  final Runnable giroSpie = new Runnable() {
    @Override public void run() {
      h.postDelayed(this, 5000);
      try {
        if (giroBianco()) return;
        if (velo != null || segni.lavora || Build.VERSION.SDK_INT < 28 || schermoAcceso()) return;
        Spie.Colore c = coloreSpia();
        long ora = SystemClock.elapsedRealtime();
        if (c == Spie.Colore.VERDE && forseSaluta(ora)) { ultimoLampo = ora; return; }
        if (c == Spie.Colore.NIENTE || ora - ultimoLampo < c.ogni - 2500) return;
        ultimoLampo = ora;
        lampeggia(c);
      } catch (Exception e) { Log.w(TAG, "lampo: " + e); }
    }
  };
  void lampeggia(Spie.Colore c) {
    mostraVelo(c, c == Spie.Colore.ARANCIO ? "MANCA LA FOTO\n\n" + arancio() : c == Spie.Colore.ROSSO ? (spiaRosso.isEmpty() ? "ROBOT FERMO" : spiaRosso) : "");
    lampo = true;
    lampoWl = accendi(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "robotb:lampo", 8000);
    Log.i(TAG, "lampo " + c);
    aspettaAcceso(0, () -> h.postDelayed(this::fineLampo, c == Spie.Colore.VERDE ? 1000 : 2000),
      () -> { Log.w(TAG, "lampo: lo schermo non si accende"); if (lampo) togliVelo(); });
  }
  // ---------- la manina che saluta (23/12/2026, Daniel: "una manina che saluta ... ciao Rosy", "anche a voce", "forza ragazzi, siete bravi") ----------
  // Pochi secondi, 4 volte al giorno (Spie.FASCE), una frase alla volta a turno: non si ripete finche non sono finite tutte. Solo quando
  // partirebbe il lampo verde: schermo spento, robot libero, nessun avviso. Frasi e volume della voce dal foglio del robot (SALUTI,
  // SALUTI_VOCE: 0 = zitta), senza APK nuovo.
  static long durata(String frase) { return Math.max(6000, 4000 + frase.length() * 90L); }   // il tempo di dirla (circa 15 lettere al secondo)
  volatile JSONArray salutiFrasi = new JSONArray();
  volatile int salutiVoce = 0, salutiForza = 0, salutiTono = 100, salutiVelocita = 100;   // volume 0-100; decibel in piu dati alla sola voce; tono e velocita: 100 = normale
  boolean saluto = false, salutoDaSpento = false;
  String fraseDetta = "", voceMsg = "";   // voceMsg = esito in attesa che la voce finisca
  JSONObject voceDa;
  android.speech.tts.TextToSpeech voce;
  android.media.audiofx.LoudnessEnhancer spinta;
  int volumePrima = -1, volumeMio = -1;
  final Runnable fineSaluto = () -> { if (!saluto) return; if (salutoDaSpento) fineLampo(); else togliVelo(); };

  boolean forseSaluta(long ora) {
    if (salutiFrasi.length() == 0 || ora - azioneUsata < 3 * BuildConfig.MINUTO_MS || ora - schermoUsato < 3 * BuildConfig.MINUTO_MS) return false;
    java.util.Calendar c = java.util.Calendar.getInstance();
    long giorno = c.get(java.util.Calendar.YEAR) * 1000L + c.get(java.util.Calendar.DAY_OF_YEAR);
    int f = Spie.fascia(giorno, c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE));
    if (BuildConfig.DEBUG && Log.isLoggable("ROBOTB_SALUTO", Log.DEBUG)) f = 9;   // prova: vale a ogni ora
    if (f < 0 || prefs.getLong("salutoFatto", 0) == giorno * 10 + f) return false;
    if (!((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).getActiveRecordingConfigurations().isEmpty()) return false;   // qualcuno ascolta dalla webcam
    prefs.edit().putLong("salutoFatto", giorno * 10 + f).apply();
    saluta(prossimaFrase(), null);
    return true;
  }
  String prossimaFrase() {
    JSONArray l = salutiFrasi;
    if (l.length() == 0) return "";
    int n = prefs.getInt("salutoPosto", 0) % l.length();
    prefs.edit().putInt("salutoPosto", n + 1).apply();
    return l.optString(n);
  }
  // a = comando "saluta" dal foglio (null = saluto da solo)
  void saluta(String frase, JSONObject a) {
    if (frase.isEmpty() || !bianchi().isEmpty()) { if (a != null) esito(a, false, frase.isEmpty() ? "nessuna frase in SALUTI" : "c'e un avviso aperto"); return; }
    boolean spento = !schermoAcceso();
    mostraVelo(Spie.Colore.MANINA, "");
    fraseDetta = frase;
    lampo = saluto = true;
    salutoDaSpento = spento;
    lampoWl = accendi(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "robotb:saluto", durata(frase) + 8000);
    Log.i(TAG, "saluto " + frase);
    aspettaAcceso(0, () -> {
      if (!saluto) return;
      parlaVoce(frase, a);
      h.postDelayed(fineSaluto, durata(frase));
    }, () -> { if (saluto) togliVelo(); if (a != null) esito(a, false, "lo schermo non si accende"); });
  }
  // Voce del telefono, in italiano, sul canale della sveglia (il telefono e in muto per le notifiche). Alla fine il volume torna com'era.
  void parlaVoce(String testo, JSONObject a) {
    if (salutiVoce == 0) { fineVoce(a, "manina senza voce (SALUTI_VOCE = 0)"); return; }
    zittoVoce();
    try {
      android.speech.tts.TextToSpeech[] io = new android.speech.tts.TextToSpeech[1];
      io[0] = voce = new android.speech.tts.TextToSpeech(this, st -> h.post(() -> {
        android.speech.tts.TextToSpeech v = io[0];
        if (v == null || v != voce) return;
        if (st != android.speech.tts.TextToSpeech.SUCCESS) { zittoVoce(); fineVoce(a, "manina senza voce: la voce del telefono non parte"); return; }
        int l = v.setLanguage(java.util.Locale.ITALY);
        if (l < 0) { zittoVoce(); fineVoce(a, "manina senza voce: manca l'italiano (" + l + ")"); return; }
        if (!saluto) { zittoVoce(); fineVoce(a, "manina tolta prima della voce"); return; }
        android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        int s = android.media.AudioManager.STREAM_ALARM;
        volumePrima = am.getStreamVolume(s);
        am.setStreamVolume(s, Math.max(1, Math.round(am.getStreamMaxVolume(s) * salutiVoce / 100f)), 0);
        volumeMio = am.getStreamVolume(s);
        v.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM)
          .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
        v.setPitch(salutiTono / 100f);
        v.setSpeechRate(salutiVelocita / 100f);
        Bundle p = new Bundle();
        String piu = "";
        if (salutiForza > 0) try {   // piu forte del massimo del telefono; se non si puo, si parla lo stesso
          int sessione = am.generateAudioSessionId();
          spinta = new android.media.audiofx.LoudnessEnhancer(sessione);
          spinta.setTargetGain(salutiForza * 100);
          spinta.setEnabled(true);
          p.putInt(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_SESSION_ID, sessione);
          piu = " (+" + salutiForza + " dB)";
        } catch (Exception e) { Log.w(TAG, "spinta: " + e); piu = " (senza spinta: " + e.getMessage() + ")"; }
        v.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {   // l'esito dice se e uscita davvero tutta
          volatile long da = 0;
          @Override public void onStart(String id) { da = SystemClock.uptimeMillis(); }
          @Override public void onDone(String id) { long ms = SystemClock.uptimeMillis() - da; detta(", detta in " + ms / 1000 + "," + ms % 1000 / 100 + " s"); }
          @Override public void onError(String id) { detta(", ma si e fermata con un errore"); }
          void detta(String come) { h.post(() -> { if (v == voce && !voceMsg.isEmpty()) { String m = voceMsg + come; voceMsg = ""; fineVoce(voceDa, m); } }); }
        });
        int r = v.speak(testo, android.speech.tts.TextToSpeech.QUEUE_FLUSH, p, "saluto");
        Log.i(TAG, "voce " + r);
        if (r != android.speech.tts.TextToSpeech.SUCCESS) { fineVoce(a, "manina, la voce ha dato errore"); return; }
        voceMsg = "manina con la voce" + piu + ", volume " + volumeMio + " su " + am.getStreamMaxVolume(s);
        voceDa = a;
        h.postDelayed(() -> { if (v == voce) zittoVoce(); }, durata(testo) + 5000);   // di solito tace prima, quando si toglie la manina
      }));
    } catch (Exception e) { Log.w(TAG, "voce: " + e); fineVoce(a, "manina senza voce: " + e.getMessage()); }
  }
  void fineVoce(JSONObject a, String msg) {
    Log.i(TAG, msg);
    if (saluto && !msg.startsWith("manina con la voce") && velo instanceof android.widget.TextView) ((android.widget.TextView) velo).setText(fraseDetta);   // senza voce si legge
    if (a != null) esito(a, true, msg);
  }
  void zittoVoce() {
    if (!voceMsg.isEmpty()) { String m = voceMsg + ", interrotta prima della fine"; voceMsg = ""; fineVoce(voceDa, m); }
    if (voce != null) try { voce.stop(); voce.shutdown(); } catch (Exception e) { }
    voce = null;
    if (spinta != null) try { spinta.release(); } catch (Exception e) { }
    spinta = null;
    if (volumePrima < 0) return;
    try {   // se intanto un allarme o un beep ha cambiato il volume, si lascia il suo
      android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
      int s = android.media.AudioManager.STREAM_ALARM;
      if (am.getStreamVolume(s) == volumeMio) am.setStreamVolume(s, volumePrima, 0);
    } catch (Exception e) { }
    volumePrima = -1;
  }

  // Rispegne solo se nel frattempo il browser non ha cominciato a lavorare e nessuno ha toccato. Se non risponde non si spegne niente:
  // ci pensa il telefono col suo tempo.
  void fineLampo() {
    if (!lampo) return;
    filoDomande.execute(() -> {
      Bundle b = null;
      try { b = filoDomande.submit(() -> chiama(BROWSER + ".robot", "occupato", null)).get(1500, TimeUnit.MILLISECONDS); } catch (Exception e) { }
      boolean libero = b != null && !b.getBoolean("occupato", true);
      h.post(() -> {
        if (!lampo) return;                              // toccato: lo schermo resta acceso
        lampo = false;
        if (lampoWl != null && lampoWl.isHeld()) lampoWl.release();
        if (libero) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        h.postDelayed(this::togliVelo, libero ? 700 : 0);
      });
    });
  }

  void mostraVelo(Spie.Colore c, String testo) {
    togliVelo();
    android.widget.TextView v = new android.widget.TextView(this);
    v.setBackgroundColor(c.tinta);
    v.setTextColor(c == Spie.Colore.BIANCO || c == Spie.Colore.MANINA ? android.graphics.Color.BLACK : android.graphics.Color.WHITE);
    v.setTextSize(26);
    if ((c == Spie.Colore.BIANCO || c == Spie.Colore.MANINA) && Build.VERSION.SDK_INT >= 26) v.setAutoSizeTextTypeUniformWithConfiguration(18, 46, 1, android.util.TypedValue.COMPLEX_UNIT_SP);   // piu grande che ci sta
    v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
    v.setGravity(android.view.Gravity.CENTER);
    v.setPadding(40, 40, 40, 40);
    if (c == Spie.Colore.MANINA) {
      int alto = schermo().heightPixels;
      v.setPadding(40, alto * 3 / 4, 40, alto / 12);   // la scritta c'e solo se la voce manca: sotto il sole
      v.setBackground(new Manina(android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.claudio), c.tinta));
    }
    v.setText(testo);
    v.setOnClickListener(x -> { if (c == Spie.Colore.ARANCIO) zittisci(); togliVelo(); });
    WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      android.graphics.PixelFormat.OPAQUE);
    if (c == Spie.Colore.BIANCO) p.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;   // resta acceso finche qualcuno lo tocca
    p.setTitle("SPIA " + c);
    p.screenBrightness = c.luce;
    if (Build.VERSION.SDK_INT >= 28) p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
    if (Build.VERSION.SDK_INT >= 30) p.setFitInsetsTypes(0);
    ((WindowManager) getSystemService(WINDOW_SERVICE)).addView(v, p);
    velo = v;
  }
  void togliVelo() {
    lampo = false;
    if (saluto) { saluto = false; h.removeCallbacks(fineSaluto); zittoVoce(); }
    biancoSu = "";
    h.removeCallbacks(viaVelo);
    if (lampoWl != null && lampoWl.isHeld()) lampoWl.release();
    if (velo == null) return;
    try { ((WindowManager) getSystemService(WINDOW_SERVICE)).removeViewImmediate(velo); } catch (Exception e) { }
    velo = null;
  }
  final Runnable viaVelo = this::togliVelo;

  // Schermo acceso da una persona con un arancione aperto: si vede l'avviso, un tocco lo fa smettere (dopo un minuto si toglie da solo).
  final android.content.BroadcastReceiver accesoSpento = new android.content.BroadcastReceiver() {
    @Override public void onReceive(Context c, Intent i) {   // vale anche se un lampo sta finendo: si riguarda dopo 1,5 s
      h.postDelayed(() -> filoDomande.execute(() -> {
        Bundle b = chiama(BROWSER + ".robot", "occupato", null);
        if (b == null || b.getBoolean("occupato", true)) return;
        h.post(() -> {
          if (velo != null || !schermoAcceso() || SystemClock.elapsedRealtime() - schermoUsato < 15000 || coloreSpia() != Spie.Colore.ARANCIO || !bianchi().isEmpty()) return;
          mostraVelo(Spie.Colore.ARANCIO, "MANCA LA FOTO\n\n" + arancio() + "\n\nTocca per far smettere");
          h.postDelayed(viaVelo, 60000);
        });
      }), 1500);
    }
  };

  // Browser chiuso = nessuno tiene sveglio il telefono a schermo spento: lo fa il controllore.
  void tieniSveglio(boolean on) {
    if (on && sveglio == null) {
      sveglio = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "robotb:guardia");
      sveglio.setReferenceCounted(false);
    }
    if (sveglio == null) return;
    if (on && !sveglio.isHeld()) sveglio.acquire();
    if (!on && sveglio.isHeld()) sveglio.release();
  }

  // ---------- giro col ponte ----------
  synchronized void girosubito() { programma(500); }
  synchronized void programma(long ms) {
    if (filoPonte.isShutdown()) return;
    if (prossimoPonte != null) prossimoPonte.cancel(false);
    prossimoPonte = filoPonte.schedule(this::giroPonte, ms, TimeUnit.MILLISECONDS);
  }

  void giroPonte() {
    boolean veloce = false;
    try {
      if (robot && !ponte.isEmpty() && !pin.isEmpty()) veloce = parla();
    } catch (Exception e) { Log.w(TAG, "ponte: " + e); }
    programma(veloce ? VELOCE_MS : LENTO_MS);
  }

  boolean parla() throws Exception {
    Sorveglia.Segni s = segni;
    long ora = SystemClock.elapsedRealtime();
    JSONObject corpo = new JSONObject();
    corpo.put("k", pin);
    corpo.put("cmd", "guardia");
    corpo.put("apk", versioneBrowser + " + controllore " + BuildConfig.VERSION_NAME);
    corpo.put("sdk", Build.VERSION.SDK_INT);
    corpo.put("modello", Build.MANUFACTURER + " " + Build.MODEL);
    corpo.put("dev", dev);
    corpo.put("foto_ok", Build.VERSION.SDK_INT >= 30);
    corpo.put("browser", !s.risponde ? "bloccato" : !s.aperto ? "chiuso" : s.lavora ? "lavora" : "libero");
    long g = regole.guastoDaMs(ora);
    corpo.put("agg", ((g > 0 ? "browser fermo da " + g / 60000 + " min. " : "") + (nota.isEmpty() ? "" : "Ultimo intervento: " + nota + ". ")
      + aggBrowser).replace('|', '/').trim());
    JSONArray mandati;
    synchronized (esiti) { mandati = new JSONArray(esiti.toString()); while (esiti.length() > 0) esiti.remove(0); }
    if (mandati.length() > 0) corpo.put("esiti", mandati);
    String foto = fotoPronta;
    fotoPronta = null;
    if (foto != null) corpo.put("foto", foto);
    if (ora - ultimaSalute >= SALUTE_MS) { ultimaSalute = ora; corpo.put("salute", salute()); }
    String mioDiario = diario.testo();
    if (!mioDiario.isEmpty()) corpo.put("diario", mioDiario);
    if (corpo.has("salute") || !mioDiario.isEmpty()) {
      String ip = mioIp();
      corpo.put("rete", new JSONObject().put("stato", String.valueOf(Ritorno.stato(ip, stampanteIp))).put("ip", ip).put("internet", rete()).put("da", diario.daQuando));
    }
    JSONObject r = posta(ponte, biscotti, corpo);
    if (r == null || !r.optBoolean("ok")) {
      synchronized (esiti) { for (int i = 0; i < mandati.length(); i++) esiti.put(mandati.get(i)); }  // esiti non arrivati: al giro dopo
      return false;
    }
    ponteOk = SystemClock.elapsedRealtime();
    apkAuto = r.optBoolean("apkAuto", true);
    leggiSpie(r.optJSONObject("spie"));
    JSONObject sal = r.optJSONObject("saluti");          // ROBOT-X prima della 0.5.19 non lo manda: niente manina
    JSONArray frasi = sal == null ? null : sal.optJSONArray("frasi");
    salutiFrasi = frasi == null ? new JSONArray() : frasi;
    salutiVoce = sal == null ? 0 : Math.max(0, Math.min(100, sal.optInt("voce", 0)));
    salutiForza = sal == null ? 0 : Math.max(0, Math.min(30, sal.optInt("forza", 0)));
    salutiTono = sal == null ? 100 : Math.max(50, Math.min(200, sal.optInt("tono", 100)));
    salutiVelocita = sal == null ? 100 : Math.max(50, Math.min(200, sal.optInt("velocita", 100)));
    JSONObject dove = r.optJSONObject("rete");
    if (dove != null) {   // ponte vecchio senza "rete": il diario resta qui e si rimanda
      if (!mioDiario.isEmpty()) { diario.mandate(mioDiario); prefs.edit().putString("diario", diario.testo()).apply(); }
      reteTorna = dove.optBoolean("torna", true);
      String ip = dove.optString("ip"), wf = dove.optString("wifi");
      if (!ip.isEmpty() && (!ip.equals(stampanteIp) || !wf.equals(stampanteWifi))) {
        stampanteIp = ip; stampanteWifi = wf;
        prefs.edit().putString("stIp", ip).putString("stWifi", wf).apply();
      }
    }
    JSONArray a = r.optJSONArray("azioni");
    boolean ce = a != null && a.length() > 0, vuoleFoto = r.optBoolean("foto", false);
    if (ce || vuoleFoto) schermoUsato = ponteOk;
    if (ce) azioneUsata = ponteOk;
    // 23/12/2026, prova simulata: tolto un avviso, Android ci mette un attimo ad accorgersene e il tocco partito subito si perdeva.
    h.post(() -> {
      boolean avviso = ce && velo != null;
      if (avviso) togliVelo();
      h.postDelayed(() -> {
        for (int i = 0; a != null && i < a.length(); i++) esegui(a.optJSONObject(i));
        if (vuoleFoto) foto();
      }, avviso ? 500 : 0);
    });
    return ce || vuoleFoto;
  }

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
    togliVelo();   // i tocchi a distanza vanno all'app, non all'avviso arancione
    String cmd = a.optString("cmd"), t = a.optString("testo");
    try {
      switch (cmd) {
        case "tocca": {
          String[] p = t.split(",");
          float x = Float.parseFloat(p[0].trim()), y = Float.parseFloat(p[1].trim());
          aSchermoAcceso(() -> tocca(x, y, x, y, 80, a), () -> esito(a, false, "lo schermo non si accende"));
          return;
        }
        case "scorri": {
          boolean giu = !"su".equals(t.trim());
          aSchermoAcceso(() -> tocca(0.5f, giu ? 0.75f : 0.3f, 0.5f, giu ? 0.3f : 0.75f, 350, a), () -> esito(a, false, "lo schermo non si accende"));
          return;
        }
        case "indietro": esito(a, performGlobalAction(GLOBAL_ACTION_BACK), "indietro"); return;
        case "home": esito(a, performGlobalAction(GLOBAL_ACTION_HOME), "home"); return;
        case "recenti": esito(a, performGlobalAction(GLOBAL_ACTION_RECENTS), "app recenti"); return;
        case "notifiche": esito(a, performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS), "tendina notifiche"); return;
        case "scrivi": esito(a, scrivi(t), "testo scritto"); return;
        case "sveglia": sveglia(); esito(a, true, "schermo acceso"); return;
        case "riavvia": filoSorveglia.execute(() -> riapri(a, false)); return;
        case "riavvia_app": filoSorveglia.execute(() -> riapri(a, true)); return;
        case "aggiorna_app": filoSorveglia.execute(() -> esito(a, chiediAlBrowser("aggiorna", null, 8000) != null, "controllo aggiornamento del robot browser")); return;
        case "aggiorna_controllore": filoSorveglia.execute(() -> esito(a, chiediAlBrowser("aggiorna_controllore", null, 8000) != null, "chiesto al robot browser di aggiornarmi")); return;
        case "installa_webcam": filoSorveglia.execute(() -> esito(a, chiediAlBrowser("installa_webcam", null, 8000) != null, "chiesto al robot browser di installare ROBOT WEBCAM")); return;
        case "saluta": saluta(t.trim().isEmpty() ? prossimaFrase() : t.trim(), a); return;
        case "webcam": webcam(a, t); return;
        case "riavvia_telefono": riavviaTelefono(a); return;
        case "lista_app": esito(a, true, listaApp()); return;
        case "disattiva_app": disattivaApp(a, t); return;
        default: esito(a, false, "comando del controllore sconosciuto: " + cmd);
      }
    } catch (Exception e) { esito(a, false, cmd + ": " + e.getMessage()); }
  }

  // 22/12/2026 (Daniel: guardare la lievitazione): accende ROBOT WEBCAM (webcam/, app a parte). testo = link di ORDINI-X | gettone della
  // visione. Prima gli ordini: se il robot browser sta lavorando si aspetta che finisca, al massimo 10 minuti (poi il gettone e scaduto).
  // La webcam sta davanti un attimo, poi torna il browser.
  volatile String webcamAttesa = "";
  void webcam(JSONObject a, String t) {
    int x = t.indexOf('|');
    if (x < 1) { esito(a, false, "webcam: manca il gettone"); return; }
    try { getPackageManager().getPackageInfo(WEBCAM, 0); }
    catch (Exception e) { esito(a, false, "ROBOT WEBCAM non e installata sul telefono"); return; }
    webcamAttesa = t;
    esito(a, true, segni.lavora ? "il robot sta lavorando: si accende appena finisce" : "si accende");
    long fino = SystemClock.elapsedRealtime() + 10 * 60000L;
    filoSorveglia.execute(() -> webcamPasso(t, fino));
  }
  void webcamPasso(String t, long fino) {
    if (!t.equals(webcamAttesa) || SystemClock.elapsedRealtime() > fino) return;   // ne e arrivata una piu nuova, o e tardi
    Sorveglia.Segni s = leggi();
    if (s.risponde && s.aperto && s.lavora) { filoSorveglia.schedule(() -> webcamPasso(t, fino), 3, TimeUnit.SECONDS); return; }
    webcamAttesa = "";
    int x = t.indexOf('|');
    h.post(() -> {
      sveglia();
      try {
        startActivity(new Intent().setComponent(new ComponentName(WEBCAM, WEBCAM + ".Accendi")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          .putExtra("url", t.substring(0, x)).putExtra("gettone", t.substring(x + 1)));
        if (robot) h.postDelayed(this::apriBrowser, 3000);
      } catch (Exception e) { Log.w(TAG, "webcam: " + e); }
    });
  }

  void riapri(JSONObject a, boolean aForza) {
    try {
      boolean ok = aForza ? freno() : chiediAlBrowser("chiudi", null, 5000) != null;
      Thread.sleep(4000);
      if (!aForza && leggi().aperto) { ok = freno(); Thread.sleep(3000); }   // non si e chiuso da solo: pagina bloccata
      apriBrowser();
      esito(a, ok, ok ? "browser riaperto" : "il browser non ha risposto, riaperto lo stesso");
    } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
  }

  // x, y = frazioni dello schermo intero (come la foto del robot B).
  void tocca(float x0, float y0, float x1, float y1, long ms, JSONObject a) {
    DisplayMetrics m = schermo();
    Path p = new Path();
    p.moveTo(x0 * m.widthPixels, y0 * m.heightPixels);
    if (x1 != x0 || y1 != y0) p.lineTo(x1 * m.widthPixels, y1 * m.heightPixels);
    GestureDescription g = new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, ms)).build();
    boolean ok = dispatchGesture(g, new GestureResultCallback() {
      @Override public void onCompleted(GestureDescription d) { esito(a, true, "fatto"); improntina(x1 * m.widthPixels, y1 * m.heightPixels); }
      @Override public void onCancelled(GestureDescription d) { esito(a, false, "tocco annullato da Android"); }
    }, h);
    if (!ok) esito(a, false, "tocco non partito");
  }

  // 23/12/2026 (Daniel: "un'improntina digitalina piccolina che tocca", per divertimento): appare per un attimo a tocco GIA fatto, cosi
  // non puo disturbarlo. Finestra di accessibilita che non prende ne tocchi ne scrittura.
  static final long IMPRONTA_MS = BuildConfig.DEBUG ? 6000 : 2000;   // nella prova resta di piu, per vederla
  static final long TOCCO_FOTO_MS = 8000;   // nelle foto (ROBOT, SCHERMO) si vede l'ultimo tocco, mio o del browser, se e di pochi secondi fa
  volatile long toccoOra = -TOCCO_FOTO_MS;  // elapsedRealtime dell'ultimo tocco del controllore
  volatile float toccoX, toccoY;
  android.widget.ImageView impronta;
  final Runnable viaImpronta = this::togliImpronta;
  void improntina(float x, float y) {
    toccoX = x; toccoY = y; toccoOra = SystemClock.elapsedRealtime();
    try {
      togliImpronta();
      android.widget.ImageView v = new android.widget.ImageView(this);
      v.setImageResource(R.drawable.impronta);
      WindowManager.LayoutParams p = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
          | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, android.graphics.PixelFormat.TRANSLUCENT);
      p.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
      if (Build.VERSION.SDK_INT >= 28) p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
      if (Build.VERSION.SDK_INT >= 30) p.setFitInsetsTypes(0);   // coordinate dello schermo intero, come i tocchi
      p.x = Math.round(x) - v.getDrawable().getIntrinsicWidth() / 2;
      p.y = Math.round(y) - v.getDrawable().getIntrinsicHeight() / 2;
      ((WindowManager) getSystemService(WINDOW_SERVICE)).addView(v, p);
      impronta = v;
      h.postDelayed(viaImpronta, IMPRONTA_MS);
      Log.i(TAG, "improntina");
    } catch (Exception e) { Log.w(TAG, "improntina: " + e); }
  }
  void togliImpronta() {
    h.removeCallbacks(viaImpronta);
    if (impronta == null) return;
    try { ((WindowManager) getSystemService(WINDOW_SERVICE)).removeViewImmediate(impronta); } catch (Exception e) { }
    impronta = null;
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
  void sveglia() { svegliaPer(8000); }
  @SuppressWarnings("deprecation")
  void svegliaPer(long ms) {
    try {
      if (schermoAcceso() && ms <= 8000) return;
      accendi(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ON_AFTER_RELEASE, "robotb:sveglia", ms);
    } catch (Exception e) { }
  }
  // 23/12/2026: unico punto che accende lo schermo. Sul Samsung vero, a schermo spento, il wake lock di questo servizio non lo accende
  // (foto nere alle 8:16 e 8:42), quello del robot browser si: lo si chiede anche a lui. ms 0 = finche non si rilascia.
  @SuppressWarnings("deprecation")
  PowerManager.WakeLock accendi(int tipo, String nome, long ms) {
    boolean spento = !schermoAcceso();
    boolean solo = BuildConfig.DEBUG && Log.isLoggable("ROBOTB_BUIO", Log.DEBUG);   // prova: come sul Samsung, il mio wake lock non accende
    PowerManager.WakeLock wl = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(tipo | (solo ? 0 : PowerManager.ACQUIRE_CAUSES_WAKEUP), nome);
    if (ms > 0) wl.acquire(ms); else wl.acquire();
    if (spento) filoDomande.execute(() -> {
      Bundle x = new Bundle();
      x.putLong("ms", ms > 0 ? ms : 10000);
      chiama(BROWSER + ".robot", "sveglia", x);
    });
    return wl;
  }
  // Lo schermo ci mette un attimo: si guarda ogni 100 ms, al massimo per 4 secondi.
  void aspettaAcceso(int volta, Runnable si, Runnable no) {
    if (schermoAcceso()) si.run();
    else if (volta >= 40) no.run();
    else h.postDelayed(() -> aspettaAcceso(volta + 1, si, no), 100);
  }
  // Prima lo schermo acceso, poi il lavoro (tocchi, foto, pagine): a schermo spento si perderebbe.
  void aSchermoAcceso(Runnable si, Runnable no) {
    if (schermoAcceso()) { si.run(); return; }
    sveglia();
    aspettaAcceso(0, () -> h.postDelayed(si, 600), no);
  }

  // ---------- foto dello schermo intero (Android 11+, nessuna finestra di consenso) ----------
  void foto() {
    if (Build.VERSION.SDK_INT < 30) return;
    long ora = SystemClock.uptimeMillis();
    if (ora - ultimaFoto < 2000) return;
    ultimaFoto = ora;
    aSchermoAcceso(this::scatta, this::scatta);
  }
  void segnaTocco(Bitmap b) {
    Bundle t = null;
    try { t = filoDomande.submit(() -> chiama(BROWSER + ".robot", "tocco", null)).get(700, TimeUnit.MILLISECONDS); } catch (Exception e) { }   // browser vecchio o bloccato
    long eta = SystemClock.elapsedRealtime() - toccoOra;
    float x = toccoX, y = toccoY;
    if (t != null && t.getLong("eta", Long.MAX_VALUE) < eta) { eta = t.getLong("eta"); x = t.getFloat("x"); y = t.getFloat("y"); }
    if (eta > TOCCO_FOTO_MS) return;
    try {
      android.graphics.drawable.Drawable d = getDrawable(R.drawable.impronta).mutate();
      int w = d.getIntrinsicWidth(), a = d.getIntrinsicHeight(), sx = Math.round(x) - w / 2, su = Math.round(y) - a / 2;
      d.setBounds(sx, su, sx + w, su + a);
      d.setAlpha(170);
      d.draw(new android.graphics.Canvas(b));
    } catch (Exception e) { Log.w(TAG, "tocco nella foto: " + e); }
  }
  void scatta() {
    try {
      takeScreenshot(Display.DEFAULT_DISPLAY, filoDomande, new TakeScreenshotCallback() {
        @Override public void onSuccess(ScreenshotResult s) {
          try {
            Bitmap hw = Bitmap.wrapHardwareBuffer(s.getHardwareBuffer(), s.getColorSpace());
            if (hw == null) return;
            Bitmap b = hw.copy(Bitmap.Config.ARGB_8888, true);
            hw.recycle();
            s.getHardwareBuffer().close();
            segnaTocco(b);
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
    "com.dz.install.dz_app", "com.dz.robotb", WEBCAM, "com.google.android.webview", "com.google.android.gms", "com.android.vending",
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
    if (i >= pk.size()) { apriBrowser(); esito(a, true, sb.toString()); girosubito(); return; }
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

  // Riavvio del telefono. 23/12/2026: sul Samsung vero il menu di spegnimento si apriva ma "Riavvia" non veniva premuto (premiTesto, 2 volte
  // su 2). Ora si tocca lo schermo, come nella prova a mano del 18/12 che ha funzionato. Primo giro: dove si legge la scritta, due volte
  // (Samsung chiede conferma). Se il telefono e ancora acceso, secondo giro nei due punti di quella prova, dalla schermata iniziale: se il
  // menu non si apre il tocco non finisce su una pagina di Pienissimo.
  static final String[] RIAVVIA = {"Riavvia", "Riavvio", "Restart"};
  static final float[][] RIAVVIA_SAMSUNG = {{0.719f, 0.315f}, {0.5f, 0.438f}};   // Galaxy A13, schermo in piedi
  volatile long riavvioFino = 0;                         // elapsedRealtime: fino ad allora niente avvisi davanti al menu
  void riavviaTelefono(JSONObject a) {
    if (SystemClock.elapsedRealtime() < riavvioFino) { if (a != null) esito(a, false, "riavvio gia in corso"); return; }
    segnaRiavvio();
    riavvioFino = SystemClock.elapsedRealtime() + 45000;
    togliVelo();
    svegliaPer(45000);
    if (a != null) esito(a, true, "riavvio del telefono: parte fra 6 secondi");
    girosubito();
    Runnable via = () -> menuRiavvio(false);
    h.postDelayed(() -> aSchermoAcceso(via, via), 6000);
  }
  void menuRiavvio(boolean aPosizione) {
    togliVelo();
    if (!performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)) { riavvioFallito("il menu di spegnimento non si apre"); return; }
    h.postDelayed(() -> {
      boolean uno = premiRiavvia(aPosizione, 0);
      h.postDelayed(() -> {
        boolean due = premiRiavvia(aPosizione, 1);
        h.postDelayed(() -> {                            // ancora qui: non si e riavviato
          performGlobalAction(GLOBAL_ACTION_BACK);
          DisplayMetrics m = schermo();
          if (aPosizione) riavvioFallito("toccato a posizione, non e partito");
          else if (!"samsung".equalsIgnoreCase(Build.MANUFACTURER) || m.widthPixels > m.heightPixels) riavvioFallito(uno || due ? "scritta toccata, non e partito" : "scritta non trovata");
          else {
            Log.w(TAG, "riavvio: scritta " + (uno ? "toccata" : "non trovata") + ", provo a posizione");
            performGlobalAction(GLOBAL_ACTION_HOME);
            h.postDelayed(() -> menuRiavvio(true), 2000);
          }
        }, 6000);
      }, 2500);
    }, 2000);
  }
  boolean premiRiavvia(boolean aPosizione, int passo) {
    DisplayMetrics m = schermo();
    float x, y;
    if (aPosizione) { x = RIAVVIA_SAMSUNG[passo][0] * m.widthPixels; y = RIAVVIA_SAMSUNG[passo][1] * m.heightPixels; }
    else {
      android.graphics.Rect q = scrittaRiavvia();
      if (q == null) return false;
      x = q.exactCenterX(); y = q.exactCenterY();
    }
    Path p = new Path();
    p.moveTo(x, y);
    Log.i(TAG, "riavvio: tocco " + Math.round(x) + "," + Math.round(y) + (aPosizione ? " a posizione" : " sulla scritta"));
    return dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, 80)).build(), null, null);
  }
  // Dove sta "Riavvia" nel menu, null se non si legge. Mai nella pagina del browser, che potrebbe avere la stessa parola.
  android.graphics.Rect scrittaRiavvia() {
    java.util.ArrayList<AccessibilityNodeInfo> radici = new java.util.ArrayList<>();
    try { for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) { AccessibilityNodeInfo r = w.getRoot(); if (r != null) radici.add(r); } } catch (Exception e) { }
    AccessibilityNodeInfo ra = getRootInActiveWindow(); if (ra != null) radici.add(ra);
    for (AccessibilityNodeInfo r : radici) {
      if (r.getPackageName() != null && BROWSER.contentEquals(r.getPackageName())) continue;
      for (String t : RIAVVIA) for (AccessibilityNodeInfo n : r.findAccessibilityNodeInfosByText(t)) {
        if (n == null) continue;
        CharSequence x = n.getText() != null ? n.getText() : n.getContentDescription();
        if (x == null || !x.toString().trim().equalsIgnoreCase(t)) continue;
        android.graphics.Rect q = new android.graphics.Rect();
        n.getBoundsInScreen(q);
        if (!q.isEmpty()) return q;
      }
    }
    return null;
  }
  void riavvioFallito(String perche) {
    riavvioFino = 0;
    nota = "riavvio del telefono NON riuscito: " + perche + " " + new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ITALY).format(new java.util.Date());
    Log.w(TAG, nota);
    if (robot) apriBrowser();
    girosubito();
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

  void segnaRiavvio() {
    long x = System.currentTimeMillis();
    regole.riavvioTelefono = x;
    prefs.edit().putLong("riavvio", x).commit();
  }

  // ---------- conferma degli aggiornamenti (solo nell'installatore di Android, solo nei 2 minuti dopo averli chiesti) ----------
  @Override
  public void onAccessibilityEvent(AccessibilityEvent e) {
    if (e == null || SystemClock.elapsedRealtime() > premiFino) return;
    CharSequence pk = e.getPackageName();
    if (pk != null && pk.toString().contains("packageinstaller")) premiInstalla();
  }
  void premiInstalla() {
    AccessibilityNodeInfo r = getRootInActiveWindow();
    if (r == null || r.getPackageName() == null || !r.getPackageName().toString().contains("packageinstaller")) return;
    if (premiTesto(new String[] {"Aggiorna", "Installa", "Update", "Install"})) Log.i(TAG, "conferma dell'installazione premuta");
  }
}
