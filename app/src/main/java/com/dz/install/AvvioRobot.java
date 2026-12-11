// ROBOT-X dentro APPINSTALL-X - idea e sviluppo by Daniel Zavan
// 11/12/2026 (richiesta utente: telefono vecchio dedicato agli ordini, sempre in carica): dopo un riavvio del telefono
// o un aggiornamento di APPINSTALL-X il browser in modalita robot si riapre da solo e riprende a lavorare (CONDIVIDI acceso).
// Da Android 10 un'app in secondo piano puo aprire una schermata solo col permesso "mostra sopra le altre app"
// (si da dal tasto ⚙ del robot). Senza permesso: niente, si riapre a mano da APPINSTALL-X.
package com.dz.install;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public class AvvioRobot extends BroadcastReceiver {
  @Override
  public void onReceive(Context c, Intent in) {
    String a = in == null ? "" : String.valueOf(in.getAction());
    if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
    SharedPreferences p = c.getSharedPreferences("abx", Context.MODE_PRIVATE);
    if (!p.getBoolean("robot", false) || p.getString("ponte", "").isEmpty() || p.getString("pin", "").isEmpty()) return;
    try {
      c.startActivity(new Intent(c, BrowserActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    } catch (Exception e) { /* senza permesso Android non la apre: si riapre a mano */ }
  }
}
