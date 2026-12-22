// Link del ponte, PIN e accesso Google passati dal robot browser: tenuti cifrati con una chiave del portachiavi di Android
// (non esportabile), come utente e password in Rientro.java di APPINSTALL-X. Servono se il browser e chiuso o dopo un riavvio.
package com.dz.robotb;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class Cassaforte {
  private static final String ALIAS = "robotb_accesso", CAMPO = "accesso";
  private final SharedPreferences p;

  Cassaforte(SharedPreferences p) { this.p = p; }

  JSONObject leggi() {
    try {
      String[] s = p.getString(CAMPO, "").split(":");
      if (s.length != 2) return new JSONObject();
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.DECRYPT_MODE, chiave(), new GCMParameterSpec(128, Base64.decode(s[0], Base64.NO_WRAP)));
      return new JSONObject(new String(c.doFinal(Base64.decode(s[1], Base64.NO_WRAP)), StandardCharsets.UTF_8));
    } catch (Exception e) { return new JSONObject(); }   // non leggibile: lo ripassa il robot browser
  }

  void scrivi(String ponte, String pin, String dev, String biscotti) {
    try {
      byte[] t = new JSONObject().put("ponte", ponte).put("pin", pin).put("dev", dev).put("biscotti", biscotti).toString().getBytes(StandardCharsets.UTF_8);
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.ENCRYPT_MODE, chiave());
      byte[] x = c.doFinal(t);
      p.edit().putString(CAMPO, Base64.encodeToString(c.getIV(), Base64.NO_WRAP) + ":" + Base64.encodeToString(x, Base64.NO_WRAP)).apply();
    } catch (Exception e) { Log.w(Guardiano.TAG, "accesso non salvato: " + e); }
  }

  private static SecretKey chiave() throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
    KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
    return g.generateKey();
  }
}
