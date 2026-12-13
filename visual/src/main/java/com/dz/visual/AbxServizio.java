// MAGICBROWSER-X dentro APPINSTALL-X - idea e sviluppo by Daniel Zavan
// 06/12/2026 (richiesta utente: "deve funzionare anche quando sono in chat"): modalita chiuso.
// Servizio in primo piano acceso finche CONDIVIDI e attivo: tiene vivo APPINSTALL-X (Android non lo congela in secondo piano)
// cosi il browser continua a eseguire i comandi di Claude anche se Daniel e in un'altra app. Notifica fissa con STOP e APRI.
// Il browser vero resta in BrowserActivity: se Daniel lo chiude (✕ o lo toglie dalle app recenti) il servizio si spegne.
// 11/12/2026 (richiesta utente: telefono ROBOT sempre in carica a schermo spento): in modalita robot la sveglia non scade
// (prima max 2 ore: dopo, di notte, le richieste della pagina restavano bloccate) e il Wi-Fi resta sveglio.
// 13/12/2026 (richiesta utente: dopo una sessione AnyDesk restava AnyDesk davanti e le foto del robot venivano grigie):
// in modalita robot ogni 30 s controlla; se il browser e fuori da almeno 2 minuti e lo schermo e acceso, lo rimette davanti.
// Serve il permesso "mostra sopra le altre app" (tasto ⚙ del robot). I 2 minuti lasciano tempo per toccare le impostazioni.
package com.dz.visual;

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
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.os.IBinder;
import android.os.PowerManager;

public class AbxServizio extends Service {
  static final String CANALE = "abx", STOP = "com.dz.visualrobot.ABX_STOP";
  static final int ID = 4711;
  PowerManager.WakeLock sveglia;
  WifiManager.WifiLock wifi;
  static final long DAVANTI_OGNI_MS = 30 * 1000L, DAVANTI_DOPO_MS = 2 * 60 * 1000L;
  final Handler h = new Handler(Looper.getMainLooper());
  boolean giroDavanti;
  final Runnable davanti = new Runnable() {
    @Override
    public void run() {
      rimettiDavanti();
      h.postDelayed(this, DAVANTI_OGNI_MS);
    }
  };

  void rimettiDavanti() {
    if (!robot(this) || BrowserActivity.attiva == null || BrowserActivity.davanti) return;
    if (SystemClock.elapsedRealtime() - BrowserActivity.fuoriDa < DAVANTI_DOPO_MS) return;
    if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) return;
    try { if (!((PowerManager) getSystemService(POWER_SERVICE)).isInteractive()) return; } catch (Exception e) { return; }
    try {
      startActivity(new Intent(this, BrowserActivity.class)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    } catch (Exception e) { /* Android non lo permette: resta dov'e */ }
  }

  static boolean robot(Context c) { return c.getSharedPreferences("abx", MODE_PRIVATE).getBoolean("robot", false); }

  static void accendi(Context c) {
    Intent i = new Intent(c, AbxServizio.class);
    try {
      if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    } catch (Exception e) { /* senza servizio il browser va lo stesso, solo in primo piano */ }
  }

  static void spegni(Context c) {
    try { c.stopService(new Intent(c, AbxServizio.class)); } catch (Exception e) { }
  }

  @Override
  public int onStartCommand(Intent in, int flags, int startId) {
    if (in != null && STOP.equals(in.getAction())) {
      BrowserActivity b = BrowserActivity.attiva;
      if (b != null) b.runOnUiThread(b::stop);
      stopSelf();
      return START_NOT_STICKY;
    }
    Notification n = notifica();
    if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
    else startForeground(ID, n);
    boolean rb = robot(this);
    if (sveglia == null) {
      // Schermo spento: il telefono non si addormenta mentre Claude lavora (max 2 ore, poi Android la toglie da solo; robot: senza scadenza).
      sveglia = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dxzapp:abx");
      sveglia.setReferenceCounted(false);
      if (rb) sveglia.acquire(); else sveglia.acquire(2 * 60 * 60 * 1000L);
    }
    if (rb && wifi == null) {
      try {
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        @SuppressWarnings("deprecation") int modo = WifiManager.WIFI_MODE_FULL_HIGH_PERF;
        wifi = wm.createWifiLock(modo, "dxzapp:robot");
        wifi.setReferenceCounted(false);
        wifi.acquire();
      } catch (Exception e) { wifi = null; }
    }
    if (rb && !giroDavanti) { giroDavanti = true; h.postDelayed(davanti, DAVANTI_OGNI_MS); }
    return START_NOT_STICKY;
  }

  @SuppressWarnings("deprecation")
  Notification notifica() {
    NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
    if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CANALE) == null)
      nm.createNotificationChannel(new NotificationChannel(CANALE, "MAGICBROWSER-X", NotificationManager.IMPORTANCE_LOW));
    int f = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
    PendingIntent apri = PendingIntent.getActivity(this, 1,
      new Intent(this, BrowserActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP), f);
    PendingIntent ferma = PendingIntent.getService(this, 2, new Intent(this, AbxServizio.class).setAction(STOP), f);
    Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CANALE) : new Notification.Builder(this);
    b.setSmallIcon(android.R.drawable.ic_menu_view)
      .setContentTitle(robot(this) ? "ROBOT-X al lavoro" : "VISUAL ROBOT condiviso con Claude")
      .setContentText(robot(this) ? "Telefono robot: lavora anche a schermo spento. Tienilo in carica." : "Funziona anche in secondo piano. Tocca per aprire il browser.")
      .setOngoing(true)
      .setContentIntent(apri)
      .addAction(new Notification.Action.Builder(null, "STOP", ferma).build())
      .addAction(new Notification.Action.Builder(null, "APRI", apri).build());
    if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
    return b.build();
  }

  @Override
  public void onDestroy() {
    h.removeCallbacks(davanti);
    giroDavanti = false;
    if (sveglia != null && sveglia.isHeld()) sveglia.release();
    sveglia = null;
    if (wifi != null && wifi.isHeld()) wifi.release();
    wifi = null;
    super.onDestroy();
  }

  @Override
  public IBinder onBind(Intent i) { return null; }
}
