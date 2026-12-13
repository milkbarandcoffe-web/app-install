package com.dz.visual;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.json.JSONArray;
import org.json.JSONObject;

// VISUAL ROBOT (13/12/2026, richiesta Daniel). Un solo APK per due telefoni:
//   ruolo 1 = VISUAL (telefono di Daniel): vede la pagina del robot, passo passo con AVANTI, tocca, scorre, scrive.
//   ruolo 2 = ROBOT (telefono robot): browser robot copiato da APPINSTALL-X (BrowserActivity), che resta di riserva (Daniel 13/12).
// Parla con il ponte ROBOT-X 0.3 (Visual.gs): vstato ogni 2 s, vavanti, vpasso, vazione, vstop.
// Le password sul robot le scrive Daniel sul robot (pagina.js rifiuta type sulle password).
public class MainActivity extends Activity implements FotoView.Azioni {
  static final long OGNI_MS = 2000;
  static final String PERICOLO = "(?is).*(elimin|cancell|cestin|stampa|svuota|annulla ordine|rimuovi).*";

  SharedPreferences prefs;
  final Handler h = new Handler(Looper.getMainLooper());
  final ExecutorService rete = Executors.newSingleThreadExecutor(), azioni = Executors.newSingleThreadExecutor();
  boolean davanti, chiedo, passo = true;
  String fotoId = "";
  int vw, vh;
  JSONArray elementi = new JSONArray();

  TextView riga, prossimo;
  FotoView foto;
  Button bPasso, bAvanti;

