// Fotocamera (Camera2): anteprima piccola sempre accesa, che serve solo a tenere giusti luce e fuoco, e uno scatto quando lo chiede Occhio.
// Tutto gira sul filo "fotocamera".
package com.dz.webcam;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.util.Range;
import android.util.Size;
import android.view.OrientationEventListener;

import java.nio.ByteBuffer;
import java.util.Arrays;

final class Fotocamera {
  interface Ascolta { void foto(byte[] jpeg); void errore(String e); }
  final Context c;
  final Ascolta dopo;
  final HandlerThread filo = new HandlerThread("fotocamera");
  final Handler h;
  final CameraManager cm;
  final OrientationEventListener verso;
  CameraDevice cam;
  CameraCaptureSession sessione;
  ImageReader grande, piccola;
  Range<Integer> ritmo;
  int sensore, gradi = 0, giro = 0;              // giro = apertura in corso: le risposte di quelle vecchie si buttano
  boolean davanti, luce, haLuce, haFuoco, chiusa;

  Fotocamera(Context c, Ascolta dopo) {
    this.c = c;
    this.dopo = dopo;
    cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
    filo.start();
    h = new Handler(filo.getLooper());
    verso = new OrientationEventListener(c) {
      @Override public void onOrientationChanged(int g) { if (g != ORIENTATION_UNKNOWN) gradi = ((g + 45) / 90 * 90) % 360; }
    };
    if (verso.canDetectOrientation()) verso.enable();
    h.post(this::apri);
  }

  // Chiamati da Occhio (altro filo): cambiano solo se serve.
  void imposta(boolean davanti, boolean luce) {
    h.post(() -> {
      if (chiusa) return;
      boolean gira = davanti != this.davanti, accendi = luce != this.luce;
      this.davanti = davanti;
      this.luce = luce;
      if (gira) { spegni(); apri(); } else if (accendi) anteprima();
    });
  }
  void scatta() { h.post(this::scattaOra); }
  void chiudi() {
    verso.disable();
    h.post(() -> { chiusa = true; spegni(); filo.quitSafely(); });
  }

