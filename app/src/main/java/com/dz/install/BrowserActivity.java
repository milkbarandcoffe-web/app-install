// MAGICBROWSER-X dentro APPINSTALL-X - idea e sviluppo by Daniel Zavan
// Si apre dalla pagina dell'app MAGICBROWSER-X (messaggio dz-browser:PIN|LINK_EXEC): link del ponte e PIN arrivano da li, niente impostazioni a mano.
// Browser dove Daniel e Claude navigano insieme. Con CONDIVIDI acceso: a ogni pagina (e ogni 3 s se cambia) manda al ponte GAS
// lo stato letto da pagina.js (ABX.leggi) + foto della pagina (niente foto se il focus e su una password); ogni 2 s chiede i comandi
// che Claude ha scritto nel foglio e li esegue in ordine (ABX.esegui; goto, back, wait, shot in Java), poi manda l'esito e lo stato nuovo.
// STOP: annulla i comandi in coda (anche nel foglio) e spegne la condivisione.
// Regole: le password le scrive Daniel (pagina.js rifiuta type sulle password); il PIN resta solo nel telefono.
// 06/12/2026 (richiesta utente: "deve funzionare bene per qualsiasi cosa"): comandi a blocchi. Tutti i comandi arrivati si eseguono di fila,
// dopo ognuno si aspetta da soli che la pagina sia pronta (caricata e ferma da 0,5 s, max 6 s; 15 s se carica una pagina nuova), niente stato
// e foto in mezzo: un solo stato con foto e riepilogo a fine blocco. Se un comando va in errore, i successivi del blocco si saltano (esito "saltato").
// Due linee di rete: comandi/esiti e stato/foto, cosi la foto non ferma i comandi. Comandi presi e non eseguiti (condivisione spenta,
// browser chiuso) si chiudono con esito "annullato" invece di restare IN CORSO. Nuovo comando attendi: TESTO = testo da aspettare, N = secondi (max 60).
// 06/12/2026 (richiesta utente: funzionare anche con il browser in secondo piano): modalita chiuso. Con CONDIVIDI acceso parte AbxServizio
// (servizio in primo piano con notifica STOP/APRI): Android non congela APPINSTALL-X e la pagina resta "importante" anche se non si vede.
// Stesso motore aperto o chiuso, si passa da uno all'altro da soli. La foto da chiuso puo mancare (lo stato parte lo stesso).
// 07/12/2026 (richiesta utente: velo trasparente per guidare Daniel): comandi scrivi, indica, chat in pagina.js 0.7; qui ruota
// (TESTO orizzontale | verticale | auto) e abx://chat (tasto del velo) che apre l'app di Claude (o claude.ai se l'app non c'e).
// 07/12/2026 (richiesta utente: "vedo sempre solo una piccola parte delle pagine"): tasti − e + nella barra in alto = scala della pagina
// (CSS zoom 30-200%, ricordata e rimessa a ogni pagina); comando zoom (TESTO = percentuale, + o -).
// 11/12/2026 (richiesta utente: telefono vecchio dedicato agli ordini, sempre in carica a schermo spento): modalita ROBOT, accesa dalla
// pagina dell'app ROBOT-X (dz-browser:PIN|link|robot). CONDIVIDI si accende da solo, tasto ⚙ con la configurazione del telefono
// (batteria senza limiti, permesso di riaprirsi dopo un riavvio, notifiche, AnyDesk per vederlo da lontano), stato al ponte ogni 5 minuti
// anche se la pagina non cambia (battito: STATO!A2 = ultimo segno di vita), riapertura da sola dopo riavvio o aggiornamento (AvvioRobot).
// 04/12/2026 (richiesta utente): prima versione, portata dall'APK di prova autobrowser-x dentro APPINSTALL-X (regola: parte Android sempre in APPINSTALL-X).
package com.dz.install;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class BrowserActivity extends Activity {
  static volatile BrowserActivity attiva; // per lo STOP della notifica (AbxServizio)
  static final int SFONDO = 0xFF0E1A2B, AZZURRO = 0xFF4FC3F7, ROSSO = 0xFFD32F2F, GRIGIO = 0xFF37474F;
  // Zoom con due dita anche sui siti che lo bloccano (meta viewport con user-scalable=no o maximum-scale=1).
  static final String ZOOM = "(function(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';(document.head||document.documentElement).appendChild(m);}"
    + "m.content='width=device-width,initial-scale=1,minimum-scale=0.25,maximum-scale=5,user-scalable=yes';})()";
  static final long CONTROLLO_MS = 3000, COMANDI_MS = 1500, COMANDI_LENTO_MS = 5000, LENTO_DOPO_MS = 60000;

  final Handler h = new Handler(Looper.getMainLooper());
  final ExecutorService rete = Executors.newSingleThreadExecutor(), reteStato = Executors.newSingleThreadExecutor();
  final ArrayDeque<JSONObject> coda = new ArrayDeque<>();
  SharedPreferences prefs;
  WebView web;
  EditText indirizzo;
  Button bCondividi, bStop, bDesktop;
  TextView sopra;
  String pagina = "";
  volatile boolean condividi = false; // letto anche da RobotStato (ROBOT CONTROLLORE)
  boolean chiedo = false, statoDaMandare = false, carica = false;
  volatile boolean eseguo = false; // letto anche dal filo di Aggiornamento (robot B)
  JSONObject corrente = null;
  long ultimoPasso = 0; // 17/12/2026: ultimo segno di avanzamento dei comandi (guardia contro il robot appeso)
  // Velocita (07/12/2026, richiesta utente): pausa [min, max] in secondi tra un comando e l'altro, scelta nella pagina dell'app
  // (🐇 0, 🐢 1-2,5, 🐌 3-5); arriva con i comandi. Ponte vecchio senza "pausa" = nessuna pausa, come prima.
  double pausaMin = 0, pausaMax = 0;
  final StringBuilder riepilogo = new StringBuilder();
  long ultimoControllo = 0, ultimiComandi = 0, ultimoComando = 0, ultimoBattito = 0;
  static final long BATTITO_MS = 5 * 60 * 1000L;
  static final String ANYDESK = "com.anydesk.anydeskandroid";
  String ultimaImpronta = "";

  // ---------- interfaccia ----------
  @SuppressLint("SetJavaScriptEnabled")
  @Override
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    prefs = getSharedPreferences("abx", MODE_PRIVATE);
    pagina = leggiAsset("abx-pagina.js");
    String salvata = leggiFile("abx-pagina-ponte.js");
    if (versione(salvata) > versione(pagina)) pagina = salvata;
    h.postDelayed(aggiornaPagina, 5000);
    attiva = this;
    vivoGiro = vivoPagina = vivoPonte = SystemClock.elapsedRealtime();
    Intent in = getIntent();
    if (in != null && in.getStringExtra("ponte") != null) prefs.edit().putString("ponte", in.getStringExtra("ponte")).putString("pin", in.getStringExtra("pin"))
      .putBoolean("robot", in.getBooleanExtra("robot", false)).apply();

    LinearLayout tutto = new LinearLayout(this);
    tutto.setOrientation(LinearLayout.VERTICAL);
    tutto.setBackgroundColor(SFONDO);

    LinearLayout su = riga();
    su.addView(tasto("◀", v -> { if (web.canGoBack()) web.goBack(); }), new LinearLayout.LayoutParams(dp(44), dp(44)));
    su.addView(tasto("▶", v -> { if (web.canGoForward()) web.goForward(); }), new LinearLayout.LayoutParams(dp(44), dp(44)));
    su.addView(tasto("⟳", v -> web.reload()), new LinearLayout.LayoutParams(dp(44), dp(44)));
    su.addView(tasto("−", v -> scala(-1, true)), new LinearLayout.LayoutParams(dp(40), dp(44)));
    su.addView(tasto("+", v -> scala(1, true)), new LinearLayout.LayoutParams(dp(40), dp(44)));
    indirizzo = new EditText(this);
    indirizzo.setSingleLine(true);
    indirizzo.setTextSize(14);
    indirizzo.setTextColor(Color.WHITE);
    indirizzo.setHintTextColor(0xFF90A4AE);
    indirizzo.setHint("indirizzo o ricerca");
    indirizzo.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
    indirizzo.setImeOptions(EditorInfo.IME_ACTION_GO);
    indirizzo.setSelectAllOnFocus(true);
    indirizzo.setOnEditorActionListener((v, id, ev) -> {
      if (id == EditorInfo.IME_ACTION_GO || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) { vai(indirizzo.getText().toString()); return true; }
      return false;
    });
    su.addView(indirizzo, new LinearLayout.LayoutParams(0, dp(44), 1));
    su.addView(tasto("✕", v -> finish()), new LinearLayout.LayoutParams(dp(44), dp(44)));
    tutto.addView(su);

    FrameLayout mezzo = new FrameLayout(this);
    web = new WebView(this);
    // Modalita chiuso: la pagina non viene declassata quando il browser non si vede (Android 8+).
    if (Build.VERSION.SDK_INT >= 26) web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setLoadWithOverviewMode(true);
    s.setUseWideViewPort(true);
    s.setSupportMultipleWindows(false);
    s.setSupportZoom(true); // due dita per allargare o rimpicciolire (Daniel 04/12: la pagina non si vedeva tutta)
    s.setBuiltInZoomControls(true);
    s.setDisplayZoomControls(false);
    uaTelefono = s.getUserAgentString();
    if (prefs.getBoolean("desktop", false)) s.setUserAgentString(uaDesktop());
    CookieManager.getInstance().setAcceptCookie(true);
    CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
    web.setWebChromeClient(new WebChromeClient());
    web.setWebViewClient(new WebViewClient() {
      @Override
      public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
        String sc = r.getUrl().getScheme();
        if ("abx".equals(sc)) { if ("chat".equals(r.getUrl().getHost())) apriChat(); return true; }
        return !("http".equals(sc) || "https".equals(sc)); // altri schemi (intent:, tel:, ...) non si aprono
      }
      @Override
      public void onPageStarted(WebView v, String u, Bitmap f) { carica = true; caricaDal = 0; if (!indirizzo.hasFocus()) indirizzo.setText(u); }
      @Override
      public void onPageFinished(WebView v, String u) {
        carica = false;
        if (!indirizzo.hasFocus()) indirizzo.setText(u);
        prefs.edit().putString("ultima", u).apply();
        CookieManager.getInstance().flush();
        v.evaluateJavascript(pagina, null);
        v.evaluateJavascript(ZOOM, null);
        if (prefs.getBoolean("desktop", false)) v.evaluateJavascript(VISTA_PC, null);
        scala(0, false);
        statoDaMandare = true;
      }
    });
    mezzo.addView(web, new FrameLayout.LayoutParams(-1, -1));
    dito = new android.widget.ImageView(this);
    dito.setImageResource(R.drawable.impronta);
    dito.setVisibility(View.GONE);
    mezzo.addView(dito, new FrameLayout.LayoutParams(-2, -2));
    sopra = new TextView(this);
    sopra.setBackgroundColor(0xE0000000);
    sopra.setTextColor(AZZURRO);
    sopra.setTextSize(14);
    sopra.setTypeface(Typeface.DEFAULT_BOLD);
    sopra.setPadding(dp(12), dp(8), dp(12), dp(8));
    sopra.setVisibility(View.GONE);
    mezzo.addView(sopra, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
    tutto.addView(mezzo, new LinearLayout.LayoutParams(-1, 0, 1));

    LinearLayout giu = riga();
    bCondividi = tasto("", v -> condividi(!condividi));
    giu.addView(bCondividi, new LinearLayout.LayoutParams(0, dp(48), 1));
    bCondividi.setTextSize(12);
    bDesktop = tasto("", v -> desktop(!prefs.getBoolean("desktop", false), true));
    bDesktop.setTextSize(12);
    giu.addView(bDesktop, new LinearLayout.LayoutParams(dp(64), dp(48)));
    segnaDesktop();
    if (robot()) {
      schermo();
      Button bRobot = tasto("⚙", v -> pannelloRobot());
      bRobot.setTextSize(18);
      giu.addView(bRobot, new LinearLayout.LayoutParams(dp(48), dp(48)));
    } else {
      Button bChiave = tasto("🔑", v -> impostaRientro()); // rientro da solo nel backoffice Pienissimo anche qui (14/12/2026)
      bChiave.setTextSize(18);
      giu.addView(bChiave, new LinearLayout.LayoutParams(dp(48), dp(48)));
    }
    bStop = tasto("STOP", v -> stop());
    bStop.setBackgroundColor(ROSSO);
    giu.addView(bStop, new LinearLayout.LayoutParams(dp(96), dp(48)));
    tutto.addView(giu);

    setContentView(tutto);
    tutto.setOnApplyWindowInsetsListener(this::bordi); // barre del telefono (sopra e sotto) fuori dalla pagina, come in MainActivity
    condividi(false);
    web.loadUrl(prefs.getString("ultima", "https://www.google.com"));
    h.post(giro);
    indietroTelefono();
    if (robot()) h.postDelayed(this::avviaRobot, 1500);
  }

  // ---------- modalita ROBOT ----------
  boolean robot() { return prefs.getBoolean("robot", false); }
  static String idTelefono(android.content.Context c) {
    try { String a = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID); return a == null ? "" : a; } catch (Exception e) { return ""; }
  }

  // All'apertura: CONDIVIDI acceso da solo; la prima volta (o se manca qualcosa) la configurazione del telefono.
  void avviaRobot() {
    if (!robot()) return;
    if (!condividi) condividi(true);
    if (!robotPronto()) pannelloRobot();
  }

  boolean batteriaLibera() {
    if (Build.VERSION.SDK_INT < 23) return true;
    try { return ((PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName()); } catch (Exception e) { return false; }
  }
  boolean puoRiaprirsi() { return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this); }
  boolean notificheOk() {
    return Build.VERSION.SDK_INT < 33 || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED;
  }
  boolean anydesk() {
    try { getPackageManager().getPackageInfo(ANYDESK, 0); return true; } catch (Exception e) { return false; }
  }
  boolean robotPronto() { return batteriaLibera() && puoRiaprirsi() && notificheOk(); }

  // Tasto ⚙: ogni riga dice se e a posto; toccandola si apre l'impostazione giusta di Android (Daniel preme solo Consenti / attiva).
  @SuppressLint("BatteryLife")
  void pannelloRobot() {
    String[] voci = {
      (batteriaLibera() ? "✓ Batteria: senza limiti" : "✗ Batteria: tocca e premi Consenti"),
      (puoRiaprirsi() ? "✓ Si riapre da solo dopo un riavvio" : "✗ Riapertura da sola: tocca e attiva APPINSTALL-X"),
      (notificheOk() ? "✓ Notifica del robot" : "✗ Notifiche: tocca e premi Consenti"),
      (anydesk() ? "✓ AnyDesk installato (tocca per aprirlo)" : "✗ AnyDesk: tocca per installarlo dal Play Store"),
      (prefs.getBoolean("schermo", true) ? "✓ Schermo sempre acceso, luce al minimo (tocca per spegnere)" : "○ Schermo sempre acceso, luce al minimo (tocca per accendere)"),
      (Rientro.impostato(prefs) ? (rientroFermo ? "✗ Rientro backoffice FERMO (2 tentativi falliti): tocca per correggere" : "✓ Rientro da solo nel backoffice (tocca per cambiare)")
        : "✗ Rientro da solo nel backoffice: tocca e scrivi utente e password"),
      "♪ Suono allarme: " + nomeSuono() + " (tocca per cambiare)",
      // 17/12/2026: robot B (Guardiano.java), da accendere una volta in Accessibilita
      (Guardiano.passivo() ? "✓ Robot controllore acceso (app separata)" : Guardiano.attivo != null ? "✓ Robot B acceso (foto e tocchi anche col browser bloccato)" : "✗ Robot B spento: tocca, poi APPINSTALL-X ROBOT B > attiva"),
      "Esci dalla modalita robot"
    };
    new AlertDialog.Builder(this)
      .setTitle("ROBOT-X - telefono per gli ordini")
      .setMessage(null)
      .setItems(voci, (d, i) -> {
        try {
          if (i == 0 && Build.VERSION.SDK_INT >= 23)
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
          else if (i == 1 && Build.VERSION.SDK_INT >= 23)
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
          else if (i == 2 && Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 7);
          else if (i == 3) {
            Intent a = getPackageManager().getLaunchIntentForPackage(ANYDESK);
            if (a != null) startActivity(a);
            else {
              try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + ANYDESK))); }
              catch (Exception e) { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + ANYDESK))); }
            }
          } else if (i == 4) { prefs.edit().putBoolean("schermo", !prefs.getBoolean("schermo", true)).apply(); schermo(); pannelloRobot(); }
          else if (i == 5) impostaRientro();
          else if (i == 6) scegliSuono();
          else if (i == 7) startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
          else if (i == 8) esciRobot();
        } catch (Exception e) { avviso("Non riesco ad aprire questa impostazione: " + e.getMessage()); }
      })
      .setNegativeButton("Chiudi", null)
      .show();
  }

  // 12/12/2026 (richiesta utente, opzione nel tasto ⚙): a schermo spento le foto arrivano grigie (dal 11/12 22:04).
  // Opzione 1 (sempre attiva): foto col disegno della WebView se quella dello schermo e tutta di un colore (vedi foto()).
  // Opzione 2 (da ⚙): schermo sempre acceso con luce al minimo, anche sopra il blocco schermo.
  // 12/12/2026 sera (richiesta utente: "che riaccenda lo schermo quando si spegne"): accesa di base nel robot, e se lo schermo
  // si spegne lo stesso (tasto, tempo del telefono) l'app lo riaccende subito con un wake lock che sveglia lo schermo.
  final android.content.BroadcastReceiver svegliaSchermo = new android.content.BroadcastReceiver() {
    @Override public void onReceive(android.content.Context c, Intent i) {
      if (!robot() || !prefs.getBoolean("schermo", true)) return;
      h.postDelayed(() -> {
        try {
          PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
          @SuppressWarnings("deprecation")
          PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "dzinstall:sveglia");
          wl.acquire(5000);
          schermo();
        } catch (Exception e) { }
      }, 1500);
    }
  };
  boolean svegliaAttiva = false;
  void svegliaAccendi() {
    if (svegliaAttiva) return;
    android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
    if (Build.VERSION.SDK_INT >= 33) registerReceiver(svegliaSchermo, f, android.content.Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(svegliaSchermo, f);
    svegliaAttiva = true;
  }
  void schermo() {
    svegliaAccendi();
    boolean on = robot() && prefs.getBoolean("schermo", true);
    if (on) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    luce();
    if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(on); setTurnScreenOn(on); }
  }
  // 22/12/2026 (Daniel: schermo al minimo quando e acceso, "quando c'e l'avviso arancione o allarmi puo anche aumentare la luminosita"):
  // piena luce solo col velo rosso o arancio davanti; poi torna quella del telefono (tenuta al minimo) o quella dello schermo sempre acceso.
  void luce() {
    android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
    lp.screenBrightness = allarmeSuona ? android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
      : robot() && prefs.getBoolean("schermo", true) ? 0.01f : android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
    getWindow().setAttributes(lp);
  }

  // ---------- allarme (16/12/2026, richiesta Daniel) ----------
  // Suona sul canale SVEGLIA (USAGE_ALARM, volume sveglia al massimo): suona anche col telefono in silenzioso.
  // Automatico (si puo spegnere con "allarme auto-no"): il robot non riesce a parlare col ponte da 10 minuti (rete, login Google,
  // ponte fermo), oppure il ponte manda "allarme" nella risposta ai comandi (errori ripetuti, ROBOT-X 0.4.7).
  // Si spegne: toccando lo schermo rosso, col comando "allarme spento", o da solo quando il ponte torna a rispondere
  // (solo se era partito perche il ponte non rispondeva).
  static final long ALLARME_SENZA_PONTE_MS = 10 * 60 * 1000L;
  long ultimoPonteOk = SystemClock.uptimeMillis();
  boolean allarmeSuona = false, allarmeDaPonte = false, allarmeZittito = false;
  android.media.Ringtone suono;
  TextView velo;
  void pontoOk() {
    ultimoPonteOk = SystemClock.uptimeMillis();
    vivoPonte = SystemClock.elapsedRealtime();
    allarmeZittito = false;
    if (allarmeSuona && allarmeDaPonte) allarme(false, "", false);
  }
  void controllaAllarme() {
    if (!robot() || !condividi || allarmeSuona || allarmeZittito || !prefs.getBoolean("allarmeAuto", true)) return;
    if (SystemClock.uptimeMillis() - ultimoPonteOk > ALLARME_SENZA_PONTE_MS) {
      allarme(true, "Il robot non parla col ponte da 10 minuti (rete o accesso Google).", false);
      allarmeDaPonte = true;
    }
  }
  void allarme(boolean on, String perche, boolean aMano) {
    if (on) {
      allarmeDaPonte = false;
      if (velo == null) {
        velo = new TextView(this);
        velo.setBackgroundColor(0xEED50000);
        velo.setTextColor(Color.WHITE);
        velo.setTextSize(26);
        velo.setTypeface(Typeface.DEFAULT_BOLD);
        velo.setGravity(Gravity.CENTER);
        velo.setPadding(40, 40, 40, 40);
        velo.setOnClickListener(v -> { allarmeZittito = true; allarme(false, "", true); });
        addContentView(velo, new FrameLayout.LayoutParams(-1, -1));
      }
      velo.setText("ALLARME ROBOT\n\n" + perche + "\n\nTocca per spegnere");
      velo.setBackgroundColor(0xEED50000);
      velo.clearAnimation();
      velo.setVisibility(View.VISIBLE);
      velo.bringToFront();
      if (!allarmeSuona) {
        try {
          android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
          am.setStreamVolume(android.media.AudioManager.STREAM_ALARM, am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM), 0);
        } catch (Exception e) { }
        try {
          Uri u = suonoAllarme();
          if (u == null) u = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE);
          suono = android.media.RingtoneManager.getRingtone(this, u);
          if (suono != null) {
            suono.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            if (Build.VERSION.SDK_INT >= 28) suono.setLooping(true);
            suono.play();
          }
        } catch (Exception e) { }
        try {
          PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
          @SuppressWarnings("deprecation")
          PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "dzinstall:allarme");
          wl.acquire(10000);
        } catch (Exception e) { }
      }
      allarmeSuona = true;
      luce();
    } else {
      try { if (suono != null) suono.stop(); } catch (Exception e) { }
      suono = null;
      if (velo != null) { velo.clearAnimation(); velo.setVisibility(View.GONE); }
      allarmeSuona = false;
      allarmeDaPonte = false;
      luce();
    }
  }
  // 16/12/2026 (Daniel: "aggiungi anche suono allarme"): suono scelto dal tasto ⚙ (selettore suoni di Android), salvato in prefs.
  static final int SCELTA_SUONO = 71;
  Uri suonoAllarme() {
    String x = prefs.getString("suonoAllarme", "");
    if (!x.isEmpty()) return Uri.parse(x);
    Uri u = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM);
    return u != null ? u : android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE);
  }
  String nomeSuono() {
    try {
      android.media.Ringtone r = android.media.RingtoneManager.getRingtone(this, suonoAllarme());
      return r != null ? r.getTitle(this) : "predefinito";
    } catch (Exception e) { return "predefinito"; }
  }
  void scegliSuono() {
    Intent i = new Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER);
    i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_ALARM | android.media.RingtoneManager.TYPE_RINGTONE);
    i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, "Suono allarme del robot");
    i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
    i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
    i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, suonoAllarme());
    startActivityForResult(i, SCELTA_SUONO);
  }
  @Override
  protected void onActivityResult(int req, int res, Intent data) {
    super.onActivityResult(req, res, data);
    if (req != SCELTA_SUONO || res != RESULT_OK || data == null) return;
    Uri u = data.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
    prefs.edit().putString("suonoAllarme", u == null ? "" : u.toString()).apply();
    avviso("Suono allarme: " + nomeSuono());
    pannelloRobot();
  }

  String volume(boolean audio) {
    android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
    int[] canali = {android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.STREAM_NOTIFICATION, android.media.AudioManager.STREAM_RING};
    StringBuilder no = new StringBuilder();
    for (int k : canali) {
      try { am.setStreamVolume(k, audio ? Math.max(1, am.getStreamMaxVolume(k) * 6 / 10) : 0, 0); }
      catch (Exception e) { no.append(k == android.media.AudioManager.STREAM_RING ? " suoneria" : k == android.media.AudioManager.STREAM_NOTIFICATION ? " notifiche" : " multimedia"); }
    }
    return (audio ? "audio acceso" : "muto") + (no.length() > 0 ? " (non cambiati:" + no + ", serve il permesso Non disturbare)" : "");
  }

  // ---------- server di stampa (14/12/2026, richiesta utente: "il robot deve fare da server di stampa al posto del PC") ----------
  // Solo nel robot: ogni 10 s chiede al ponte le comande della Preconti Bar (PRINT-X, via ROBOT-X 0.3.5 cmd "stampe"), le manda
  // alla stampante in rete (Stampa.java) e rimanda l'esito (cmd "stampa_esito"). Ponte vecchio senza "stampe" = si riprova fra 30 min.
  final ExecutorService stampaPonte = Executors.newSingleThreadExecutor(), stampaRete = Executors.newSingleThreadExecutor();
  long ultimeStampe = 0, stampeDopo = 0;
  boolean stampando = false;

  void giroStampe() {
    if (!robot() || stampando) return;
    long ora = SystemClock.uptimeMillis();
    if (ora - ultimeStampe < 10000 || ora < stampeDopo) return;
    ultimeStampe = ora;
    stampando = true;
    manda(new JSONObject(), "stampe", r -> {
      JSONArray a = r != null && r.optBoolean("ok") ? r.optJSONArray("jobs") : null;
      if (r != null && !r.optBoolean("ok")) {
        String m = r.optString("msg");
        if (m.contains("non previsto")) stampeDopo = SystemClock.uptimeMillis() + 30 * 60 * 1000L;
        else segnale("stampe: " + m, false);
      }
      if (a == null || a.length() == 0) { stampando = false; return; }
      if (stampaRete.isShutdown()) { stampando = false; return; }
      stampaRete.execute(() -> {
        int fatte = 0;
        String ultimoErrore = "";
        for (int i = 0; i < a.length(); i++) {
          JSONObject j = a.optJSONObject(i);
          if (j == null) continue;
          boolean ok;
          String msg = "";
          // 23/12/2026: esito perso per strada (rete caduta) = PRINT-X la rimanda; gia uscita, si risponde solo "fatta". Mai due biglietti uguali.
          String chi = j.optString("id"), uscite = prefs.getString("stampate", "");
          boolean gia = !chi.isEmpty() && uscite.contains("," + chi + ",");
          try {
            if (!gia) {
              Stampa.comanda(j);
              fatte++;
              String x = (uscite.isEmpty() ? "," : uscite) + chi + ",";
              if (x.length() > 4000) x = x.substring(x.indexOf(',', x.length() - 3500));
              prefs.edit().putString("stampate", x).commit();
            }
            ok = true;
          } catch (Exception e) { ok = false; msg = String.valueOf(e.getMessage()); ultimoErrore = msg; }
          try {
            JSONObject es = new JSONObject();
            es.put("id", j.optString("id"));
            es.put("ok", ok);
            es.put("msg", gia ? "gia stampata dal robot" : ok ? "stampata dal robot" : msg);
            manda(es, "stampa_esito", null, stampaPonte);
          } catch (Exception e) { }
        }
        final int n = fatte; final String err = ultimoErrore;
        h.post(() -> {
          stampando = false;
          if (!err.isEmpty()) { segnale("stampa NON riuscita: " + err, false); erroreVisibile("Stampa non riuscita: " + err); }
          else segnale(n + (n == 1 ? " comanda stampata" : " comande stampate"), true);
        });
      });
    }, stampaPonte);
  }

  // ---------- rientro da solo nel backoffice (14/12/2026, vedi Rientro.java) ----------
  long suLoginDa = 0, rientroInviato = 0, ultimoConferma = 0;
  int rientroFalliti = 0;
  boolean rientroFermo = false, rientroAvvisato = false;

  // Dal giro (ogni 500 ms), solo quando non ci sono comandi in corso. Robot sempre; telefono di Daniel (14/12, richiesta utente)
  // solo se ha scritto utente e password col tasto 🔑, anche con CONDIVIDI spento.
  void controllaRientro() {
    if (!(robot() || Rientro.impostato(prefs)) || eseguo || corrente != null || !coda.isEmpty() || caricaVera()) return;
    String u = web.getUrl();
    long ora = SystemClock.uptimeMillis();
    if (u == null || !Rientro.pagina(u)) {
      suLoginDa = 0;
      rientroAvvisato = false;
      if (rientroInviato > 0 || rientroFermo || rientroFalliti > 0) {
        boolean mio = rientroInviato > 0;
        rientroInviato = 0; rientroFalliti = 0; rientroFermo = false;
        if (mio) { segnale("rientrato nel backoffice", true); if (condividi) mandaStato(true, "RIENTRATO nel backoffice " + oraTesto()); else avviso("Rientrato nel backoffice"); }
      }
      return;
    }
    if (suLoginDa == 0) { suLoginDa = ora; return; }
    if (rientroInviato > 0) {                       // LOGIN premuto: dopo 20 s ancora sulla pagina di login = non riuscito
      if (ora - rientroInviato < 20000) {             // nel frattempo preme Conferma sul riquadro che compare dopo LOGIN (crediti)
        if (ora - ultimoConferma >= 1000) { ultimoConferma = ora; web.evaluateJavascript(Rientro.CONFERMA, null); }
        return;
      }
      rientroInviato = 0;
      rientroFallito("dopo LOGIN la pagina e ancora quella di accesso (utente o password sbagliati?)");
      return;
    }
    if (ora - suLoginDa < 10000 || rientroFermo) return;
    if (ora - ultimoConferma >= 1000) { ultimoConferma = ora; web.evaluateJavascript(Rientro.CONFERMA, null); } // riquadro gia aperto
    if (!Rientro.impostato(prefs)) {
      if (!rientroAvvisato) { rientroAvvisato = true; allarmeRientro("ROBOT FUORI DAL BACKOFFICE: utente e password per il rientro non impostati (⚙ sul robot)."); }
      return;
    }
    String js;
    try { js = Rientro.script(prefs); } catch (Exception e) { rientroFallito("utente e password non leggibili: riscrivili nel ⚙"); return; }
    rientroInviato = ora;
    segnale("rientro nel backoffice: LOGIN…", true);
    web.evaluateJavascript(js, r -> {
      try {
        org.json.JSONObject e = new org.json.JSONObject(new org.json.JSONArray("[" + r + "]").getString(0));
        if (!e.optBoolean("ok")) { rientroInviato = 0; rientroFallito(e.optString("msg")); }
      } catch (Exception er) { rientroInviato = 0; rientroFallito("pagina di accesso non pronta"); }
    });
  }

  void rientroFallito(String perche) {
    rientroFalliti++;
    suLoginDa = SystemClock.uptimeMillis();
    if (rientroFalliti >= 2) {                      // 2 di fila: stop, niente altri tentativi (account bloccato) finche non si rientra
      rientroFermo = true;
      allarmeRientro("ROBOT FUORI DAL BACKOFFICE: rientro fallito 2 volte (" + perche + "). Il robot non riprova: entra a mano o correggi utente e password nel ⚙.");
    } else segnale("rientro non riuscito (" + perche + "), riprovo", false);
  }

  // Avviso grande sul telefono + STATO!G2 nel foglio del robot (lo vedono la pagina ROBOT-X e Claude).
  void allarmeRientro(String t) {
    segnale(t, false);
    if (condividi) mandaStato(true, t + " " + oraTesto());
    try {
      new AlertDialog.Builder(this).setTitle("⚠ ROBOT FUORI DAL BACKOFFICE").setMessage(t)
        .setPositiveButton("⚙ Utente e password", (d, w) -> impostaRientro()).setNegativeButton("Chiudi", null).show();
    } catch (Exception e) { avviso(t); }
  }

  static String oraTesto() { return new java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.ITALY).format(new java.util.Date()); }

  // ⚙: Daniel scrive utente e password del backoffice; si salvano cifrati solo nel telefono.
  void impostaRientro() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setPadding(dp(20), dp(8), dp(20), 0);
    EditText eu = new EditText(this), ep = new EditText(this);
    eu.setHint("Utente (email del backoffice)");
    eu.setSingleLine(true);
    eu.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
    eu.setText(Rientro.utente(prefs));
    ep.setHint(Rientro.impostato(prefs) ? "Password (gia salvata: scrivila solo per cambiarla)" : "Password");
    ep.setSingleLine(true);
    ep.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    l.addView(eu);
    l.addView(ep);
    new AlertDialog.Builder(this)
      .setTitle("Rientro da solo nel backoffice Pienissimo")
      .setMessage("Se il robot esce dal backoffice, rientra da solo con questi dati. Restano solo in questo telefono, cifrati: non vanno nel foglio ne a Claude.")
      .setView(l)
      .setPositiveButton("Salva", (d, w) -> {
        String us = eu.getText().toString().trim(), pw = ep.getText().toString();
        if (pw.isEmpty() && Rientro.impostato(prefs) && us.equals(Rientro.utente(prefs))) {   // stessa password: si riattiva e basta
          rientroFermo = false; rientroFalliti = 0; suLoginDa = 0; avviso("Rientro riattivato."); return;
        }
        if (us.isEmpty() || pw.isEmpty()) { avviso("Servono utente e password."); return; }
        try { Rientro.salva(prefs, us, pw); rientroFermo = false; rientroFalliti = 0; suLoginDa = 0; avviso("Salvati nel telefono. Il robot rientra da solo quando serve."); }
        catch (Exception e) { avviso("Non riesco a salvarli: " + e.getMessage()); }
      })
      .setNeutralButton("Cancella", (d, w) -> { Rientro.cancella(prefs); avviso("Utente e password cancellati dal telefono."); })
      .setNegativeButton("Chiudi", null)
      .show();
  }

  void esciRobot() {
    new AlertDialog.Builder(this)
      .setMessage("Uscire dalla modalita robot? Il telefono non lavora piu da solo (si rientra aprendo ROBOT-X da APPINSTALL-X).")
      .setPositiveButton("Esci", (d, w) -> { prefs.edit().putBoolean("robot", false).apply(); condividi(false); recreate(); })
      .setNegativeButton("No", null)
      .show();
  }

  // Riaperto dalla pagina dell'app (anche di un altro account): link e PIN nuovi.
  @Override
  protected void onNewIntent(Intent in) {
    super.onNewIntent(in);
    if (in != null && in.getStringExtra("ponte") != null) {
      boolean eraRobot = robot(), rb = in.getBooleanExtra("robot", false);
      condividi(false);
      prefs.edit().putString("ponte", in.getStringExtra("ponte")).putString("pin", in.getStringExtra("pin")).putBoolean("robot", rb).apply();
      if (eraRobot != rb) recreate(); // tasto ⚙ e avvio da solo solo nella modalita robot
      else if (rb) h.postDelayed(this::avviaRobot, 1500);
    }
  }

  // Con target 35+ Android disegna l'app sotto le barre di sistema: si lascia lo spazio con il padding (anche per la tastiera).
  @SuppressWarnings("deprecation")
  android.view.WindowInsets bordi(View v, android.view.WindowInsets ins) {
    if (Build.VERSION.SDK_INT >= 30) {
      android.graphics.Insets x = ins.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.ime() | android.view.WindowInsets.Type.displayCutout());
      v.setPadding(x.left, x.top, x.right, x.bottom);
      return android.view.WindowInsets.CONSUMED;
    }
    v.setPadding(ins.getSystemWindowInsetLeft(), ins.getSystemWindowInsetTop(), ins.getSystemWindowInsetRight(), ins.getSystemWindowInsetBottom());
    return ins.consumeSystemWindowInsets();
  }

  LinearLayout riga() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.HORIZONTAL);
    l.setGravity(Gravity.CENTER_VERTICAL);
    l.setPadding(dp(4), dp(4), dp(4), dp(4));
    return l;
  }
  Button tasto(String t, View.OnClickListener c) {
    Button b = new Button(this);
    b.setText(t);
    b.setAllCaps(false);
    b.setTextColor(Color.WHITE);
    b.setBackgroundColor(GRIGIO);
    b.setPadding(0, 0, 0, 0);
    b.setOnClickListener(c);
    return b;
  }
  int dp(int x) { return Math.round(x * getResources().getDisplayMetrics().density); }
  void avviso(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }

  void vai(String t) {
    t = t.trim();
    if (t.isEmpty()) return;
    String u;
    if (t.matches("(?i)^https?://.*")) u = t;
    else if (!t.contains(" ") && t.contains(".")) u = "https://" + t;
    else u = "https://www.google.com/search?q=" + android.net.Uri.encode(t);
    web.loadUrl(u);
    web.requestFocus();
    ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(indirizzo.getWindowToken(), 0);
  }

  // Tasto indietro del telefono: pagina precedente, altrimenti chiude. Da Android 13 con OnBackInvokedCallback (con target 36 onBackPressed non arriva).
  void indietroTelefono() {
    if (Build.VERSION.SDK_INT >= 33) {
      getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
        () -> { if (web.canGoBack()) web.goBack(); else finish(); });
    }
  }
  @Override
  public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }

  // 13/12/2026: AbxServizio guarda questi due valori per rimettere davanti il browser del robot (es. AnyDesk rimasto sopra).
  static volatile boolean davanti;
  static volatile long fuoriDa;
  @Override
  protected void onResume() { super.onResume(); davanti = true; }
  @Override
  protected void onPause() { davanti = false; fuoriDa = SystemClock.elapsedRealtime(); super.onPause(); }

  @Override
  protected void onDestroy() {
    if (svegliaAttiva) { try { unregisterReceiver(svegliaSchermo); } catch (Exception e) { } svegliaAttiva = false; }
    if (condividi) annullaCoda("browser chiuso");
    AbxServizio.spegni(this);
    if (attiva == this) attiva = null;
    h.removeCallbacksAndMessages(null);
    rete.shutdown(); // gli esiti gia in coda partono ancora
    reteStato.shutdownNow();
    retePagina.shutdownNow();
    stampaPonte.shutdown();
    stampaRete.shutdown();
    super.onDestroy();
  }

  // ---------- link del ponte e PIN (arrivano dalla pagina dell'app, salvati nel telefono) ----------
  String ponte() { return prefs.getString("ponte", "").trim(); }
  String pin() { return prefs.getString("pin", "").trim(); }

  // ---------- condivisione ----------
  void condividi(boolean on) {
    if (on && (ponte().isEmpty() || pin().isEmpty())) { avviso("Apri il browser dalla pagina dell'app MAGICBROWSER-X."); on = false; }
    condividi = on;
    bCondividi.setText(robot() ? (on ? "ROBOT AL LAVORO (tocca per fermare)" : "ROBOT FERMO (tocca per avviare)")
      : (on ? "CONDIVISO CON CLAUDE (tocca per spegnere)" : "CONDIVIDI CON CLAUDE"));
    bCondividi.setBackgroundColor(on ? 0xFF2E7D32 : GRIGIO);
    if (on) {
      statoDaMandare = true; ultimaImpronta = ""; ultimoComando = SystemClock.uptimeMillis();
      // Notifica della modalita chiuso: da Android 13 serve il permesso (se Daniel dice no, il servizio va lo stesso senza notifica visibile).
      if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 7);
      AbxServizio.accendi(this);
    } else {
      annullaCoda("condivisione spenta");
      AbxServizio.spegni(this);
    }
  }

  // Comandi presi dal ponte e non finiti: esito "annullato" nel foglio (prima restavano IN CORSO per sempre).
  void annullaCoda(String perche) {
    if (corrente != null) esito(corrente, false, "annullato: " + perche);
    for (JSONObject c : coda) esito(c, false, "annullato: " + perche);
    corrente = null;
    coda.clear();
    riepilogo.setLength(0);
    eseguo = false;
    mostra(null);
  }

  void stop() {
    coda.clear();
    corrente = null;
    riepilogo.setLength(0);
    eseguo = false;
    mostra(null);
    boolean era = condividi;
    condividi(false);
    if (!ponte().isEmpty() && !pin().isEmpty()) {
      manda(new JSONObject(), "stop", r -> avviso(r != null && r.optBoolean("ok") ? "STOP: " + r.optInt("annullati") + " comandi annullati." : "STOP: ponte non raggiungibile" + errore(r)));
    } else if (era) avviso("STOP");
  }

  void mostra(String t) {
    if (t == null) sopra.setVisibility(View.GONE);
    else { sopra.setText("CLAUDE: " + t); sopra.setVisibility(View.VISIBLE); }
  }

  // 18/12/2026 (Daniel: "ogni volta che deve fare un'operazione si riaccende lui da solo lo schermo per il tempo necessario"):
  // col robot a schermo spento (opzione schermo sempre acceso tolta), mentre lavora (comando in corso o in coda) tiene lo
  // schermo acceso al minimo e lo lascia spegnere 15 s dopo l'ultimo comando. Sicurezza: al massimo 10 minuti di fila.
  PowerManager.WakeLock lavoroWl;
  long lavoroFine = 0;
  @SuppressWarnings("deprecation")
  void accendi(long ms) {   // chiesto dal ROBOT CONTROLLORE (RobotStato "sveglia"): lampi, avvisi, foto, tocchi
    try {
      ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "dzinstall:controllore").acquire(ms);
    } catch (Exception e) { }
  }
  // 23/12/2026 (Daniel: "e fermo e la luce non si spegne"): una pagina che non dice mai di aver finito non puo tenere acceso lo schermo
  // per sempre, vale al massimo un minuto. caricaDal lo aggiorna il giro (0 = non carica, o pagina appena partita).
  static final long CARICA_MAX = 60000;
  long caricaDal = 0;
  boolean caricaVera() { return carica && (caricaDal == 0 || SystemClock.uptimeMillis() - caricaDal < CARICA_MAX); }
  boolean occupato() { return eseguo || corrente != null || !coda.isEmpty() || caricaVera(); }
  @SuppressWarnings("deprecation")
  void schermoLavoro() {
    if (!robot()) return;
    long ora = SystemClock.uptimeMillis();
    if (!carica) caricaDal = 0; else if (caricaDal == 0) caricaDal = ora;
    PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
    if (occupato()) {
      lavoroFine = ora + 15000;
      if (lavoroWl != null && lavoroWl.isHeld() && !pm.isInteractive()) lavoroWl.release();   // spento da altri (lampo, tasto): si riaccende
      if (lavoroWl == null || !lavoroWl.isHeld()) {
        lavoroWl = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "dzinstall:lavoro");
        lavoroWl.setReferenceCounted(false);
        lavoroWl.acquire(10 * 60 * 1000L);
      }
    } else if (lavoroWl != null && lavoroWl.isHeld() && ora > lavoroFine) {
      lavoroWl.release();
    }
  }

  // Ogni 500 ms: stato (pagina nuova o cambiata) e comandi.
  final Runnable giro = new Runnable() {
    @Override
    public void run() {
      vivoGiro = SystemClock.elapsedRealtime();
      try { battitoPagina(); } catch (Exception e) { }
      try { schermoLavoro(); } catch (Exception e) { }
      try { controllaRientro(); } catch (Exception e) { }
      try { controllaAllarme(); } catch (Exception e) { }
      try { passo(); } catch (Exception e) { /* il giro non si ferma */ }
      h.postDelayed(this, 500);
    }
  };

  // 22/12/2026: segni di vita letti dal ROBOT CONTROLLORE (RobotStato.java). Tre orologi: il giro dell'app, la pagina (ogni 5 s un
  // calcolo minimo: se la pagina e bloccata la risposta non torna) e l'ultima risposta buona del ponte.
  static volatile long vivoGiro, vivoPagina, vivoPonte;
  long ultimaDomandaPagina = 0;
  void battitoPagina() {
    long ora = SystemClock.elapsedRealtime();
    if (ora - ultimaDomandaPagina < 5000) return;
    ultimaDomandaPagina = ora;
    web.evaluateJavascript("1", r -> vivoPagina = SystemClock.elapsedRealtime());
  }

  void passo() {
    if (!condividi) return;
    giroStampe();
    long ora = SystemClock.uptimeMillis();
    if (robot() && ora - ultimoBattito >= BATTITO_MS) { ultimoBattito = ora; statoDaMandare = true; } // battito del robot
    // 17/12/2026: guardia generale. Occupato da piu di 3 minuti senza nessun passo avanti = appeso: il blocco si chiude
    // ("annullato: robot appeso") e si torna a chiedere comandi e a mandare il battito.
    if (eseguo && ultimoPasso > 0 && ora - ultimoPasso > 180000) { ultimoPasso = ora; annullaCoda("robot appeso, ripartito da solo"); segnale("robot appeso: ripartito da solo", false); fineBlocco(); }
    if (!eseguo && (statoDaMandare || ora - ultimoControllo >= CONTROLLO_MS)) {
      boolean forza = statoDaMandare;
      statoDaMandare = false;
      ultimoControllo = ora;
      mandaStato(forza, "");
    }
    long ogni = ora - ultimoComando > LENTO_DOPO_MS ? COMANDI_LENTO_MS : COMANDI_MS;
    // 17/12/2026 (lavori OX85r3/OX69 "persi"): con CONDIVIDI spento niente richiesta di comandi. Prima il ponte li segnava IN CORSO
    // e qui la risposta si buttava via (sotto: if (!condividi) return): il lavoro restava preso da nessuno per 10 minuti.
    // Revisione 17/12: mentre il robot B controlla/installa l'APK nuovo niente lavori nuovi (l'installazione chiude l'app a meta ordine).
    if (condividi && !eseguo && !chiedo && coda.isEmpty() && rientroInviato == 0 && !Aggiornamento.inCorso() && ora - ultimiComandi >= ogni) { // durante il rientro niente comandi nuovi
      ultimiComandi = ora;
      chiedo = true;
      manda(new JSONObject(), "comandi", r -> {
        chiedo = false;
        if (!condividi || r == null || !r.optBoolean("ok")) return;
        String al = r.optString("allarme", "");
        if (!al.isEmpty() && prefs.getBoolean("allarmeAuto", true)) allarme(true, al, false);
        JSONArray a = r.optJSONArray("comandi");
        JSONArray p = r.optJSONArray("pausa");
        if (p != null && p.length() == 2) { pausaMin = Math.max(0, p.optDouble(0, 0)); pausaMax = Math.max(pausaMin, p.optDouble(1, 0)); }
        if (a == null || a.length() == 0) return;
        for (int i = 0; i < a.length(); i++) coda.add(a.optJSONObject(i));
        ultimoComando = SystemClock.uptimeMillis();
        prossimo();
      });
    }
  }

  // ---------- stato ----------
  // Legge la pagina con pagina.js; manda se forza o se e cambiata. Foto solo se non c'e il focus su una password.
  void mandaStato(boolean forza, String esito) {
    web.evaluateJavascript(pagina + ";(function(){try{return JSON.stringify(window.ABX?ABX.leggi():{url:location.href,titolo:document.title,pw:false,elementi:[]})}catch(e){return JSON.stringify({errore:String(e&&e.message||e)})}})()", r -> {
      try {
        String js = new JSONArray("[" + r + "]").getString(0);
        JSONObject st = new JSONObject(js);
        if (st.has("errore")) { segnale("lettura pagina: " + st.optString("errore"), false); return; }
        String impronta = st.optString("url") + "|" + st.optString("titolo") + "|" + st.optJSONArray("elementi");
        if (!forza && impronta.equals(ultimaImpronta)) return;
        ultimaImpronta = impronta;
        if (!esito.isEmpty()) st.put("esito", esito);
        Risposta dopo = rr -> { if (rr != null && rr.optBoolean("ok")) segnale("pagina inviata", true); };
        if (st.optBoolean("pw")) { manda(st, "stato", dopo, reteStato); return; }
        foto(b64 -> {
          try { if (b64 != null) st.put("foto", b64); } catch (Exception e) { }
          manda(st, "stato", dopo, reteStato);
        });
      } catch (Exception e) { segnale("lettura pagina non riuscita (" + (r == null ? "vuota" : r.length() > 60 ? r.substring(0, 60) : r) + ")", false); }
    });
  }

  // 23/12/2026 (Daniel: "un'improntina digitalina piccolina che tocca", per divertimento): dove il robot clicca compare per un attimo.
  // Sta sopra la pagina, non dentro: la pagina non cambia (testi e attesa automatica) e i tocchi passano. Punto = frazioni della pagina visibile.
  static final long IMPRONTA_MS = BuildConfig.DEBUG ? 6000 : 2000;   // nella prova resta di piu, per vederla
  static final long TOCCO_FOTO_MS = 8000;   // nelle foto (ROBOT, SCHERMO) si vede l'ultimo tocco, se e di pochi secondi fa
  android.widget.ImageView dito;
  static volatile long toccoOra = -TOCCO_FOTO_MS;           // elapsedRealtime dell'ultimo tocco
  static volatile float toccoX, toccoY;                     // punto dello schermo intero (pixel), per le foto del controllore
  float ditoX, ditoY;                                       // lo stesso punto dentro la WebView
  final Runnable viaImpronta = () -> dito.setVisibility(View.GONE);
  void mostraImpronta(JSONArray p) {
    if (p == null || p.length() != 2) return;
    double x = p.optDouble(0), y = p.optDouble(1);
    if (!(x >= 0 && x <= 1 && y >= 0 && y <= 1)) return;
    android.graphics.drawable.Drawable d = dito.getDrawable();
    ditoX = (float) (x * web.getWidth());
    ditoY = (float) (y * web.getHeight());
    int[] su = new int[2];
    web.getLocationOnScreen(su);
    toccoX = su[0] + ditoX;
    toccoY = su[1] + ditoY;
    toccoOra = SystemClock.elapsedRealtime();
    dito.setTranslationX((float) (web.getLeft() + x * web.getWidth()) - d.getIntrinsicWidth() / 2f);
    dito.setTranslationY((float) (web.getTop() + y * web.getHeight()) - d.getIntrinsicHeight() / 2f);
    dito.setVisibility(View.VISIBLE);
    h.removeCallbacks(viaImpronta);
    h.postDelayed(viaImpronta, IMPRONTA_MS);
  }
  void segnaTocco(Bitmap b) {
    if (SystemClock.elapsedRealtime() - toccoOra > TOCCO_FOTO_MS) return;
    try {
      android.graphics.drawable.Drawable d = getDrawable(R.drawable.impronta).mutate();
      int w = d.getIntrinsicWidth(), hh = d.getIntrinsicHeight(), x = Math.round(ditoX) - w / 2, y = Math.round(ditoY) - hh / 2;
      d.setBounds(x, y, x + w, y + hh);
      d.setAlpha(170);
      d.draw(new Canvas(b));
    } catch (Exception e) { /* e solo un disegno */ }
  }
  // Esegue il comando e segna dove e arrivato il primo tocco (campo "p" della risposta). Se scrive in un campo o sceglie una voce non c'e
  // un tocco: vale il centro del campo.
  static String conImpronta(String a) {
    return ";(function(){var q=null,f=function(v){try{if(q)return;var x=v.clientX,y=v.clientY,w=window.visualViewport;"
      + "if(!x&&!y){var t=v.target,s=t.nextElementSibling;if(t.tagName==='SELECT'&&s&&s.classList.contains('select2'))t=s;"
      + "var b=t.getBoundingClientRect();if(!b.width&&!b.height)return;x=b.left+b.width/2;y=b.top+b.height/2}"
      + "q=w?[(x-w.offsetLeft)/w.width,(y-w.offsetTop)/w.height]:[x/innerWidth,y/innerHeight]}catch(e){}};"
      + "var ev=['pointerdown','click','focusin','input'];ev.forEach(function(n){addEventListener(n,f,true)});"
      + "var r=ABX.esegui(" + a + ");"
      + "ev.forEach(function(n){removeEventListener(n,f,true)});"
      + "if(r&&q)r.p=q;return JSON.stringify(r)})()";
  }

  interface Foto { void fatto(String b64); }

  // Foto della WebView: JPEG lato lungo max 1080 px, qualita 60.
  void foto(Foto f0) {
    final boolean[] dato = {false};
    Foto f = b64 -> { if (dato[0]) return; dato[0] = true; f0.fatto(b64); };
    h.postDelayed(() -> f.fatto(null), 3000); // se la foto non arriva, lo stato parte lo stesso
    int w = web.getWidth(), hh = web.getHeight();
    if (w <= 0 || hh <= 0) { f.fatto(null); return; }
    Bitmap b = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
    final Rect salta = dito.getVisibility() != View.VISIBLE ? new Rect()   // l'improntina davanti non deve far sembrare buona una foto tutta grigia
      : new Rect((int) ditoX - dp(28), (int) ditoY - dp(34), (int) ditoX + dp(28), (int) ditoY + dp(34));
    if (Build.VERSION.SDK_INT >= 26) {
      int[] p = new int[2];
      web.getLocationInWindow(p);
      try {
        PixelCopy.request(getWindow(), new Rect(p[0], p[1], p[0] + w, p[1] + hh), b, res -> {
          // 12/12/2026: a schermo spento PixelCopy riesce ma da un'immagine tutta grigia: allora si prova col disegno della WebView.
          if (res == PixelCopy.SUCCESS && !uniforme(b, salta)) f.fatto(jpeg(b)); else f.fatto(disegna(Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888)));
        }, h);
        return;
      } catch (Exception e) { /* si prova col disegno */ }
    }
    f.fatto(disegna(b));
  }
  // Immagine di un solo colore (controllo su una griglia 12x12): foto non riuscita.
  static boolean uniforme(Bitmap b, Rect salta) {
    try {
      int w = b.getWidth(), hh = b.getHeight(), c0 = 0;
      boolean primo = true;
      for (int i = 1; i < 12; i++) for (int j = 1; j < 12; j++) {
        if (salta.contains(w * i / 12, hh * j / 12)) continue;
        int c = b.getPixel(w * i / 12, hh * j / 12);
        if (primo) { c0 = c; primo = false; } else if (c != c0) return false;
      }
      return true;
    } catch (Exception e) { return false; }
  }
  String disegna(Bitmap b) {
    try {
      Canvas c = new Canvas(b);
      c.translate(-web.getScrollX(), -web.getScrollY());
      web.draw(c);
      return jpeg(b);
    } catch (Exception e) { return null; }
  }
  String jpeg(Bitmap b) {
    segnaTocco(b);
    float k = Math.min(1f, 1080f / Math.max(b.getWidth(), b.getHeight()));
    Bitmap x = k < 1f ? Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true) : b;
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    x.compress(Bitmap.CompressFormat.JPEG, 60, o);
    return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
  }

  // ---------- comandi ----------
  // Un blocco = i comandi arrivati insieme. Uno dopo l'altro, con attesa automatica della pagina; stato e foto solo alla fine.
  void prossimo() {
    if (!condividi) { annullaCoda("condivisione spenta"); return; }
    JSONObject c = coda.poll();
    if (c == null) { fineBlocco(); return; }
    eseguo = true;
    corrente = c;
    ultimoPasso = SystemClock.uptimeMillis();
    String cmd = c.optString("cmd"), testo = c.optString("testo");
    Object n = c.opt("n");
    boolean conN = n != null && n != JSONObject.NULL && !String.valueOf(n).trim().isEmpty();
    // 17/12/2026 (Daniel: "questa cosa non puo succedere"): il 16/12 alle 23:21 un "attendi" dopo "pulisci" ha chiesto alla pagina mentre si
    // ricaricava; la risposta non e mai tornata e il robot e rimasto "occupato" tutta la notte. Ogni comando ha ora un tempo massimo:
    // passato quello, ERRORE "bloccato" e si va avanti (i comandi dopo del blocco si saltano come per ogni errore).
    long limite = 45000;
    if ("attendi".equals(cmd) || "waitfor".equals(cmd)) { long mx = 15000; try { if (conN) mx = Math.max(1, Math.min(60, Long.parseLong(String.valueOf(n).trim()))) * 1000; } catch (Exception e) { } limite = mx + 15000; }
    else if ("wait".equals(cmd)) { long ms = 1000; try { ms = Math.max(0, Math.min(30000, Long.parseLong(testo.trim()))); } catch (Exception e) { } limite = ms + 15000; }
    final long lim = limite;
    h.postDelayed(() -> { if (corrente == c) fine(c, false, "bloccato: nessuna risposta della pagina in " + (lim / 1000) + " s"); }, lim);
    mostra(cmd + (conN ? " " + (String.valueOf(n).trim().matches("\\d+") ? "#" : "") + n : "") + (testo.isEmpty() ? "" : " \"" + (testo.length() > 40 ? testo.substring(0, 40) + "…" : testo) + "\""));
    switch (cmd) {
      case "goto":
        if (!testo.matches("(?i)^https?://.*")) { fine(c, false, "indirizzo non valido (serve http/https)"); return; }
        carica = true;
        web.loadUrl(testo);
        fine(c, true, "");
        return;
      case "back":
        if (web.canGoBack()) { web.goBack(); fine(c, true, ""); } else fine(c, false, "niente pagina indietro");
        return;
      case "wait": {
        long ms = 1000;
        try { ms = Math.max(0, Math.min(30000, Long.parseLong(testo.trim()))); } catch (Exception e) { }
        h.postDelayed(() -> fine(c, true, ""), ms);
        return;
      }
      case "attendi":
      case "waitfor": {
        long max = 15000;
        try { if (conN) max = Math.max(1, Math.min(60, Long.parseLong(String.valueOf(n).trim()))) * 1000; } catch (Exception e) { }
        if (testo.trim().isEmpty()) { fine(c, false, "attendi: serve il testo da aspettare"); return; }
        attendiTesto(c, testo, max, SystemClock.uptimeMillis());
        return;
      }
      case "shot":
        fine(c, true, "");
        return;
      // 17/12/2026: svuota carrello fatto qui (prima in pagina.js con un reload ritardato che arrivava DURANTE il comando dopo).
      // Si cancellano i dati del sito e si ricarica; fine() aspetta poi la pagina nuova (carica = true) prima del comando dopo.
      case "pulisci":
        web.evaluateJavascript("try{localStorage.clear()}catch(e){}try{sessionStorage.clear()}catch(e){};1", r -> {
          if (corrente != c) return;
          carica = true;
          web.reload();
          fine(c, true, "dati del sito cancellati, pagina ricaricata");
        });
        return;
      // 16/12/2026 (richiesta Daniel: "accendere o spegnere lo schermo, cosi facciamo delle prove"), dal visualizzatore in PIENISSIMO-X.
      // TESTO acceso = schermo sempre acceso con luce al minimo (come ⚙); spento = il telefono lo spegne col suo tempo di standby
      // (spegnerlo subito si puo solo con l'app proprietaria del dispositivo). Vale anche dopo un riavvio (stessa scelta di ⚙).
      // 16/12/2026 (Daniel: "se si bloccasse qualcosa, iniziasse a suonare tipo un allarme"; telefono tenuto in muto per le notifiche).
      // allarme TESTO suona | spento | auto-si | auto-no ; volume TESTO muto | audio (multimedia e notifiche, non la sveglia).
      case "allarme": {
        String t = testo.trim().toLowerCase();
        if (t.equals("suona") || t.equals("on")) { allarme(true, "Allarme suonato da Daniel", true); fine(c, true, "allarme acceso"); }
        else if (t.equals("spento") || t.equals("off")) { allarme(false, "", true); fine(c, true, "allarme spento"); }
        // 20/12/2026 (Daniel, foto WhatsApp): TESTO "foto|<scritta>" = velo ARANCIO lampeggiante con la scritta, finche qualcuno lo tocca.
        else if (t.startsWith("foto|")) {
          allarme(true, "", true);
          velo.setText(testo.trim().substring(5) + "\n\nTocca per spegnere");
          velo.setBackgroundColor(0xEEFF8F00);
          android.view.animation.AlphaAnimation lamp = new android.view.animation.AlphaAnimation(1f, 0.35f);
          lamp.setDuration(600); lamp.setRepeatMode(android.view.animation.Animation.REVERSE); lamp.setRepeatCount(android.view.animation.Animation.INFINITE);
          velo.startAnimation(lamp);
          fine(c, true, "avviso foto acceso");
        }
        else if (t.equals("auto-si") || t.equals("auto-no")) { prefs.edit().putBoolean("allarmeAuto", t.equals("auto-si")).apply(); fine(c, true, "allarme automatico " + (t.equals("auto-si") ? "acceso" : "spento")); }
        else fine(c, false, "allarme: TESTO suona, spento, auto-si o auto-no");
        return;
      }
      case "volume": {
        String t = testo.trim().toLowerCase();
        if (!t.equals("muto") && !t.equals("audio")) { fine(c, false, "volume: TESTO muto o audio"); return; }
        fine(c, true, volume(t.equals("audio")));
        return;
      }
      case "schermo": {
        String t = testo.trim().toLowerCase();
        boolean on;
        if (t.equals("acceso") || t.equals("on") || t.equals("si")) on = true;
        else if (t.equals("spento") || t.equals("off") || t.equals("no")) on = false;
        else { fine(c, false, "schermo: TESTO acceso o spento"); return; }
        prefs.edit().putBoolean("schermo", on).apply();
        schermo();
        // 16/12/2026 (Daniel: "schermo acceso non funziona"): i flag non riaccendono uno schermo gia spento: lo si sveglia con un wake lock.
        if (on) {
          try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            @SuppressWarnings("deprecation")
            PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "dzinstall:schermo");
            wl.acquire(5000);
          } catch (Exception e) { }
        }
        fine(c, true, on ? "schermo sempre acceso (luce al minimo)" : "schermo libero: si spegne col tempo di standby del telefono");
        return;
      }
      case "zoom": {
        String t = testo.trim();
        if (t.equalsIgnoreCase("desktop") || t.equalsIgnoreCase("pc") || t.equalsIgnoreCase("telefono")) {
          boolean on = !t.equalsIgnoreCase("telefono");
          desktop(on, false);
          h.postDelayed(() -> fine(c, true, on ? "vista PC" : "vista telefono"), 1500);
          return;
        }
        if (t.equals("+") || t.equals("-")) scala(t.equals("+") ? 1 : -1, false);
        else {
          try { prefs.edit().putInt("scala", Math.max(30, Math.min(200, Integer.parseInt(t.replace("%", ""))))).apply(); scala(0, false); }
          catch (Exception e) { fine(c, false, "zoom: TESTO = percentuale (30-200), + o -"); return; }
        }
        h.postDelayed(() -> fine(c, true, prefs.getInt("scala", 100) + "%"), 300);
        return;
      }
      case "desktop": {
        String t = testo.trim().toLowerCase();
        boolean on = t.isEmpty() || t.equals("si") || t.equals("sì") || t.equals("on") || t.equals("pc");
        if (!on && !(t.equals("no") || t.equals("off") || t.startsWith("tel"))) { fine(c, false, "desktop: TESTO si o no"); return; }
        desktop(on, false);
        h.postDelayed(() -> fine(c, true, on ? "vista PC" : "vista telefono"), 1500);
        return;
      }
      case "ruota": {
        String t = testo.trim().toLowerCase();
        int o = t.startsWith("oriz") || t.startsWith("land") ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
          : t.startsWith("vert") || t.startsWith("port") ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
          : t.isEmpty() || t.startsWith("auto") ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED : -99;
        if (o == -99) { fine(c, false, "ruota: TESTO orizzontale, verticale o auto"); return; }
        setRequestedOrientation(o);
        h.postDelayed(() -> fine(c, true, ""), 800); // il tempo di girare lo schermo
        return;
      }
      default:
        try {
          JSONObject a = new JSONObject();
          a.put("cmd", cmd);
          if (conN) a.put("n", n);
          a.put("testo", testo);
          if ("scroll".equals(cmd)) a.put("dir", testo.trim().toLowerCase());
          web.evaluateJavascript(pagina + conImpronta(a.toString()), r -> {
            try {
              JSONObject e = new JSONObject(new JSONArray("[" + r + "]").getString(0));
              mostraImpronta(e.optJSONArray("p"));
              fine(c, e.optBoolean("ok"), e.optString("msg"));
            } catch (Exception er) { fine(c, false, "pagina non pronta"); }
          });
        } catch (Exception er) { fine(c, false, String.valueOf(er.getMessage())); }
    }
  }

  // attendi: controlla ogni 300 ms se il testo e visibile nella pagina.
  void attendiTesto(JSONObject c, String t, long max, long t0) {
    if (!condividi || corrente != c) return;
    web.evaluateJavascript(pagina + ";(window.ABX?ABX.trova(" + JSONObject.quote(t) + "):false)", r -> {
      if (!condividi || corrente != c) return;
      if ("true".equals(r)) fine(c, true, "");
      else if (SystemClock.uptimeMillis() - t0 >= max) fine(c, false, "testo \"" + t + "\" non comparso in " + (max / 1000) + " s");
      else h.postDelayed(() -> attendiTesto(c, t, max, t0), 300);
    });
  }

  // Esito subito al ponte (linea comandi, senza aspettare la risposta); poi attesa automatica e comando dopo.
  // In errore: i comandi rimasti del blocco si saltano (la pagina non e quella prevista) e si manda lo stato.
  void fine(JSONObject c, boolean ok, String msg) {
    if (!condividi || corrente != c) return;
    corrente = null;
    ultimoPasso = SystemClock.uptimeMillis();
    esito(c, ok, msg);
    riepilogo.append(riepilogo.length() > 0 ? " · " : "").append(c.optString("id")).append(' ').append(c.optString("cmd")).append(ok ? " OK" : " ERRORE " + msg);
    if (!ok) {
      int saltati = 0;
      for (JSONObject x : coda) { esito(x, false, "saltato: errore in " + c.optString("id")); saltati++; }
      coda.clear();
      if (saltati > 0) riepilogo.append(" · ").append(saltati).append(" comandi saltati");
      fineBlocco();
      return;
    }
    String cmd = c.optString("cmd");
    if ("wait".equals(cmd) || "attendi".equals(cmd) || "waitfor".equals(cmd) || "shot".equals(cmd) || "ruota".equals(cmd)
        || "scrivi".equals(cmd) || "indica".equals(cmd) || "chat".equals(cmd) || "zoom".equals(cmd)) { h.post(this::avanti); return; }
    pronta(SystemClock.uptimeMillis(), this::avanti);
  }

  // Comando dopo, con la pausa della velocita scelta (niente pausa dopo l'ultimo comando del blocco).
  void avanti() {
    long ms = coda.isEmpty() || pausaMax <= 0 ? 0 : Math.round(1000 * (pausaMin + Math.random() * (pausaMax - pausaMin)));
    if (ms <= 0) prossimo(); else h.postDelayed(this::prossimo, ms);
  }

  // Attesa automatica: pagina caricata e senza modifiche da 0,5 s. Al massimo 6 s (15 s se sta caricando una pagina nuova): poi si va avanti lo stesso.
  void pronta(long t0, Runnable dopo0) {
    // 17/12/2026: se la pagina non risponde mai (ricarica a meta), dopo 20 s si va avanti lo stesso; "dopo" parte una volta sola.
    final boolean[] fatto = { false };
    final Runnable dopo = () -> { if (fatto[0]) return; fatto[0] = true; dopo0.run(); };
    h.postDelayed(dopo, 20000);
    prontaGiro(t0, dopo);
  }
  void prontaGiro(long t0, Runnable dopo) {
    h.postDelayed(() -> {
      if (!condividi) { dopo.run(); return; }
      long passati = SystemClock.uptimeMillis() - t0;
      if (passati >= (carica ? 15000 : 6000)) { dopo.run(); return; }
      if (carica) { prontaGiro(t0, dopo); return; }
      web.evaluateJavascript(pagina + ";JSON.stringify(window.ABX?ABX.pronta():{ms:0,rs:'loading'})", r -> {
        boolean ok = false;
        try {
          JSONObject p = new JSONObject(new JSONArray("[" + r + "]").getString(0));
          ok = !"loading".equals(p.optString("rs")) && p.optLong("ms") >= 500;
        } catch (Exception e) { /* si riprova */ }
        if (ok) dopo.run(); else prontaGiro(t0, dopo);
      });
    }, 200);
  }

  // Fine blocco: un solo stato, con foto e riepilogo dei comandi; poi si chiedono subito i comandi nuovi.
  void fineBlocco() {
    eseguo = false;
    corrente = null;
    mostra(null);
    String r = riepilogo.toString();
    riepilogo.setLength(0);
    statoDaMandare = false;
    ultimoControllo = SystemClock.uptimeMillis();
    ultimiComandi = 0;
    if (condividi) mandaStato(true, r);
  }

  void esito(JSONObject c, boolean ok, String msg) { esito(c, ok, msg, 0); }
  // Revisione 17/12: esito perso in rete = riga IN CORSO e poi "perso" dopo 10 min. Si riprova 2 volte (5 s, 15 s): scrivere
  // lo stesso esito due volte sulla stessa riga non cambia niente. "id" fa controllare al ponte che la riga sia ancora quella.
  void esito(JSONObject c, boolean ok, String msg, int prova) {
    try {
      JSONObject e = new JSONObject();
      e.put("riga", c.optInt("riga"));
      e.put("id", c.optString("id"));
      e.put("ok", ok);
      e.put("msg", msg == null ? "" : msg);
      Risposta dopo = prova >= 2 ? null : r -> {
        if (r == null || (!r.optBoolean("ok") && !"PIN non valido".equals(r.optString("msg"))))
          h.postDelayed(() -> esito(c, ok, msg, prova + 1), prova == 0 ? 5000 : 15000);
      };
      manda(e, "esito", dopo, rete);
    } catch (Exception er) { }
  }

  // ---------- ponte ----------
  interface Risposta { void fatto(JSONObject r); }

  static String errore(JSONObject r) { return r == null ? "" : ": " + r.optString("msg"); }

  // POST {k, cmd, ...} al link /exec. Google risponde con un redirect (302) verso la risposta: si segue a mano con GET.
  void manda(JSONObject corpo, String cmd, Risposta fatto) { manda(corpo, cmd, fatto, rete); }
  void manda(JSONObject corpo, String cmd, Risposta fatto, ExecutorService linea) {
    final String url = ponte(), k = pin();
    if (linea.isShutdown()) return;
    linea.execute(() -> {
      JSONObject r = null;
      try {
        corpo.put("k", k);
        corpo.put("cmd", cmd);
        // 17/12/2026: chi chiama. ROBOT-X da i lavori solo al telefono robot registrato (IMPOSTAZIONI ROBOT_DEV) con CONDIVIDI acceso.
        corpo.put("robot", robot());
        corpo.put("condividi", condividi);
        corpo.put("dev", idTelefono(this));
        byte[] dati = corpo.toString().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        biscotti(c, url);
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
          biscotti(c, dove);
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
        String t = o.toString("UTF-8");
        try { r = new JSONObject(t); }
        catch (Exception e) { r = new JSONObject().put("ok", false).put("msg", t.contains("<html") || t.contains("<!DOCTYPE") ? "il motore chiede l'accesso Google (HTTP " + code + "): apri l'app in APPINSTALL-X e rientra con Google" : "risposta non valida (HTTP " + code + ")"); }
      } catch (Exception e) {
        try { r = new JSONObject().put("ok", false).put("msg", String.valueOf(e.getMessage())); } catch (Exception x) { }
      }
      final JSONObject rr = r;
      h.post(() -> {
        if (rr != null && rr.optBoolean("ok")) pontoOk();
        if (rr != null && !rr.optBoolean("ok") && "PIN non valido".equals(rr.optString("msg")) && condividi) {
          condividi(false);
          avviso("PIN non valido: riapri il browser dalla pagina dell'app MAGICBROWSER-X.");
        }
        if (rr != null && !rr.optBoolean("ok") && condividi && !cmd.startsWith("stamp")) { erroreVisibile(cmd + ": " + rr.optString("msg")); segnale(cmd + ": " + rr.optString("msg"), false); }
        if (fatto != null) fatto.fatto(rr);
      });
    });
  }

  // Le app installate dall'INSTALLER sono "Solo io" (accesso Google): le chiamate al motore portano i cookie Google della WebView di APPINSTALL-X.
  static void biscotti(HttpURLConnection c, String u) {
    try { String k = CookieManager.getInstance().getCookie(u); if (k != null && !k.isEmpty()) c.setRequestProperty("Cookie", k); } catch (Exception e) { }
  }

  // Ultimo invio scritto sul tasto CONDIVIDI: verde "pagina inviata HH:mm:ss" oppure arancio con l'errore (per capire subito se arriva al motore).
  void segnale(String t, boolean ok) {
    if (!condividi) return;
    String ora = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ITALY).format(new java.util.Date());
    bCondividi.setText((robot() ? "ROBOT · " : "CONDIVISO · ") + (t.length() > 70 ? t.substring(0, 70) + "…" : t) + " " + ora);
    bCondividi.setBackgroundColor(ok ? 0xFF2E7D32 : 0xFFEF6C00);
  }

  // Errori del motore sullo schermo (al massimo uno ogni 20 s, per non coprire la pagina).
  long ultimoErrore = 0;
  void erroreVisibile(String t) {
    long ora = SystemClock.uptimeMillis();
    if (ora - ultimoErrore < 20000) return;
    ultimoErrore = ora;
    avviso("MAGICBROWSER-X: " + t);
  }

  // Scala della pagina (tasti − e +): passi fissi, CSS zoom sull'intera pagina, cosi a meno di 100% si vede piu pagina (anche i siti
  // che bloccano lo zoom con due dita). passo = -1, 0 (rimette quella salvata), +1.
  static final int[] SCALE = {30, 40, 50, 60, 70, 80, 90, 100, 110, 125, 150, 175, 200};
  void scala(int passo, boolean avvisa) {
    int z = prefs.getInt("scala", 100), i = 0;
    while (i < SCALE.length - 1 && SCALE[i] < z) i++;
    if (passo != 0) { i = Math.max(0, Math.min(SCALE.length - 1, i + passo)); z = SCALE[i]; prefs.edit().putInt("scala", z).apply(); }
    web.evaluateJavascript("(function(){var d=document.documentElement;if(d)d.style.zoom=" + (z == 100 ? "''" : "'" + z + "%'") + ";})()", null);
    if (avvisa) Toast.makeText(this, "Pagina al " + z + "%", Toast.LENGTH_SHORT).show();
  }

  // Vista PC (tasto PC in basso, comando desktop si/no, o zoom desktop/telefono): i siti ricevono il nome di Chrome per Windows
  // e la pagina viene impaginata larga 1280 (come "Sito desktop" di Chrome). Resta salvata tra un'apertura e l'altra.
  String uaTelefono;
  static final String VISTA_PC = "(function(){var m=document.querySelector('meta[name=viewport]');"
    + "if(!m){m=document.createElement('meta');m.name='viewport';(document.head||document.documentElement).appendChild(m);}"
    + "m.setAttribute('content','width=1280');})()";
  String uaDesktop() {
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("Chrome/[0-9.]+").matcher(uaTelefono == null ? "" : uaTelefono);
    return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " + (m.find() ? m.group() : "Chrome/120.0.0.0") + " Safari/537.36";
  }
  void desktop(boolean on, boolean avvisa) {
    prefs.edit().putBoolean("desktop", on).apply();
    web.getSettings().setUserAgentString(on ? uaDesktop() : uaTelefono);
    segnaDesktop();
    carica = true;
    web.reload();
    if (avvisa) Toast.makeText(this, on ? "Vista PC" : "Vista telefono", Toast.LENGTH_SHORT).show();
  }
  void segnaDesktop() {
    boolean on = prefs.getBoolean("desktop", false);
    bDesktop.setText(on ? "PC ✓" : "PC");
    bDesktop.setBackgroundColor(on ? AZZURRO : GRIGIO);
    bDesktop.setTextColor(on ? Color.BLACK : Color.WHITE);
  }

  // Tasto APRI LA CHAT CON CLAUDE del velo: app di Claude se installata, altrimenti claude.ai.
  void apriChat() {
    try {
      Intent i = getPackageManager().getLaunchIntentForPackage("com.anthropic.claude");
      if (i == null) i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://claude.ai/new"));
      i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      startActivity(i);
    } catch (Exception e) { avviso("Chat di Claude non apribile: " + e.getMessage()); }
  }

  // 12/12/2026 (richiesta utente: il telefono robot non si tocca): pagina.js presa anche dal ponte (?api=pagina&k=PIN), all'apertura e poi ogni ora.
  // Si usa solo se la versione nell'intestazione ("pagina.js (0.8.4") e piu nuova di quella in uso; salvata nel telefono per i riavvii.
  // Cosi le correzioni di pagina.js arrivano senza aggiornare l'APK (l'APK resta da aggiornare a mano solo per le parti Java).
  final ExecutorService retePagina = Executors.newSingleThreadExecutor();
  final Runnable aggiornaPagina = new Runnable() { public void run() {
    h.removeCallbacks(this);
    h.postDelayed(this, 3600000);
    final String url = ponte(), k = pin();
    if (url.isEmpty() || k.isEmpty() || retePagina.isShutdown()) return;
    retePagina.execute(() -> {
      try {
        String u = url + (url.contains("?") ? "&" : "?") + "api=pagina&k=" + java.net.URLEncoder.encode(k, "UTF-8");
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        biscotti(c, u);
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        int code = c.getResponseCode();
        for (int i = 0; i < 5 && code >= 300 && code < 400; i++) {
          String dove = c.getHeaderField("Location");
          c.disconnect();
          if (dove == null) break;
          c = (HttpURLConnection) new URL(dove).openConnection();
          biscotti(c, dove);
          c.setInstanceFollowRedirects(false);
          c.setConnectTimeout(15000);
          c.setReadTimeout(30000);
          code = c.getResponseCode();
        }
        if (code != 200) { c.disconnect(); return; }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) { byte[] b = new byte[8192]; int l; while ((l = in.read(b)) > 0) o.write(b, 0, l); }
        c.disconnect();
        final String t = o.toString("UTF-8");
        if (!t.startsWith("// MAGICBROWSER-X - pagina.js (") || !t.contains("ABX")) return;
        h.post(() -> {
          if (versione(t) <= versione(pagina)) return;
          pagina = t;
          scriviFile("abx-pagina-ponte.js", t);
          segnale("pagina.js aggiornata dal ponte", true);
        });
      } catch (Exception e) { }
    });
  } };
  static final java.util.regex.Pattern VER = java.util.regex.Pattern.compile("pagina\\.js \\((\\d+)\\.(\\d+)(?:\\.(\\d+))?");
  static int versione(String js) {
    if (js == null) return -1;
    java.util.regex.Matcher m = VER.matcher(js.length() > 300 ? js.substring(0, 300) : js);
    if (!m.find()) return -1;
    return Integer.parseInt(m.group(1)) * 10000 + Integer.parseInt(m.group(2)) * 100 + (m.group(3) == null ? 0 : Integer.parseInt(m.group(3)));
  }
  String leggiFile(String n) {
    try (InputStream in = openFileInput(n)) {
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      byte[] b = new byte[8192];
      int l;
      while ((l = in.read(b)) > 0) o.write(b, 0, l);
      return o.toString("UTF-8");
    } catch (Exception e) { return ""; }
  }
  void scriviFile(String n, String t) {
    try (OutputStream o = openFileOutput(n, MODE_PRIVATE)) { o.write(t.getBytes(StandardCharsets.UTF_8)); } catch (Exception e) { }
  }

  String leggiAsset(String n) {
    try (InputStream in = getAssets().open(n)) {
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      byte[] b = new byte[8192];
      int l;
      while ((l = in.read(b)) > 0) o.write(b, 0, l);
      return o.toString("UTF-8");
    } catch (Exception e) { return ""; }
  }
}
