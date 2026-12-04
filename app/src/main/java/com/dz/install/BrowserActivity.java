// AUTOBROWSER-X dentro Dx-Zapp - idea e sviluppo by Daniel Zavan
// Si apre dalla pagina dell'app AUTOBROWSER-X (messaggio dz-browser:PIN|LINK_EXEC): link del ponte e PIN arrivano da li, niente impostazioni a mano.
// Browser dove Daniel e Claude navigano insieme. Con CONDIVIDI acceso: a ogni pagina (e ogni 3 s se cambia) manda al ponte GAS
// lo stato letto da pagina.js (ABX.leggi) + foto della pagina (niente foto se il focus e su una password); ogni 2 s chiede i comandi
// che Claude ha scritto nel foglio e li esegue in ordine (ABX.esegui; goto, back, wait, shot in Java), poi manda l'esito e lo stato nuovo.
// STOP: annulla i comandi in coda (anche nel foglio) e spegne la condivisione.
// Regole: le password le scrive Daniel (pagina.js rifiuta type sulle password); il PIN resta solo nel telefono.
// 04/12/2026 (richiesta utente): prima versione, portata dall'APK di prova autobrowser-x dentro Dx-Zapp (regola: parte Android sempre in Dx-Zapp).
package com.dz.install;

import android.annotation.SuppressLint;
import android.app.Activity;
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
  static final int SFONDO = 0xFF0E1A2B, AZZURRO = 0xFF4FC3F7, ROSSO = 0xFFD32F2F, GRIGIO = 0xFF37474F;
  // Zoom con due dita anche sui siti che lo bloccano (meta viewport con user-scalable=no o maximum-scale=1).
  static final String ZOOM = "(function(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';(document.head||document.documentElement).appendChild(m);}"
    + "m.content='width=device-width,initial-scale=1,minimum-scale=0.25,maximum-scale=5,user-scalable=yes';})()";
  static final long CONTROLLO_MS = 3000, COMANDI_MS = 2000, COMANDI_LENTO_MS = 5000, LENTO_DOPO_MS = 60000;

  final Handler h = new Handler(Looper.getMainLooper());
  final ExecutorService rete = Executors.newSingleThreadExecutor();
  final ArrayDeque<JSONObject> coda = new ArrayDeque<>();
  SharedPreferences prefs;
  WebView web;
  EditText indirizzo;
  Button bCondividi, bStop;
  TextView sopra;
  String pagina = "";
  boolean condividi = false, eseguo = false, chiedo = false, statoDaMandare = false;
  long ultimoControllo = 0, ultimiComandi = 0, ultimoComando = 0;
  String ultimaImpronta = "";

  // ---------- interfaccia ----------
  @SuppressLint("SetJavaScriptEnabled")
  @Override
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    prefs = getSharedPreferences("abx", MODE_PRIVATE);
    pagina = leggiAsset("abx-pagina.js");
    Intent in = getIntent();
    if (in != null && in.getStringExtra("ponte") != null) prefs.edit().putString("ponte", in.getStringExtra("ponte")).putString("pin", in.getStringExtra("pin")).apply();

    LinearLayout tutto = new LinearLayout(this);
    tutto.setOrientation(LinearLayout.VERTICAL);
    tutto.setBackgroundColor(SFONDO);

    LinearLayout su = riga();
    su.addView(tasto("◀", v -> { if (web.canGoBack()) web.goBack(); }), new LinearLayout.LayoutParams(dp(44), dp(44)));
    su.addView(tasto("▶", v -> { if (web.canGoForward()) web.goForward(); }), new LinearLayout.LayoutParams(dp(44), dp(44)));
    su.addView(tasto("⟳", v -> web.reload()), new LinearLayout.LayoutParams(dp(44), dp(44)));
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
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setLoadWithOverviewMode(true);
    s.setUseWideViewPort(true);
    s.setSupportMultipleWindows(false);
    s.setSupportZoom(true); // due dita per allargare o rimpicciolire (Daniel 04/12: la pagina non si vedeva tutta)
    s.setBuiltInZoomControls(true);
    s.setDisplayZoomControls(false);
    CookieManager.getInstance().setAcceptCookie(true);
    CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
    web.setWebChromeClient(new WebChromeClient());
    web.setWebViewClient(new WebViewClient() {
      @Override
      public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
        String sc = r.getUrl().getScheme();
        return !("http".equals(sc) || "https".equals(sc)); // altri schemi (intent:, tel:, ...) non si aprono
      }
      @Override
      public void onPageStarted(WebView v, String u, Bitmap f) { if (!indirizzo.hasFocus()) indirizzo.setText(u); }
      @Override
      public void onPageFinished(WebView v, String u) {
        if (!indirizzo.hasFocus()) indirizzo.setText(u);
        prefs.edit().putString("ultima", u).apply();
        CookieManager.getInstance().flush();
        v.evaluateJavascript(pagina, null);
        v.evaluateJavascript(ZOOM, null);
        statoDaMandare = true;
      }
    });
    mezzo.addView(web, new FrameLayout.LayoutParams(-1, -1));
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
  }

  // Riaperto dalla pagina dell'app (anche di un altro account): link e PIN nuovi.
  @Override
  protected void onNewIntent(Intent in) {
    super.onNewIntent(in);
    if (in != null && in.getStringExtra("ponte") != null) {
      condividi(false);
      prefs.edit().putString("ponte", in.getStringExtra("ponte")).putString("pin", in.getStringExtra("pin")).apply();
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

  @Override
  protected void onDestroy() { h.removeCallbacksAndMessages(null); rete.shutdownNow(); super.onDestroy(); }

  // ---------- link del ponte e PIN (arrivano dalla pagina dell'app, salvati nel telefono) ----------
  String ponte() { return prefs.getString("ponte", "").trim(); }
  String pin() { return prefs.getString("pin", "").trim(); }

  // ---------- condivisione ----------
  void condividi(boolean on) {
    if (on && (ponte().isEmpty() || pin().isEmpty())) { avviso("Apri il browser dalla pagina dell'app AUTOBROWSER-X."); on = false; }
    condividi = on;
    bCondividi.setText(on ? "CONDIVISO CON CLAUDE (tocca per spegnere)" : "CONDIVIDI CON CLAUDE");
    bCondividi.setBackgroundColor(on ? 0xFF2E7D32 : GRIGIO);
    if (on) { statoDaMandare = true; ultimaImpronta = ""; ultimoComando = SystemClock.uptimeMillis(); }
    else { coda.clear(); eseguo = false; mostra(null); }
  }

  void stop() {
    coda.clear();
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

  // Ogni 500 ms: stato (pagina nuova o cambiata) e comandi.
  final Runnable giro = new Runnable() {
    @Override
    public void run() {
      try { passo(); } catch (Exception e) { /* il giro non si ferma */ }
      h.postDelayed(this, 500);
    }
  };

  void passo() {
    if (!condividi) return;
    long ora = SystemClock.uptimeMillis();
    if (!eseguo && (statoDaMandare || ora - ultimoControllo >= CONTROLLO_MS)) {
      boolean forza = statoDaMandare;
      statoDaMandare = false;
      ultimoControllo = ora;
      mandaStato(forza, "");
    }
    long ogni = ora - ultimoComando > LENTO_DOPO_MS ? COMANDI_LENTO_MS : COMANDI_MS;
    if (!eseguo && !chiedo && coda.isEmpty() && ora - ultimiComandi >= ogni) {
      ultimiComandi = ora;
      chiedo = true;
      manda(new JSONObject(), "comandi", r -> {
        chiedo = false;
        if (!condividi || r == null || !r.optBoolean("ok")) return;
        JSONArray a = r.optJSONArray("comandi");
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
        if (st.optBoolean("pw")) { manda(st, "stato", dopo); return; }
        foto(b64 -> {
          try { if (b64 != null) st.put("foto", b64); } catch (Exception e) { }
          manda(st, "stato", dopo);
        });
      } catch (Exception e) { segnale("lettura pagina non riuscita (" + (r == null ? "vuota" : r.length() > 60 ? r.substring(0, 60) : r) + ")", false); }
    });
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
    if (Build.VERSION.SDK_INT >= 26) {
      int[] p = new int[2];
      web.getLocationInWindow(p);
      try {
        PixelCopy.request(getWindow(), new Rect(p[0], p[1], p[0] + w, p[1] + hh), b, res -> {
          if (res == PixelCopy.SUCCESS) f.fatto(jpeg(b)); else f.fatto(disegna(b));
        }, h);
        return;
      } catch (Exception e) { /* si prova col disegno */ }
    }
    f.fatto(disegna(b));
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
    float k = Math.min(1f, 1080f / Math.max(b.getWidth(), b.getHeight()));
    Bitmap x = k < 1f ? Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true) : b;
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    x.compress(Bitmap.CompressFormat.JPEG, 60, o);
    return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
  }

  // ---------- comandi ----------
  void prossimo() {
    if (!condividi) { coda.clear(); eseguo = false; mostra(null); return; }
    JSONObject c = coda.poll();
    if (c == null) { eseguo = false; mostra(null); statoDaMandare = true; return; }
    eseguo = true;
    String cmd = c.optString("cmd"), testo = c.optString("testo");
    Object n = c.opt("n");
    mostra(cmd + (n != null && n != JSONObject.NULL ? " #" + n : "") + (testo.isEmpty() ? "" : " \"" + (testo.length() > 40 ? testo.substring(0, 40) + "…" : testo) + "\""));
    switch (cmd) {
      case "goto":
        if (!testo.matches("(?i)^https?://.*")) { fine(c, false, "indirizzo non valido (serve http/https)"); return; }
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
      case "shot":
        fine(c, true, "");
        return;
      default:
        try {
          JSONObject a = new JSONObject();
          a.put("cmd", cmd);
          if (n != null && n != JSONObject.NULL) a.put("n", n);
          a.put("testo", testo);
          if ("scroll".equals(cmd)) a.put("dir", testo.trim().toLowerCase());
          web.evaluateJavascript(pagina + ";JSON.stringify(ABX.esegui(" + a + "))", r -> {
            try {
              JSONObject e = new JSONObject(new JSONArray("[" + r + "]").getString(0));
              fine(c, e.optBoolean("ok"), e.optString("msg"));
            } catch (Exception er) { fine(c, false, "pagina non pronta"); }
          });
        } catch (Exception er) { fine(c, false, String.valueOf(er.getMessage())); }
    }
  }

  // Esito al ponte, poi stato nuovo (dopo 800 ms, per lasciare caricare la pagina), poi il comando dopo.
  void fine(JSONObject c, boolean ok, String msg) {
    try {
      JSONObject e = new JSONObject();
      e.put("riga", c.optInt("riga"));
      e.put("ok", ok);
      e.put("msg", msg == null ? "" : msg);
      manda(e, "esito", null);
    } catch (Exception er) { }
    String esito = c.optString("id") + " " + c.optString("cmd") + ": " + (ok ? "OK" : "ERRORE " + msg);
    h.postDelayed(() -> {
      if (!condividi) { prossimo(); return; }
      mandaStato(true, esito);
      h.postDelayed(this::prossimo, 300);
    }, 800);
  }

  // ---------- ponte ----------
  interface Risposta { void fatto(JSONObject r); }

  static String errore(JSONObject r) { return r == null ? "" : ": " + r.optString("msg"); }

  // POST {k, cmd, ...} al link /exec. Google risponde con un redirect (302) verso la risposta: si segue a mano con GET.
  void manda(JSONObject corpo, String cmd, Risposta fatto) {
    final String url = ponte(), k = pin();
    rete.execute(() -> {
      JSONObject r = null;
      try {
        corpo.put("k", k);
        corpo.put("cmd", cmd);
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
        catch (Exception e) { r = new JSONObject().put("ok", false).put("msg", t.contains("<html") || t.contains("<!DOCTYPE") ? "il motore chiede l'accesso Google (HTTP " + code + "): apri l'app in Dx-Zapp e rientra con Google" : "risposta non valida (HTTP " + code + ")"); }
      } catch (Exception e) {
        try { r = new JSONObject().put("ok", false).put("msg", String.valueOf(e.getMessage())); } catch (Exception x) { }
      }
      final JSONObject rr = r;
      h.post(() -> {
        if (rr != null && !rr.optBoolean("ok") && "PIN non valido".equals(rr.optString("msg")) && condividi) {
          condividi(false);
          avviso("PIN non valido: riapri il browser dalla pagina dell'app AUTOBROWSER-X.");
        }
        if (rr != null && !rr.optBoolean("ok") && condividi) { erroreVisibile(cmd + ": " + rr.optString("msg")); segnale(cmd + ": " + rr.optString("msg"), false); }
        if (fatto != null) fatto.fatto(rr);
      });
    });
  }

  // Le app installate dall'INSTALLER sono "Solo io" (accesso Google): le chiamate al motore portano i cookie Google della WebView di Dx-Zapp.
  static void biscotti(HttpURLConnection c, String u) {
    try { String k = CookieManager.getInstance().getCookie(u); if (k != null && !k.isEmpty()) c.setRequestProperty("Cookie", k); } catch (Exception e) { }
  }

  // Ultimo invio scritto sul tasto CONDIVIDI: verde "pagina inviata HH:mm:ss" oppure arancio con l'errore (per capire subito se arriva al motore).
  void segnale(String t, boolean ok) {
    if (!condividi) return;
    String ora = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ITALY).format(new java.util.Date());
    bCondividi.setText("CONDIVISO · " + (t.length() > 70 ? t.substring(0, 70) + "…" : t) + " " + ora);
    bCondividi.setBackgroundColor(ok ? 0xFF2E7D32 : 0xFFEF6C00);
  }

  // Errori del motore sullo schermo (al massimo uno ogni 20 s, per non coprire la pagina).
  long ultimoErrore = 0;
  void erroreVisibile(String t) {
    long ora = SystemClock.uptimeMillis();
    if (ora - ultimoErrore < 20000) return;
    ultimoErrore = ora;
    avviso("AUTOBROWSER-X: " + t);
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
