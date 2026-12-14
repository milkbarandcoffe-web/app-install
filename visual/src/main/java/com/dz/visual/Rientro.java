// VISUAL ROBOT ruolo 2 ROBOT (copia di APPINSTALL-X) - idea e sviluppo by Daniel Zavan
// 14/12/2026 (richiesta utente: "se esce dal back office tutto il lavoro che abbiamo fatto e stato inutile"): rientro da solo nel
// backoffice Pienissimo. Utente e password li scrive Daniel una volta nel tasto ⚙ del robot: restano solo nel telefono, cifrati con
// una chiave del portachiavi di Android (non esportabile). Non passano mai dal ponte, dal foglio o da Claude.
// Quando il robot e fermo sulla pagina /user/login da almeno 10 s: scrive utente e password, preme LOGIN e controlla dopo 20 s.
// Riuscito = STATO!G2 "RIENTRATO nel backoffice". 2 tentativi falliti di fila = si ferma (niente blocco dell'account) e avviso grande.
package com.dz.visual;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class Rientro {
  static final String ALIAS = "dz_rientro_backoffice", K_UTENTE = "rientro_u", K_PASSWORD = "rientro_p";
  static final String HOST = "backoffice.pienissimo.pro", LOGIN = "/user/login";

  private Rientro() { }

  static boolean pagina(String url) {
    try {
      android.net.Uri u = android.net.Uri.parse(url);
      return HOST.equalsIgnoreCase(u.getHost()) && u.getPath() != null && u.getPath().startsWith(LOGIN);
    } catch (Exception e) { return false; }
  }

  static boolean impostato(SharedPreferences p) { return !p.getString(K_UTENTE, "").isEmpty() && !p.getString(K_PASSWORD, "").isEmpty(); }

  static void salva(SharedPreferences p, String utente, String password) throws Exception {
    p.edit().putString(K_UTENTE, cifra(utente)).putString(K_PASSWORD, cifra(password)).apply();
  }

  static void cancella(SharedPreferences p) { p.edit().remove(K_UTENTE).remove(K_PASSWORD).apply(); }

  static String utente(SharedPreferences p) { try { return decifra(p.getString(K_UTENTE, "")); } catch (Exception e) { return ""; } }

  // Script che scrive utente e password nei campi della pagina di login e preme il tasto di invio.
  // Valori messi col setter nativo + eventi input/change, cosi li vede anche la pagina (framework). Risposta JSON {ok,msg}.
  static String script(SharedPreferences p) throws Exception {
    String u = decifra(p.getString(K_UTENTE, "")), pw = decifra(p.getString(K_PASSWORD, ""));
    return "(function(U,P){try{"
      + "function vis(e){var r=e.getBoundingClientRect();return r.width>0&&r.height>0;}"
      + "var pw=[].slice.call(document.querySelectorAll('input[type=password]')).filter(vis)[0];"
      + "if(!pw)return JSON.stringify({ok:false,msg:'campo password non trovato'});"
      + "var f=pw.form||document,us=[].slice.call(f.querySelectorAll('input[type=text],input[type=email],input:not([type])')).filter(vis)[0];"
      + "if(!us)return JSON.stringify({ok:false,msg:'campo utente non trovato'});"
      + "var set=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;"
      + "[[us,U],[pw,P]].forEach(function(x){x[0].focus();set.call(x[0],x[1]);x[0].dispatchEvent(new Event('input',{bubbles:true}));"
      + "x[0].dispatchEvent(new Event('change',{bubbles:true}));x[0].blur();});"
      + "var b=[].slice.call(f.querySelectorAll('button[type=submit],input[type=submit],button')).filter(vis).filter(function(x){"
      + "return x.type==='submit'||/login|accedi|entra/i.test(x.textContent||x.value||'');})[0];"
      + "if(b)b.click();else if(pw.form&&pw.form.requestSubmit)pw.form.requestSubmit();else return JSON.stringify({ok:false,msg:'tasto LOGIN non trovato'});"
      + "return JSON.stringify({ok:true,msg:''});"
      + "}catch(e){return JSON.stringify({ok:false,msg:String(e&&e.message||e)});}})("
      + org.json.JSONObject.quote(u) + "," + org.json.JSONObject.quote(pw) + ")";
  }

  // Riquadro della pagina (es. "Attenzione - Sono ancora disponibili 0 crediti", visto 14/12 dopo LOGIN): preme Conferma/OK/Chiudi
  // dentro un dialogo visibile. Risposta "true" se ha premuto qualcosa.
  static final String CONFERMA = "(function(){function vis(e){var r=e.getBoundingClientRect();return r.width>0&&r.height>0;}"
    + "var b=[].slice.call(document.querySelectorAll('button,a.btn,input[type=button]')).filter(vis).filter(function(x){"
    + "return x.closest('.modal,[role=dialog],.swal2-popup,.sweet-alert')&&/^\\s*(conferma|ok|chiudi)\\s*$/i.test(x.textContent||x.value||'');})[0];"
    + "if(b){b.click();return true;}return false;})()";

  // ---------- cifratura (portachiavi di Android, AES-GCM) ----------
  private static SecretKey chiave() throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
    KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
    return g.generateKey();
  }

  private static String cifra(String t) throws Exception {
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE, chiave());
    byte[] iv = c.getIV(), x = c.doFinal(t.getBytes(StandardCharsets.UTF_8));
    return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(x, Base64.NO_WRAP);
  }

  private static String decifra(String s) throws Exception {
    int i = s.indexOf(':');
    if (i <= 0) return "";
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.DECRYPT_MODE, chiave(), new GCMParameterSpec(128, Base64.decode(s.substring(0, i), Base64.NO_WRAP)));
    return new String(c.doFinal(Base64.decode(s.substring(i + 1), Base64.NO_WRAP)), StandardCharsets.UTF_8);
  }
}
