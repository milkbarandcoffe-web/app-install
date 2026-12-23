// SERVER-STAMPA - idea e sviluppo by Daniel Zavan
// 23/12/2026 (Daniel: "un altro APK che pensa solo ed esclusivamente alla stampa"): resta in ascolto di PRINT-X e manda i biglietti di
// ORDINI-X alla stampante in rete. Non dipende dal robot: va su qualunque Android che raggiunge la stampante.
// Quattro fili separati, nessuno aspetta gli altri: ascolto (PRINT-X), stampa (stampante), esiti (PRINT-X), giro ogni minuto (stato e copia nel foglio).
package com.dz.stampa;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class Servizio extends Service {
  static final String TAG = "STAMPA", CANALE = "stampa";
  static volatile Servizio vivo;
  // Per la pagina dell'app
  static volatile String stato = "", ultimo = "", stampante = "";
  static volatile boolean collegato, errore;

  Memoria mem;
  volatile boolean finito;
  final Set<String> inMano = ConcurrentHashMap.newKeySet();
  final ExecutorService stampa = Executors.newSingleThreadExecutor();
  final ScheduledExecutorService esiti = Executors.newSingleThreadScheduledExecutor(), giro = Executors.newSingleThreadScheduledExecutor();
  Thread ascolto;
  PowerManager.WakeLock sveglio;
  WifiManager.WifiLock wifi;

  static void avvia(Context c) {
    if (new Memoria(c).chiave().isEmpty()) return;
    try { c.startForegroundService(new Intent(c, Servizio.class)); }
    catch (Exception e) { Log.w(TAG, "non parte: " + e); }
  }

  @Override public IBinder onBind(Intent i) { return null; }

  @Override
  public int onStartCommand(Intent i, int fl, int id) {
    try { davanti(); }
    catch (Exception e) { Log.w(TAG, "servizio non partito: " + e); stopSelf(); return START_NOT_STICKY; }
    prossimaSveglia();
    if (ascolto != null) return START_STICKY;
    mem = new Memoria(this);
    if (mem.chiave().isEmpty()) { stopSelf(); return START_NOT_STICKY; }
    vivo = this;
    sveglio = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "stampa:ascolto");
    sveglio.acquire();
    wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "stampa:wifi");
    wifi.acquire();
    ascolto = new Thread(this::ascolta, "ascolto");
    ascolto.start();
    esiti.scheduleWithFixedDelay(this::mandaEsiti, 1, 15, TimeUnit.SECONDS);
    giro.scheduleWithFixedDelay(this::minuto, 20, 60, TimeUnit.SECONDS);
    Log.i(TAG, "in ascolto, versione " + BuildConfig.VERSION_NAME);
    return START_STICKY;
  }

  void davanti() {
    NotificationManager nm = getSystemService(NotificationManager.class);
    nm.createNotificationChannel(new NotificationChannel(CANALE, "Stampa dei biglietti", NotificationManager.IMPORTANCE_LOW));
    if (Build.VERSION.SDK_INT >= 29) startForeground(1, avviso(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
    else startForeground(1, avviso());
  }
  Notification avviso() {
    return new Notification.Builder(this, CANALE).setSmallIcon(R.drawable.ic_fg).setOngoing(true).setContentTitle(stato.isEmpty() ? "In ascolto" : stato).setContentText(ultimo)
      .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build();
  }
  void dici(String s, boolean ko) {
    errore = ko;
    if (s.equals(stato)) return;
    stato = s;
    if (!finito) getSystemService(NotificationManager.class).notify(1, avviso());
  }

  // Se Android chiude il servizio, tra 15 minuti al massimo riparte (Avvio).
  void prossimaSveglia() {
    PendingIntent p = PendingIntent.getBroadcast(this, 0, new Intent(this, Avvio.class).setAction(Avvio.SVEGLIA), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 15 * 60 * 1000L, p);
  }

  void ascolta() {
    int falliti = 0;
    while (!finito) {
      long pausa;
      try {
        JSONObject r = Posta.chiedi("api", "srvpending", "k", mem.chiave(), "mano", String.join(",", inMano), "v", BuildConfig.VERSION_NAME, "nome", nome());
        if (r.optBoolean("scollegato")) { scollega(); return; }
        if (!r.optBoolean("ok")) throw new Exception(r.optString("msg", "risposta non valida"));
        falliti = 0;
        collegato = true;
        leggiStampante(r.optJSONObject("stampante"));
        JSONArray a = r.optJSONArray("jobs");
        for (int i = 0; a != null && i < a.length(); i++) prendi(a.getJSONObject(i));
        boolean attivo = r.optBoolean("attivo", true);
        if (inMano.isEmpty()) dici(r.optBoolean("pausa") ? "Stampa in pausa" : !attivo ? "In riserva: stampa un altro" : "In ascolto", false);
        pausa = attivo ? 200 : 10000;   // tocca a noi: PRINT-X risponde appena arriva un biglietto, si richiede subito
      } catch (Exception e) {
        collegato = false;
        falliti++;
        if (falliti > 2) dici("PRINT-X non raggiungibile", true);   // una risposta persa ogni tanto e normale
        Log.w(TAG, "ascolto: " + e.getMessage());
        pausa = attesa(falliti);
      }
      try { Thread.sleep(pausa); } catch (InterruptedException e) { return; }
    }
  }
  static long attesa(int falliti) { return Math.min(30000, 1000L << Math.min(falliti, 5)); }

  void prendi(JSONObject j) {
    String id = j.optString("id");
    if (id.isEmpty() || !inMano.add(id)) return;
    stampa.execute(() -> {
      String nome = j.optJSONObject("dati") == null ? "" : j.optJSONObject("dati").optString("nome");
      boolean ok = true;
      String msg = "stampata dal server";
      try {
        if (mem.uscito(id)) msg = "gia stampata dal server";   // l'esito di prima si era perso: niente secondo biglietto
        else {
          dici("Stampo " + nome, false);
          Stampa.comanda(j);
          mem.segnaUscito(id);
          ultimo = ora() + " " + nome;
        }
        dici("In ascolto", false);
      } catch (Exception e) {
        ok = false;
        msg = String.valueOf(e.getMessage());
        ultimo = ora() + " NON USCITO: " + nome;
        dici("Stampante non raggiungibile", true);
        Log.w(TAG, msg);
      }
      try { mem.esito(id, ok, msg); } catch (Exception e) { Log.w(TAG, "esito: " + e); }
      esiti.execute(this::mandaEsiti);
    });
  }

  // Gli esiti restano nel telefono finche PRINT-X non li ha presi.
  void mandaEsiti() {
    try {
      for (JSONArray a = mem.esiti(); a.length() > 0 && !finito; a = mem.esiti()) {
        JSONObject e = a.getJSONObject(0);
        String msg = e.optString("msg");
        JSONObject r = Posta.chiedi("api", "srvdone", "k", mem.chiave(), "id", e.optString("id"), "ok", e.optBoolean("ok") ? "1" : "0", "msg", msg.length() > 200 ? msg.substring(0, 200) : msg);
        if (!r.optBoolean("ok")) return;
        mem.primoMandato();
        inMano.remove(e.optString("id"));
      }
    } catch (Exception e) { Log.w(TAG, "esiti: " + e.getMessage()); }
  }

  void minuto() {
    try { leggiStampante(Posta.chiedi("api", "srvgiro", "k", mem.chiave(), "v", BuildConfig.VERSION_NAME, "nome", nome()).optJSONObject("stampante")); }
    catch (Exception e) { Log.w(TAG, "giro: " + e.getMessage()); }
  }

  void leggiStampante(JSONObject s) {
    if (s != null) stampante = s.optString("ip") + (s.optString("wifi").isEmpty() ? "" : " su " + s.optString("wifi")) + (s.optLong("giu") > 0 ? "\nNON RISPONDE" : "");
  }
  static String nome() { return Build.MODEL; }
  static String ora() { return new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ITALY).format(new java.util.Date()); }

  // Collegato un altro telefono, o SCOLLEGA dalla pagina BIGLIETTI.
  void scollega() {
    mem.chiave("");
    dici("Scollegato", true);
    stopSelf();
  }

  @Override
  public void onDestroy() {
    finito = true;
    collegato = false;
    if (vivo == this) vivo = null;
    if (ascolto != null) ascolto.interrupt();
    stampa.shutdown();       // quello che sta uscendo finisce
    esiti.shutdown();
    giro.shutdownNow();
    if (sveglio != null && sveglio.isHeld()) sveglio.release();
    if (wifi != null && wifi.isHeld()) wifi.release();
    super.onDestroy();
  }
}
