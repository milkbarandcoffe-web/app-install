// Aperta dal ROBOT CONTROLLORE con link di ORDINI-X e gettone di questa visione. Android lascia accendere fotocamera e microfono solo a
// un'app che si vede: questa pagina compare, fa partire il servizio Occhio e si chiude da sola (torna davanti il browser del robot).
package com.dz.webcam;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.widget.TextView;

public class Accendi extends Activity {
  static final long CHIUDI_MS = 1500;
  boolean fatto;

  @Override
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    TextView t = new TextView(this);
    t.setText("WEBCAM");
    t.setTextColor(Color.WHITE);
    t.setTextSize(24);
    t.setGravity(Gravity.CENTER);
    setContentView(t);
  }

  @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); fatto = false; }

  @Override
  protected void onResume() {
    super.onResume();
    if (fatto) return;
    fatto = true;
    String url = getIntent().getStringExtra("url"), gettone = getIntent().getStringExtra("gettone");
    if (url == null || gettone == null || !url.matches(BuildConfig.SERVER)) { Log.w(Occhio.TAG, "link non valido"); finish(); return; }
    // Il servizio parte anche senza permessi quando puo: serve a dire alla pagina di Daniel che cosa manca.
    String manca = Permessi.manca(this);
    if (!manca.isEmpty()) new Thread(() -> new Posta(url, gettone).errore(manca)).start();
    else startForegroundService(new Intent(this, Occhio.class).putExtra("url", url).putExtra("gettone", gettone));
    getWindow().getDecorView().postDelayed(this::finish, CHIUDI_MS);
  }
}
