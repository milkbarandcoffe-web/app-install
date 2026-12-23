// 22/12/2026 (Daniel: 2 APK separati, robot browser e robot controllore): segnale di vita del robot browser per il ROBOT CONTROLLORE
// (robotb/, com.dz.robotb). Risponde da un filo a parte: anche col filo principale bloccato dice da quanto tempo e fermo.
// Porta aperta solo alle app con la stessa firma (permesso com.dz.permission.ROBOT, livello signature).
package com.dz.install;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;

public class RobotStato extends ContentProvider {
  static final String PERMESSO = "com.dz.permission.ROBOT";

  @Override
  public Bundle call(String metodo, String arg, Bundle extra) {
    Context c = getContext();
    c.enforceCallingOrSelfPermission(PERMESSO, "solo il robot controllore");
    Guardiano.vistoControllore = SystemClock.elapsedRealtime();
    BrowserActivity b = BrowserActivity.attiva;
    Bundle r = new Bundle();
    if ("chiudi".equals(metodo)) {          // chiusura gentile: vale solo se il filo principale risponde
      if (b != null) b.runOnUiThread(b::finish);
      return r;
    }
    if ("aggiorna".equals(metodo)) { Aggiornamento.controlla(c, true); return r; }
    if ("aggiorna_controllore".equals(metodo)) { Aggiornamento.installaControllore(c); return r; }
    if ("installa_webcam".equals(metodo)) { Aggiornamento.installaWebcam(c); return r; }
    if ("sveglia".equals(metodo)) {         // 23/12/2026: sul Samsung lo schermo spento si accende solo da qui, non dal controllore
      long ms = extra == null ? 10000 : Math.max(1000, Math.min(60000, extra.getLong("ms", 10000)));
      if (b != null) b.runOnUiThread(() -> b.accendi(ms));
      return r;
    }
    if ("occupato".equals(metodo)) { r.putBoolean("occupato", b != null && (b.occupato() || b.allarmeSuona)); return r; }   // per i lampi: posso rispegnere lo schermo?
    if ("tocco".equals(metodo)) {           // dove il browser ha toccato per ultimo: il controllore lo segna nelle sue foto
      r.putLong("eta", SystemClock.elapsedRealtime() - BrowserActivity.toccoOra);
      r.putFloat("x", BrowserActivity.toccoX);
      r.putFloat("y", BrowserActivity.toccoY);
      return r;
    }
    if (!"stato".equals(metodo)) throw new IllegalArgumentException("metodo non previsto");

    SharedPreferences p = c.getSharedPreferences("abx", Context.MODE_PRIVATE);
    boolean robot = p.getBoolean("robot", false);
    if (robot) Aggiornamento.forseControlla(c, extra == null || extra.getBoolean("apkAuto", true));
    long ora = SystemClock.elapsedRealtime();
    r.putBoolean("robot", robot);
    r.putString("versione", Guardiano.versione(c));
    r.putBoolean("aggiorna", Aggiornamento.inCorso());
    r.putLong("conferma", Aggiornamento.confermaFino);
    r.putString("agg", Aggiornamento.stato);
    r.putBoolean("aperto", b != null);
    if (b != null) {
      r.putBoolean("condividi", b.condividi);
      r.putBoolean("lavora", b.eseguo);
      r.putLong("etaGiro", ora - BrowserActivity.vivoGiro);
      r.putLong("etaPagina", ora - BrowserActivity.vivoPagina);
      r.putLong("etaPonte", ora - BrowserActivity.vivoPonte);
    }
    if (robot) {
      String ponte = p.getString("ponte", "").trim();
      r.putString("ponte", ponte);
      r.putString("pin", p.getString("pin", "").trim());
      r.putString("dev", BrowserActivity.idTelefono(c));
      if (b != null && !ponte.isEmpty()) r.putString("biscotti", Guardiano.biscotti(ponte)); // solo a WebView gia avviata
    }
    return r;
  }

  @Override public boolean onCreate() { return true; }
  @Override public Cursor query(Uri u, String[] a, String b, String[] c, String d) { return null; }
  @Override public String getType(Uri u) { return null; }
  @Override public Uri insert(Uri u, ContentValues v) { return null; }
  @Override public int delete(Uri u, String a, String[] b) { return 0; }
  @Override public int update(Uri u, ContentValues v, String a, String[] b) { return 0; }
}
