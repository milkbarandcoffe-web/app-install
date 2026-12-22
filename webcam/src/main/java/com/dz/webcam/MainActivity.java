// Pagina di ROBOT WEBCAM: dice se e pronta e chiede i permessi, uno alla volta.
package com.dz.webcam;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

public class MainActivity extends Activity {
  TextView testo;
  Button tasto;

  @Override
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setGravity(Gravity.CENTER);
    l.setPadding(60, 60, 60, 60);
    testo = new TextView(this);
    testo.setTextColor(Color.WHITE);
    testo.setTextSize(20);
    testo.setGravity(Gravity.CENTER);
    l.addView(testo);
    tasto = new Button(this);
    tasto.setText("Dai i permessi");
    tasto.setOnClickListener(v -> chiedi());
    l.addView(tasto);
    setContentView(l);
  }

  @Override protected void onResume() { super.onResume(); mostra(); }
  @Override public void onRequestPermissionsResult(int n, String[] p, int[] e) { mostra(); }

  void chiedi() {
    ArrayList<String> p = new ArrayList<>();
    if (!Permessi.fotocamera(this)) p.add(Manifest.permission.CAMERA);
    if (!Permessi.microfono(this)) p.add(Manifest.permission.RECORD_AUDIO);
    if (Build.VERSION.SDK_INT >= 33 && !Permessi.ha(this, Manifest.permission.POST_NOTIFICATIONS)) p.add(Manifest.permission.POST_NOTIFICATIONS);
    if (!p.isEmpty()) requestPermissions(p.toArray(new String[0]), 1);
    else if (!Permessi.scritta(this)) startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
  }

  void mostra() {
    boolean f = Permessi.fotocamera(this), m = Permessi.microfono(this), s = Permessi.scritta(this);
    testo.setText("ROBOT WEBCAM " + BuildConfig.VERSION_NAME + "\n\n"
      + (f ? "✓" : "✗") + " Fotocamera\n" + (m ? "✓" : "✗") + " Microfono\n" + (s ? "✓" : "✗") + " Scritta sopra le altre app\n\n"
      + (Occhio.acceso ? "ACCESA adesso" : f && m && s ? "Pronta. Si accende dalla scheda ROBOT > WEBCAM." : "Mancano dei permessi.") + "\n");
    tasto.setVisibility(f && m && s ? android.view.View.GONE : android.view.View.VISIBLE);
  }
}