  @Override
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    prefs = getSharedPreferences("visual", MODE_PRIVATE);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    avvia();
  }

  void avvia() {
    String ruolo = prefs.getString("ruolo", "");
    if (ruolo.isEmpty()) sceltaRuolo();
    else if (ruolo.equals("2")) ruoloRobot();
    else if (prefs.getString("ponte", "").isEmpty() || prefs.getString("pin", "").isEmpty()) impostazioni();
    else visual();
  }

  // ---------- schermate semplici ----------
  LinearLayout colonna() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setPadding(dp(16), dp(24), dp(16), dp(16));
    l.setBackgroundColor(Color.rgb(10, 10, 10));
    return l;
  }
  TextView testo(String t, int sp, int colore) {
    TextView v = new TextView(this);
    v.setText(t);
    v.setTextSize(sp);
    v.setTextColor(colore);
    v.setPadding(0, dp(6), 0, dp(6));
    return v;
  }
  Button tasto(String t, int colore, View.OnClickListener cl) {
    Button x = new Button(this);
    x.setText(t);
    x.setAllCaps(false);
    x.setTextColor(Color.WHITE);
    x.setTextSize(17);
    x.setTypeface(Typeface.DEFAULT_BOLD);
    GradientDrawable g = new GradientDrawable();
    g.setColor(colore);
    g.setCornerRadius(dp(12));
    x.setBackground(g);
    x.setOnClickListener(cl);
    return x;
  }
  LinearLayout.LayoutParams lp(int w, int hh, float peso) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, hh, peso);
    p.setMargins(dp(3), dp(3), dp(3), dp(3));
    return p;
  }
  int dp(int x) { return Math.round(x * getResources().getDisplayMetrics().density); }

  void sceltaRuolo() {
    fermaGiro();
    LinearLayout l = colonna();
    l.addView(testo("VISUAL ROBOT " + BuildConfig.VERSION_NAME, 24, Color.WHITE));
    l.addView(testo("Che telefono è questo?", 18, Color.LTGRAY));
    l.addView(tasto("1 · VISUAL\n(il mio telefono: guardo e comando il robot)", Color.rgb(14, 124, 102), v -> { prefs.edit().putString("ruolo", "1").apply(); avvia(); }),
      lp(-1, dp(110), 0));
    l.addView(tasto("2 · ROBOT\n(il telefono che inserisce gli ordini)", Color.rgb(70, 70, 140), v -> { prefs.edit().putString("ruolo", "2").apply(); avvia(); }),
      lp(-1, dp(110), 0));
    setContentView(l);
  }

  // Ruolo 2 ROBOT (13/12/2026): apre il browser robot (BrowserActivity, copia di quello di APPINSTALL-X) con link e PIN delle impostazioni.
  boolean robotAperto = false;
  void ruoloRobot() {
    fermaGiro();
    if (prefs.getString("ponte", "").isEmpty() || prefs.getString("pin", "").isEmpty()) { impostazioni(); return; }
    LinearLayout l = colonna();
    l.addView(testo("VISUAL ROBOT · ruolo 2 ROBOT", 22, Color.WHITE));
    l.addView(testo("Questo telefono inserisce gli ordini. Il robot di APPINSTALL-X va fermato (resta di riserva): non devono lavorare tutti e due.", 16, Color.LTGRAY));
    l.addView(tasto("APRI IL ROBOT", Color.rgb(70, 70, 140), v -> apriRobot()), lp(-1, dp(72), 0));
    l.addView(tasto("Impostazioni (link e PIN)", Color.DKGRAY, v -> impostazioni()), lp(-1, dp(56), 0));
    l.addView(tasto("Cambia ruolo", Color.DKGRAY, v -> { prefs.edit().remove("ruolo").apply(); avvia(); }), lp(-1, dp(56), 0));
    setContentView(l);
    controllaAggiornamenti(false);
    if (!robotAperto) { robotAperto = true; h.postDelayed(this::apriRobot, 800); }
  }
  void apriRobot() {
    startActivity(new Intent(this, BrowserActivity.class).putExtra("ponte", prefs.getString("ponte", "")).putExtra("pin", prefs.getString("pin", ""))
      .putExtra("robot", true).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
  }
  // Accesso Google nel browser dell'app: i biscotti servono al ponte se il suo link non e aperto a tutti.
  void accediGoogle() {
    startActivity(new Intent(this, BrowserActivity.class).putExtra("url", "https://accounts.google.com/"));
  }

  void impostazioni() {
    fermaGiro();
    LinearLayout l = colonna();
    l.addView(testo("VISUAL ROBOT · collegamento", 22, Color.WHITE));
    l.addView(testo("Link del ponte ROBOT-X (te lo manda Claude in chat)", 15, Color.LTGRAY));
    EditText link = new EditText(this);
    link.setText(prefs.getString("ponte", ""));
    link.setTextColor(Color.WHITE);
    link.setHint("https://script.google.com/macros/s/.../exec");
    link.setHintTextColor(Color.GRAY);
    link.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
    l.addView(link);
    l.addView(testo("PIN del robot (lo stesso del ponte ROBOT-X)", 15, Color.LTGRAY));
    EditText pin = new EditText(this);
    pin.setText(prefs.getString("pin", ""));
    pin.setTextColor(Color.WHITE);
    pin.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    l.addView(pin);
    l.addView(tasto("SALVA", Color.rgb(14, 124, 102), v -> {
      String u = link.getText().toString().trim(), k = pin.getText().toString().trim();
      if (!u.matches("^https://script\\.google\\.com/macros/s/[A-Za-z0-9_-]+/exec$")) { toast("Link non valido: deve finire con /exec"); return; }
      if (k.isEmpty()) { toast("Manca il PIN"); return; }
      prefs.edit().putString("ponte", u).putString("pin", k).apply();
      avvia();
    }), lp(-1, dp(64), 0));
    l.addView(tasto("Accedi a Google (se il ponte lo chiede)", Color.DKGRAY, v -> accediGoogle()), lp(-1, dp(56), 0));
    l.addView(tasto("Cambia ruolo", Color.DKGRAY, v -> { prefs.edit().remove("ruolo").apply(); avvia(); }), lp(-1, dp(56), 0));
    setContentView(l);
  }

  // ---------- VISUAL ----------
  void visual() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setBackgroundColor(Color.rgb(10, 10, 10));
    riga = testo("collegamento...", 12, Color.LTGRAY);
    riga.setPadding(dp(8), dp(4), dp(8), 0);
    riga.setOnLongClickListener(v -> { impostazioni(); return true; });
    l.addView(riga);
    foto = new FotoView(this);
    foto.azioni = this;
    l.addView(foto, new LinearLayout.LayoutParams(-1, 0, 1f));
    prossimo = testo("", 15, Color.YELLOW);
    prossimo.setPadding(dp(8), dp(2), dp(8), dp(2));
    prossimo.setMaxLines(2);
    l.addView(prossimo);

    LinearLayout r1 = new LinearLayout(this);
    bPasso = tasto("PASSO\nSÌ", Color.rgb(160, 110, 0), v -> cambiaPasso());
    bAvanti = tasto("AVANTI ▶", Color.rgb(20, 140, 60), v -> manda("vavanti", new JSONObject(), "AVANTI"));
    bAvanti.setTextSize(22);
    r1.addView(bPasso, lp(0, dp(68), 1f));
    r1.addView(bAvanti, lp(0, dp(68), 2.2f));
    r1.addView(tasto("STOP", Color.rgb(170, 30, 30), v -> conferma("STOP: annulla tutti i comandi in coda del robot?", () -> manda("vstop", new JSONObject(), "STOP"))), lp(0, dp(68), 1f));
    l.addView(r1);

    LinearLayout r2 = new LinearLayout(this);
    int g = Color.rgb(50, 50, 60);
    r2.addView(tasto("▲", g, v -> scorri(true)), lp(0, dp(54), 1f));
    r2.addView(tasto("▼", g, v -> scorri(false)), lp(0, dp(54), 1f));
    r2.addView(tasto("⌨", g, v -> scrivi()), lp(0, dp(54), 1f));
    r2.addView(tasto("↵", g, v -> azione("invio", null)), lp(0, dp(54), 1f));
    r2.addView(tasto("↩", g, v -> azione("indietro", null)), lp(0, dp(54), 1f));
    r2.addView(tasto("⟳", g, v -> azione("ricarica", null)), lp(0, dp(54), 1f));
    r2.addView(tasto("⚙", g, v -> impostazioni()), lp(0, dp(54), 1f));
    l.addView(r2);
    setContentView(l);
    fotoId = "";
    avviaGiro();
    controllaAggiornamenti(false);
  }

  final Runnable giro = new Runnable() {
    @Override public void run() {
      if (!davanti || foto == null) return;
      chiediStato();
      h.postDelayed(this, OGNI_MS);
    }
  };
  void avviaGiro() { h.removeCallbacks(giro); if (davanti) h.post(giro); }
  void fermaGiro() { h.removeCallbacks(giro); foto = null; }

  JSONObject corpo(String cmd, JSONObject c) {
    try { c.put("cmd", cmd).put("k", prefs.getString("pin", "")).put("da", "visual"); } catch (Exception e) { }
    return c;
  }

  void chiediStato() {
    if (chiedo) return;
    chiedo = true;
    final String u = prefs.getString("ponte", "");
    JSONObject c = new JSONObject();
    try { c.put("ultima", fotoId); } catch (Exception e) { }
    final JSONObject cc = corpo("vstato", c);
    rete.execute(() -> {
      JSONObject r = Rete.post(u, cc, 30000);
      Bitmap bm = null;
      String f = r.optString("foto", "");
      if (!f.isEmpty()) {
        try { byte[] x = Base64.decode(f, Base64.DEFAULT); bm = BitmapFactory.decodeByteArray(x, 0, x.length); } catch (Exception e) { bm = null; }
      }
      final Bitmap b2 = bm;
      h.post(() -> { chiedo = false; mostra(r, b2); });
    });
  }

  void mostra(JSONObject r, Bitmap b) {
    if (foto == null) return;
    if (!r.optBoolean("ok")) {
      riga.setText("Ponte: " + r.optString("msg", "errore") + "   (tieni premuto qui per il collegamento)");
      riga.setTextColor(Color.rgb(255, 120, 120));
      return;
    }
    riga.setTextColor(Color.LTGRAY);
    if (b != null) { foto.metti(b); fotoId = r.optString("fotoId", ""); }
    vw = r.optInt("vw", 0);
    vh = r.optInt("vh", 0);
    JSONArray el = r.optJSONArray("elementi");
    if (el != null) elementi = el;
    passo = r.optBoolean("passoAcceso", true);
    boolean attivo = r.optBoolean("passo", false);
    bPasso.setText(passo ? "PASSO\nSÌ" : "PASSO\nNO");
    bAvanti.setAlpha(attivo ? 1f : 0.45f);
    String ora = r.optString("ora", "");
    riga.setText("Foto " + (ora.length() >= 19 ? ora.substring(11, 19) : ora) + " · in coda " + r.optInt("coda") + " · ponte " + r.optString("versione")
      + (r.optBoolean("pw") ? " · PASSWORD: scrivila sul robot" : "") + (Aggiorna.stato.isEmpty() ? "" : " · " + Aggiorna.stato));
    JSONObject p = r.optJSONObject("prossimo");
    if (p == null) { prossimo.setText(attivo ? "Niente in coda: il robot aspetta." : "Niente in coda."); foto.bersaglio(null); return; }
    String n = p.optString("n", ""), t = p.optString("testo", "");
    prossimo.setText((p.optBoolean("inCorso") ? "Sta facendo: " : attivo && r.optBoolean("avanti") ? "AVANTI dato, parte: " : attivo ? "Prossimo (premi AVANTI): " : "Prossimo: ")
      + p.optString("cmd") + (n.isEmpty() ? "" : " " + n) + (t.isEmpty() ? "" : " \"" + (t.length() > 60 ? t.substring(0, 60) + "…" : t) + "\"") + "  [" + p.optString("id") + "]");
    foto.bersaglio(bersaglio(p.optJSONObject("bersaglio")));
  }

  // Bersaglio dal ponte: {punto:[fx,fy]} oppure elemento {x,y,w,h} in px della pagina -> frazioni della foto (servono vw e vh).
  float[] bersaglio(JSONObject b) {
    if (b == null) return null;
    JSONArray pt = b.optJSONArray("punto");
    if (pt != null) return new float[] { (float) pt.optDouble(0), (float) pt.optDouble(1), 0, 0 };
    if (vw <= 0 || vh <= 0) return null;
    return new float[] { b.optInt("x") / (float) vw, b.optInt("y") / (float) vh, b.optInt("w") / (float) vw, b.optInt("h") / (float) vh };
  }

  void cambiaPasso() {
    JSONObject c = new JSONObject();
    try { c.put("on", !passo); } catch (Exception e) { }
    passo = !passo;
    bPasso.setText(passo ? "PASSO\nSÌ" : "PASSO\nNO");
    manda("vpasso", c, passo ? "Passo passo acceso" : "Passo passo spento: il robot va da solo");
  }

  @Override
  public void tocco(float fx, float fy) {
    String sotto = testoSotto(fx, fy);
    Runnable vai = () -> azione("tocca", new float[] { fx, fy });
    if (sotto.matches(PERICOLO)) conferma("Toccare \"" + sotto + "\" sul robot?", vai);
    else vai.run();
  }
  @Override
  public void scorri(boolean su) { azione("scorri", su ? new float[] { 1 } : new float[] { 0 }); }

  // Testo dell'elemento piu piccolo sotto il punto (per chiedere conferma prima di Elimina, cestino, Stampa).
  String testoSotto(float fx, float fy) {
    if (vw <= 0 || vh <= 0) return "";
    float x = fx * vw, y = fy * vh, area = Float.MAX_VALUE;
    String t = "";
    for (int i = 0; i < elementi.length(); i++) {
      JSONObject e = elementi.optJSONObject(i);
      if (e == null) continue;
      int ex = e.optInt("x"), ey = e.optInt("y"), ew = e.optInt("w"), eh = e.optInt("h");
      if (x >= ex && x <= ex + ew && y >= ey && y <= ey + eh && ew * (float) eh < area) { area = ew * (float) eh; t = e.optString("t", ""); }
    }
    return t;
  }

  void scrivi() {
    EditText e = new EditText(this);
    e.setHint("testo da scrivere nel campo toccato");
    new AlertDialog.Builder(this).setTitle("Scrivi sul robot").setMessage("Prima tocca il campo nella foto.").setView(e)
      .setPositiveButton("Scrivi + Invio", (d, w) -> { azioneTesto(e.getText().toString()); azione("invio", null); })
      .setNeutralButton("Scrivi", (d, w) -> azioneTesto(e.getText().toString()))
      .setNegativeButton("Annulla", null).show();
  }

  void azioneTesto(String t) {
    if (t.isEmpty()) return;
    JSONObject c = new JSONObject();
    try { c.put("azione", "scrivi").put("testo", t); } catch (Exception e) { }
    manda("vazione", c, "Scrivo...");
  }

  void azione(String a, float[] v) {
    JSONObject c = new JSONObject();
    try {
      c.put("azione", a);
      if ("tocca".equals(a)) c.put("x", v[0]).put("y", v[1]);
      if ("scorri".equals(a)) c.put("dir", v[0] > 0 ? "su" : "giu");
    } catch (Exception e) { }
    manda("vazione", c, null);
  }

  // Azioni in fila (una alla volta, nell'ordine dei tocchi); poi si chiede subito lo stato.
  void manda(String cmd, JSONObject c, String ok) {
    final String u = prefs.getString("ponte", "");
    final JSONObject cc = corpo(cmd, c);
    azioni.execute(() -> {
      JSONObject r = Rete.post(u, cc, 30000);
      h.post(() -> {
        if (!r.optBoolean("ok")) toast(cmd + ": " + r.optString("msg", "errore"));
        else if (ok != null) toast(ok);
        chiediStato();
      });
    });
  }

  void conferma(String domanda, Runnable si) {
    new AlertDialog.Builder(this).setMessage(domanda).setPositiveButton("Sì", (d, w) -> si.run()).setNegativeButton("No", null).show();
  }

  void controllaAggiornamenti(boolean forza) {
    rete.execute(() -> { String s = Aggiorna.controlla(getApplicationContext(), forza); if (!s.isEmpty()) h.post(() -> toast(s)); });
  }

  void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show(); }

  @Override
  protected void onResume() {
    super.onResume();
    davanti = true;
    if (foto != null) avviaGiro();
  }

  @Override
  protected void onPause() {
    davanti = false;
    h.removeCallbacks(giro);
    super.onPause();
  }

  @Override
  protected void onDestroy() {
    rete.shutdownNow();
    azioni.shutdownNow();
    super.onDestroy();
  }

  @Override
  public void onBackPressed() {
    if (foto == null && !prefs.getString("ponte", "").isEmpty() && "1".equals(prefs.getString("ruolo", ""))) { visual(); return; }
    super.onBackPressed();
  }
}
