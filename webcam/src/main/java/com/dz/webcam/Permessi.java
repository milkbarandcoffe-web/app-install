// Permessi che servono alla webcam: li da Daniel una volta sola (MainActivity).
package com.dz.webcam;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;

final class Permessi {
  static boolean ha(Context c, String p) { return c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }
  static boolean fotocamera(Context c) { return ha(c, Manifest.permission.CAMERA); }
  static boolean microfono(Context c) { return ha(c, Manifest.permission.RECORD_AUDIO); }
  static boolean scritta(Context c) { return Settings.canDrawOverlays(c); }

  // Vuoto = si puo accendere. Senza la scritta sullo schermo non si accende niente: chi e li deve vedere che la webcam guarda.
  static String manca(Context c) {
    return !fotocamera(c) ? "manca il permesso Fotocamera" : !scritta(c) ? "manca il permesso \"Mostra sopra le altre app\"" : "";
  }
}
