// Pagina del ROBOT CONTROLLORE: dice se e acceso e cosa vede, e apre l'impostazione da attivare.
package com.dz.robotb;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
  final Handler h = new Handler(Looper.getMainLooper());
  TextView testo;
  final Runnable giro = new Runnable() { @Override public void run() { mostra(); h.postDelayed(this, 2000); } };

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
    Button x = new Button(this);
    x.setText("Apri Accessibilità");
    x.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
    l.addView(x);
    setContentView(l);
  }
  @Override protected void onResume() { super.onResume(); h.post(giro); }
  @Override protected void onPause() { h.removeCallbacks(giro); super.onPause(); }

  void mostra() {
    Guardiano g = Guardiano.attivo;
    String t = "ROBOT CONTROLLORE " + BuildConfig.VERSION_NAME + "\n\n";
    if (g == null) t += "SPENTO\nAccessibilità > ROBOT CONTROLLORE > attiva\n\n";
    else {
      Sorveglia.Segni s = g.segni;
      t += "ACCESO\nRobot browser " + g.versioneBrowser + ": " + (!s.risponde ? "non risponde" : !s.robot ? "non in modalità robot" : !s.aperto ? "chiuso" : s.lavora ? "lavora" : "libero")
        + (g.nota.isEmpty() ? "" : "\nUltimo intervento: " + g.nota) + "\n\n";
    }
    testo.setText(t);
  }
}
