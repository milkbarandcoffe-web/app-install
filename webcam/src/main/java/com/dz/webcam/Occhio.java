// ROBOT WEBCAM - idea e sviluppo by Daniel Zavan
// 22/12/2026 (Daniel: "se devo controllare la lievitazione metto il robot vicino all'ancella e guardo in diretta"; "sentire i rumori, se i
// frigoriferi non vanno bene"). App a parte: se si blocca, robot browser e robot controllore vanno avanti.
// Una foto ogni 5 secondi e, se la pagina ascolta, il suono a pezzi di 4 secondi. Si spegne quando la pagina si chiude (lo dice ORDINI-X
// nella risposta), dopo 11 minuti, se la rete manca da 40 secondi o se il telefono scalda. Niente viene salvato sul telefono.
package com.dz.webcam;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class Occhio extends Service {
  static final String TAG = "WEBCAM", CANALE = "webcam";
  static final long OGNI_MS = 5000, MASSIMO_MS = 11 * 60000L, SENZA_RETE_MS = 40000;
  static final int FOTO_MAX = 450000, CALDO = 450;     // byte; decimi di grado della batteria
  static volatile boolean acceso;
  final Handler h = new Handler(Looper.getMainLooper());
  final ExecutorService filoFoto = Executors.newSingleThreadExecutor(), filoAudio = Executors.newSingleThreadExecutor();
  final AtomicInteger inCoda = new AtomicInteger();    // pezzi audio non ancora mandati
  volatile Posta posta;
  volatile boolean mandando, finito;
  volatile long arrivata;                              // ultima risposta di ORDINI-X (elapsedRealtime)
  volatile String guasto = "";
  long da;
  int nFoto, nAudio;
  Fotocamera foto;
  Orecchio orecchio;
  TextView scritta;

  @Override public IBinder onBind(Intent i) { return null; }

  @Override
  public int onStartCommand(Intent i, int f, int id) {
    try { davanti(); }
    catch (Exception e) {                              // Android dice no: pagina non piu davanti o permesso tolto
      Log.w(TAG, "servizio non partito: " + e);
      if (i != null) { Posta p = new Posta(i.getStringExtra("url"), i.getStringExtra("gettone")); new Thread(() -> p.errore("Android non lascia accendere la fotocamera")).start(); }
      stopSelf();
      return START_NOT_STICKY;
    }
    if (i == null) { stopSelf(); return START_NOT_STICKY; }
    posta = new Posta(i.getStringExtra("url"), i.getStringExtra("gettone"));
    da = arrivata = SystemClock.elapsedRealtime();
    if (foto != null) return START_NOT_STICKY;         // gia accesa: cambia solo la visione (gettone nuovo)
    acceso = true;
    mostraScritta();
    foto = new Fotocamera(this, new Fotocamera.Ascolta() {
      @Override public void foto(byte[] b) { guasto = ""; mandaFoto(b); }
      @Override public void errore(String e) { guasto = e; mandaFoto(null); }
    });
    h.postDelayed(this::giro, 1500);                   // il tempo di regolare luce e fuoco
    Log.i(TAG, "accesa, versione " + BuildConfig.VERSION_NAME);
    return START_NOT_STICKY;
  }

  void davanti() {
    NotificationManager nm = getSystemService(NotificationManager.class);
    nm.createNotificationChannel(new NotificationChannel(CANALE, "Webcam accesa", NotificationManager.IMPORTANCE_LOW));
    Notification n = new Notification.Builder(this, CANALE).setSmallIcon(R.drawable.ic_fg).setContentTitle("WEBCAM ACCESA").setOngoing(true).build();
    startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA | (Permessi.microfono(this) ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE : 0));
  }

  // Scritta piccola e fissa in alto: chi e li sa che la webcam guarda (e se ascolta). Tiene anche acceso lo schermo, cosi si vede sempre.
  // Un po' trasparente: sotto una finestra piena Android ignora i tocchi del robot controllore.
  void mostraScritta() {
    scritta = new TextView(this);
    scritta.setTextColor(Color.WHITE);
    scritta.setTextSize(11);
    scritta.setPadding(16, 4, 16, 4);
    scritta.setBackgroundColor(0xFFC62828);
    WindowManager.LayoutParams p = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
      PixelFormat.TRANSLUCENT);
    p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
    p.alpha = 0.78f;
    scriviScritta();
    getSystemService(WindowManager.class).addView(scritta, p);
  }
  void scriviScritta() { if (scritta != null) scritta.setText(orecchio != null ? "WEBCAM E MICROFONO ACCESI" : "WEBCAM ACCESA"); }

  void giro() {
    if (finito) return;
    long ora = SystemClock.elapsedRealtime();
    if (ora - da > MASSIMO_MS) { spegni("tempo finito"); return; }
    if (ora - arrivata > SENZA_RETE_MS) { spegni("ORDINI-X non risponde"); return; }
    if (temperatura() >= CALDO) { Posta p = posta; new Thread(() -> p.errore("telefono caldo: webcam spenta")).start(); spegni("telefono caldo"); return; }
    if (!mandando) { if (guasto.isEmpty()) foto.scatta(); else mandaFoto(null); }
    h.postDelayed(this::giro, OGNI_MS);
  }

  int temperatura() {
    Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    return b == null ? 0 : b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
  }

  // Senza foto (fotocamera guasta) manda lo stesso il motivo e chiede se la pagina e ancora aperta.
  void mandaFoto(byte[] jpeg) {
    if (finito || mandando) return;
    mandando = true;
    filoFoto.execute(() -> {
      try {
        JSONObject o = new JSONObject().put("mic", orecchio != null).put("err", guasto);
        if (jpeg != null) o.put("n", ++nFoto).put("foto", Base64.encodeToString(leggera(jpeg), Base64.NO_WRAP));
        ascolta(posta.manda(o));
      } catch (Exception e) { Log.w(TAG, "foto non mandata: " + e);
      } finally { mandando = false; }
    });
  }
  static byte[] leggera(byte[] b) {
    if (b.length <= FOTO_MAX) return b;
    BitmapFactory.Options o = new BitmapFactory.Options();
    o.inJustDecodeBounds = true;
    BitmapFactory.decodeByteArray(b, 0, b.length, o);
    o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(o.outWidth, o.outHeight) / 1280));
    o.inJustDecodeBounds = false;
    Bitmap m = BitmapFactory.decodeByteArray(b, 0, b.length, o);
    android.graphics.Matrix g = new android.graphics.Matrix();
    g.postRotate(rotazione(b));                        // ricompressa, la foto perde il verso scritto nell'EXIF
    m = Bitmap.createBitmap(m, 0, 0, m.getWidth(), m.getHeight(), g, true);
    ByteArrayOutputStream x = new ByteArrayOutputStream();
    m.compress(Bitmap.CompressFormat.JPEG, 55, x);
    return x.toByteArray();
  }
  static int rotazione(byte[] b) {
    try {
      int v = new android.media.ExifInterface(new java.io.ByteArrayInputStream(b)).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
      return v == 6 ? 90 : v == 3 ? 180 : v == 8 ? 270 : 0;
    } catch (Exception e) { return 0; }
  }

  void mandaAudio(byte[] p) {
    if (finito || inCoda.get() >= 3) return;           // rete lenta: meglio saltare un pezzo che restare indietro
    inCoda.incrementAndGet();
    filoAudio.execute(() -> {
      try { ascolta(posta.manda(new JSONObject().put("n", ++nAudio).put("audio", Base64.encodeToString(p, Base64.NO_WRAP)))); }
      catch (Exception e) { Log.w(TAG, "audio non mandato: " + e); }
      finally { inCoda.decrementAndGet(); }
    });
  }

  // Risposta di ORDINI-X: vai = la pagina e ancora aperta; luce, davanti, ascolto = tasti della pagina.
  void ascolta(JSONObject r) {
    if (r == null) return;
    arrivata = SystemClock.elapsedRealtime();
    boolean vai = r.optBoolean("ok") && r.optBoolean("vai"), sente = r.optBoolean("ascolto");
    h.post(() -> {
      if (finito) return;
      if (!vai) { spegni("pagina chiusa"); return; }
      foto.imposta(r.optBoolean("davanti"), r.optBoolean("luce"));
      if (orecchio != null && !orecchio.isAlive()) orecchio = null;
      if (sente && orecchio == null && Permessi.microfono(this)) { orecchio = new Orecchio(this, this::mandaAudio); scriviScritta(); orecchio.start(); }
      if (!sente && orecchio != null) { orecchio.fermo = true; orecchio = null; }
      scriviScritta();
    });
  }

  void spegni(String perche) {
    if (finito) return;
    finito = true;
    Log.i(TAG, "spenta: " + perche);
    stopSelf();
  }

  @Override
  public void onDestroy() {
    finito = true;
    acceso = false;
    h.removeCallbacksAndMessages(null);
    if (orecchio != null) orecchio.fermo = true;
    if (foto != null) foto.chiudi();
    if (scritta != null) getSystemService(WindowManager.class).removeView(scritta);
    filoFoto.shutdown();
    filoAudio.shutdown();
    super.onDestroy();
  }
}