  @SuppressLint("MissingPermission")
  private void apri() {
    if (chiusa) return;
    final int mio = ++giro;
    try {
      String id = scegli();
      if (id == null) { dopo.errore("fotocamera non trovata"); return; }
      CameraCharacteristics k = cm.getCameraCharacteristics(id);
      sensore = k.get(CameraCharacteristics.SENSOR_ORIENTATION);
      haLuce = Boolean.TRUE.equals(k.get(CameraCharacteristics.FLASH_INFO_AVAILABLE));
      int[] af = k.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
      haFuoco = af != null && Arrays.stream(af).anyMatch(x -> x == CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
      ritmo = lento(k.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES));
      Size[] s = k.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP).getOutputSizes(ImageFormat.JPEG);
      Size g = misura(s, 1280), p = misura(k.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP).getOutputSizes(ImageFormat.YUV_420_888), 480);
      grande = ImageReader.newInstance(g.getWidth(), g.getHeight(), ImageFormat.JPEG, 2);
      piccola = ImageReader.newInstance(p.getWidth(), p.getHeight(), ImageFormat.YUV_420_888, 3);
      piccola.setOnImageAvailableListener(r -> { try (Image i = r.acquireLatestImage()) { } catch (Exception e) { } }, h);
      grande.setOnImageAvailableListener(r -> {
        byte[] b = null;
        try (Image i = r.acquireLatestImage()) {
          if (i != null) { ByteBuffer x = i.getPlanes()[0].getBuffer(); b = new byte[x.remaining()]; x.get(b); }
        } catch (Exception e) { Log.w(Occhio.TAG, "foto: " + e); }
        if (b != null) dopo.foto(b);
      }, h);
      cm.openCamera(id, new CameraDevice.StateCallback() {
        @Override public void onOpened(CameraDevice d) { if (mio != giro || chiusa) { d.close(); return; } cam = d; collega(mio); }
        @Override public void onDisconnected(CameraDevice d) { d.close(); guasto(mio, "fotocamera presa da un'altra app"); }
        @Override public void onError(CameraDevice d, int e) { d.close(); guasto(mio, "errore della fotocamera " + e); }
      }, h);
    } catch (Exception e) { guasto(mio, "fotocamera: " + e.getMessage()); }
  }

  private void collega(int mio) {
    try {
      cam.createCaptureSession(new SessionConfiguration(SessionConfiguration.SESSION_REGULAR,
        Arrays.asList(new OutputConfiguration(piccola.getSurface()), new OutputConfiguration(grande.getSurface())), h::post, new CameraCaptureSession.StateCallback() {
          @Override public void onConfigured(CameraCaptureSession s) { if (mio != giro || chiusa) return; sessione = s; anteprima(); }
          @Override public void onConfigureFailed(CameraCaptureSession s) { guasto(mio, "fotocamera non configurata"); }
        }));
    } catch (Exception e) { guasto(mio, "fotocamera: " + e.getMessage()); }
  }

  private void anteprima() {
    if (sessione == null) return;
    try { sessione.setRepeatingRequest(richiesta(CameraDevice.TEMPLATE_PREVIEW, piccola).build(), null, h); }
    catch (Exception e) { guasto(giro, "anteprima: " + e.getMessage()); }
  }

  private void scattaOra() {
    if (sessione == null) return;
    try {
      CaptureRequest.Builder b = richiesta(CameraDevice.TEMPLATE_STILL_CAPTURE, grande);
      b.set(CaptureRequest.JPEG_ORIENTATION, (sensore + (davanti ? -gradi : gradi) + 360) % 360);
      b.set(CaptureRequest.JPEG_QUALITY, (byte) 65);
      sessione.capture(b.build(), null, h);
    } catch (Exception e) { guasto(giro, "scatto: " + e.getMessage()); }
  }

  private CaptureRequest.Builder richiesta(int tipo, ImageReader dove) throws Exception {
    CaptureRequest.Builder b = cam.createCaptureRequest(tipo);
    b.addTarget(dove.getSurface());
    b.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
    b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON);
    if (ritmo != null) b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, ritmo);
    if (haFuoco) b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
    if (haLuce) b.set(CaptureRequest.FLASH_MODE, luce ? CameraMetadata.FLASH_MODE_TORCH : CameraMetadata.FLASH_MODE_OFF);
    return b;
  }

  private void guasto(int mio, String e) {
    if (mio != giro || chiusa) return;
    Log.w(Occhio.TAG, e);
    dopo.errore(e);
    spegni();
    h.postDelayed(() -> { if (mio == giro) apri(); }, 3000);
  }

  private void spegni() {
    sessione = null;
    if (cam != null) { try { cam.close(); } catch (Exception e) { } cam = null; }
    if (grande != null) { grande.close(); grande = null; }
    if (piccola != null) { piccola.close(); piccola = null; }
  }

  private String scegli() throws Exception {
    int vuole = davanti ? CameraMetadata.LENS_FACING_FRONT : CameraMetadata.LENS_FACING_BACK;
    String[] tutte = cm.getCameraIdList();
    for (String id : tutte) { Integer f = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING); if (f != null && f == vuole) return id; }
    return tutte.length > 0 ? tutte[0] : null;
  }
  // La piu piccola larga almeno "largo", preferendo il 4:3 (tutto il sensore); se nessuna ci arriva, la piu grande.
  static Size misura(Size[] s, int largo) {
    Size m = null;
    for (Size x : s) if (x.getWidth() >= largo && x.getWidth() * 3 == x.getHeight() * 4 && (m == null || x.getWidth() < m.getWidth())) m = x;
    if (m == null) for (Size x : s) if (x.getWidth() >= largo && (m == null || x.getWidth() < m.getWidth())) m = x;
    if (m == null) for (Size x : s) if (m == null || x.getWidth() > m.getWidth()) m = x;
    return m;
  }
  // Poca luce: si lascia che ogni immagine prenda luce piu a lungo (il numero minimo di immagini al secondo piu basso).
  static Range<Integer> lento(Range<Integer>[] r) {
    Range<Integer> m = null;
    if (r != null) for (Range<Integer> x : r) if (x.getUpper() <= 30 && (m == null || x.getLower() < m.getLower() || x.getLower().equals(m.getLower()) && x.getUpper() < m.getUpper())) m = x;
    return m;
  }
}
