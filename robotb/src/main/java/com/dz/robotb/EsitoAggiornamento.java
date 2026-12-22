package com.dz.robotb;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.SystemClock;
import android.widget.Toast;

// Esito dell'installazione dell'APK nuovo. Se Android vuole il tocco su "Installa" apre la sua finestra di conferma.
public class EsitoAggiornamento extends BroadcastReceiver {
  @Override
  @SuppressWarnings("deprecation")
  public void onReceive(Context ctx, Intent it) {
    int st = it.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
    if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
      Intent conferma = Build.VERSION.SDK_INT >= 33
          ? it.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class)
          : (Intent) it.getParcelableExtra(Intent.EXTRA_INTENT);
      if (conferma == null) return;
      if (Guardiano.attivo != null) Guardiano.attivo.premiFino = SystemClock.elapsedRealtime() + 2 * 60 * 1000L;
      conferma.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      try { ctx.startActivity(conferma); } catch (Exception e) { Aggiorna.stato = "tocca Aggiorna: Android chiede la conferma"; }
    } else if (st == PackageInstaller.STATUS_SUCCESS) {
      Aggiorna.stato = "aggiornata";
    } else {
      String m = it.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
      Aggiorna.stato = "aggiornamento non riuscito" + (m != null ? ": " + m : "");
      try { Toast.makeText(ctx, "ROBOT CONTROLLORE: " + Aggiorna.stato, Toast.LENGTH_LONG).show(); } catch (Exception e) { }
    }
  }
}
