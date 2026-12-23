// Fa ripartire il server di stampa: telefono acceso, app aggiornata, sveglia ogni 15 minuti.
package com.dz.stampa;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class Avvio extends BroadcastReceiver {
  static final String SVEGLIA = "com.dz.stampa.SVEGLIA";
  @Override public void onReceive(Context c, Intent i) { Servizio.avvia(c); }
}
