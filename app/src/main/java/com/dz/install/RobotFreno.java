// 22/12/2026: chiusura d'emergenza del robot browser, chiesta dal ROBOT CONTROLLORE quando il browser e bloccato da 10 minuti.
// Un'app non puo chiudere il processo di un'altra: questo pezzo vive in un processo a parte (:freno) della stessa app, quindi
// risponde anche col browser bloccato e puo chiudere il processo principale. Poi il controllore riapre il browser.
package com.dz.install;

import android.app.ActivityManager;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;

import java.util.List;

public class RobotFreno extends ContentProvider {
  @Override
  public Bundle call(String metodo, String arg, Bundle extra) {
    Context c = getContext();
    c.enforceCallingOrSelfPermission(RobotStato.PERMESSO, "solo il robot controllore");
    if (!"ferma".equals(metodo)) throw new IllegalArgumentException("metodo non previsto");
    int n = 0;
    List<ActivityManager.RunningAppProcessInfo> l = ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getRunningAppProcesses();
    if (l != null) for (ActivityManager.RunningAppProcessInfo p : l)
      if (p.uid == Process.myUid() && p.processName.equals(c.getPackageName())) { Process.killProcess(p.pid); n++; }
    Bundle r = new Bundle();
    r.putInt("chiusi", n);
    return r;
  }

  @Override public boolean onCreate() { return true; }
  @Override public Cursor query(Uri u, String[] a, String b, String[] c, String d) { return null; }
  @Override public String getType(Uri u) { return null; }
  @Override public Uri insert(Uri u, ContentValues v) { return null; }
  @Override public int delete(Uri u, String a, String[] b) { return 0; }
  @Override public int update(Uri u, ContentValues v, String a, String[] b) { return 0; }
}
