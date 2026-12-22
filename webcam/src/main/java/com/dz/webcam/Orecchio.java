// Microfono, solo mentre la pagina ascolta. Serve a sentire frigoriferi e macchine: si chiede ad Android il suono grezzo, perche i filtri
// delle telefonate cancellano proprio i ronzii continui. Niente viene scritto sul telefono.
package com.dz.webcam;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.util.Log;

final class Orecchio extends Thread {
  static final int HZ = 16000, PEZZO = HZ * 4;   // 4 secondi: in base64 sta in una casella sola della memoria di ORDINI-X (100 KB)
  interface Pezzo { void pronto(byte[] mulaw); }
  final Context c;
  final Pezzo dopo;
  volatile boolean fermo;

  Orecchio(Context c, Pezzo dopo) { super("orecchio"); this.c = c; this.dopo = dopo; }

  @Override
  @SuppressLint("MissingPermission")
  public void run() {
    AudioRecord r = null;
    try {
      boolean grezzo = "true".equals(((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED));
      int min = AudioRecord.getMinBufferSize(HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
      r = new AudioRecord(grezzo ? MediaRecorder.AudioSource.UNPROCESSED : MediaRecorder.AudioSource.VOICE_RECOGNITION,
        HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, HZ * 2));
      if (r.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("microfono non disponibile");
      spegniFiltri(r.getAudioSessionId());
      r.startRecording();
      Log.i(Occhio.TAG, "microfono acceso, " + (grezzo ? "suono grezzo" : "suono da riconoscimento vocale"));
      short[] b = new short[HZ / 5];
      byte[] p = new byte[PEZZO];
      int k = 0;
      while (!fermo) {
        int n = r.read(b, 0, b.length);
        if (n < 0) throw new IllegalStateException("lettura del microfono " + n);
        for (int i = 0; i < n; i++) {
          p[k++] = MuLaw.codifica(b[i]);
          if (k == PEZZO) { dopo.pronto(p); p = new byte[PEZZO]; k = 0; }
        }
      }
    } catch (Exception e) { Log.w(Occhio.TAG, "microfono: " + e);
    } finally {
      if (r != null) r.release();
      Log.i(Occhio.TAG, "microfono spento");
    }
  }

  static void spegniFiltri(int id) {
    try { if (NoiseSuppressor.isAvailable()) { NoiseSuppressor n = NoiseSuppressor.create(id); if (n != null) n.setEnabled(false); } } catch (Exception e) { }
    try { if (AutomaticGainControl.isAvailable()) { AutomaticGainControl a = AutomaticGainControl.create(id); if (a != null) a.setEnabled(false); } } catch (Exception e) { }
  }
}
