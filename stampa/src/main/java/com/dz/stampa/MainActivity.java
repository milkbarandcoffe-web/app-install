// Pagina di SERVER-STAMPA: collegamento col codice, permessi, che cosa sta facendo. La coda si gestisce da PRINT-X, pagina BIGLIETTI.
package com.dz.stampa;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

public class MainActivity extends Activity {
  TextView testo, nota;
  EditText codice;
  Button collega, permessi;
  final Runnable giro = this::mostra;

  @Override
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setGravity(Gravity.CENTER);
    int m = (int) (24 * getResources().getDisplayMetrics().density);
    l.setPadding(m, m, m, m);
    testo = scritta(20); l.addView(testo);
    codice = new EditText(this);
    codice.setInputType(InputType.TYPE_CLASS_NUMBER);
    codice.setFilters(new InputFilter[] {new InputFilter.LengthFilter(6)});
    codice.setHint("CODICE");
    codice.setTextSize(26);
    codice.setGravity(Gravity.CENTER);
    l.addView(codice);
    collega = tasto("COLLEGA", v -> collega()); l.addView(collega);
    permessi = tasto("DAI I PERMESSI", v -> chiedi()); l.addView(permessi);
    nota = scritta(15); l.addView(nota);
    ScrollView s = new ScrollView(this);
    s.setFillViewport(true);
    s.setFitsSystemWindows(true);
    s.addView(l);
    setContentView(s);
  }
  TextView scritta(int sp) { TextView t = new TextView(this); t.setTextColor(Color.WHITE); t.setTextSize(sp); t.setGravity(Gravity.CENTER); return t; }
  Button tasto(String t, View.OnClickListener f) { Button b = new Button(this); b.setText(t); b.setOnClickListener(f); return b; }

  @Override protected void onResume() { super.onResume(); Servizio.avvia(this); mostra(); }
  @Override protected void onPause() { super.onPause(); testo.removeCallbacks(giro); }
  @Override public void onRequestPermissionsResult(int n, String[] p, int[] e) { mostra(); if (!batteria()) chiedi(); }

  boolean notifiche() { return Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED; }
  boolean batteria() { return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()); }

  @SuppressLint("BatteryLife")   // deve restare acceso sempre: e il suo unico lavoro
  void chiedi() {
    if (!notifiche() && !negate) { negate = true; requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1); }
    else if (!batteria()) startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
    else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
  }
  boolean negate;

  void collega() {
    String c = codice.getText().toString().trim();
    if (c.length() != 6) { nota.setText("Il codice ha 6 cifre."); return; }
    collega.setEnabled(false);
    nota.setText("Collego...");
    new Thread(() -> {
      String err = "";
      try {
        JSONObject r = Posta.chiedi("api", "collega", "codice", c);
        if (r.optString("k").isEmpty()) throw new Exception(r.optString("msg", "risposta non valida"));
        new Memoria(this).chiave(r.getString("k"));
      } catch (Exception e) { err = String.valueOf(e.getMessage()); }
      String e = err;
      runOnUiThread(() -> {
        collega.setEnabled(true);
        nota.setText(e);
        if (!e.isEmpty()) return;
        codice.setText("");
        Servizio.avvia(this);
        mostra();
        if (!batteria()) chiedi();
      });
    }).start();
  }

  void mostra() {
    testo.removeCallbacks(giro);
    boolean k = !new Memoria(this).chiave().isEmpty(), perm = notifiche() && batteria();
    testo.setText("SERVER-STAMPA " + BuildConfig.VERSION_NAME + "\n\n" + (k
      ? (Servizio.errore ? "✗ " : "✓ ") + (Servizio.stato.isEmpty() ? "Mi collego..." : Servizio.stato) + (Servizio.stampante.isEmpty() ? "" : "\n\nStampante " + Servizio.stampante)
        + (Servizio.ultimo.isEmpty() ? "" : "\n\nUltimo: " + Servizio.ultimo) + "\n"
      : "Prendi il codice in PRINT-X, pagina BIGLIETTI, tasto col telefono.\n"));
    codice.setVisibility(k ? View.GONE : View.VISIBLE);
    collega.setVisibility(k ? View.GONE : View.VISIBLE);
    permessi.setVisibility(k && !perm ? View.VISIBLE : View.GONE);
    testo.postDelayed(giro, 1000);
  }
}
