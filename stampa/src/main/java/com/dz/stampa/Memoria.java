// Quello che deve restare anche se il telefono si spegne: chiave, biglietti gia usciti, esiti non ancora arrivati a PRINT-X.
package com.dz.stampa;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

@SuppressLint("ApplySharedPref")   // commit: scritto davvero prima di andare avanti (mai due biglietti uguali)
final class Memoria {
  final SharedPreferences p;
  Memoria(Context c) { p = c.getSharedPreferences("stampa", Context.MODE_PRIVATE); }

  String chiave() { return p.getString("chiave", ""); }
  void chiave(String k) { p.edit().putString("chiave", k).commit(); }

  synchronized boolean uscito(String id) { return p.getString("usciti", ",").contains("," + id + ","); }
  synchronized void segnaUscito(String id) { p.edit().putString("usciti", accorcia(p.getString("usciti", ",") + id + ",")).commit(); }
  // Ne tiene circa 200, sempre interi: ",id,id,"
  static String accorcia(String x) { return x.length() <= 8000 ? x : x.substring(x.indexOf(',', x.length() - 7000)); }

  synchronized JSONArray esiti() {
    try { return new JSONArray(p.getString("esiti", "[]")); } catch (Exception e) { return new JSONArray(); }
  }
  synchronized void esito(String id, boolean ok, String msg) throws Exception {
    p.edit().putString("esiti", esiti().put(new JSONObject().put("id", id).put("ok", ok).put("msg", msg)).toString()).commit();
  }
  synchronized void primoMandato() {
    JSONArray a = esiti();
    a.remove(0);
    p.edit().putString("esiti", a.toString()).commit();
  }
}
