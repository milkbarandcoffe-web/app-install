package com.dz.visual;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

// Foto della pagina del robot, adattata allo spazio. Disegna il punto dove il robot sta per agire (rettangolo giallo)
// e l'ultimo tocco di Daniel (cerchio azzurro). Tocco = punto in frazioni 0-1 della foto; trascinamento verticale = scorri.
public class FotoView extends View {
  interface Azioni {
    void tocco(float fx, float fy);
    void scorri(boolean su);
  }

  Bitmap foto;
  Azioni azioni;
  // Bersaglio in frazioni della foto (x, y, w, h); w = h = 0: punto
  float[] bersaglio;
  float[] tocco;
  final RectF dove = new RectF();
  final Paint pFoto = new Paint(Paint.FILTER_BITMAP_FLAG);
  final Paint pBers = new Paint(Paint.ANTI_ALIAS_FLAG), pTocco = new Paint(Paint.ANTI_ALIAS_FLAG), pTesto = new Paint(Paint.ANTI_ALIAS_FLAG);
  float x0, y0;

  public FotoView(Context c) {
    super(c);
    pBers.setStyle(Paint.Style.STROKE);
    pBers.setStrokeWidth(8f);
    pBers.setColor(Color.YELLOW);
    pTocco.setStyle(Paint.Style.STROKE);
    pTocco.setStrokeWidth(6f);
    pTocco.setColor(Color.CYAN);
    pTesto.setColor(Color.GRAY);
    pTesto.setTextSize(40f);
    pTesto.setTextAlign(Paint.Align.CENTER);
  }

  void metti(Bitmap b) { foto = b; invalidate(); }
  void bersaglio(float[] b) { bersaglio = b; invalidate(); }

  @Override
  protected void onDraw(Canvas c) {
    if (foto == null) { c.drawText("in attesa della foto del robot...", getWidth() / 2f, getHeight() / 2f, pTesto); return; }
    float k = Math.min(getWidth() / (float) foto.getWidth(), getHeight() / (float) foto.getHeight());
    float w = foto.getWidth() * k, h = foto.getHeight() * k, l = (getWidth() - w) / 2f, t = (getHeight() - h) / 2f;
    dove.set(l, t, l + w, t + h);
    c.drawBitmap(foto, null, dove, pFoto);
    if (bersaglio != null) {
      float bx = l + bersaglio[0] * w, by = t + bersaglio[1] * h, bw = bersaglio[2] * w, bh = bersaglio[3] * h;
      if (bw < 4 && bh < 4) c.drawCircle(bx, by, 34f, pBers);
      else c.drawRect(bx - 6, by - 6, bx + bw + 6, by + bh + 6, pBers);
    }
    if (tocco != null) c.drawCircle(l + tocco[0] * w, t + tocco[1] * h, 28f, pTocco);
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    if (e.getAction() == MotionEvent.ACTION_DOWN) { x0 = e.getX(); y0 = e.getY(); return true; }
    if (e.getAction() != MotionEvent.ACTION_UP || foto == null || azioni == null) return true;
    float dx = e.getX() - x0, dy = e.getY() - y0;
    if (Math.abs(dy) > 120 && Math.abs(dy) > Math.abs(dx)) { azioni.scorri(dy > 0); return true; }   // dito in giu = pagina su
    if (Math.abs(dx) > 40 || Math.abs(dy) > 40 || !dove.contains(e.getX(), e.getY())) return true;
    float fx = (e.getX() - dove.left) / dove.width(), fy = (e.getY() - dove.top) / dove.height();
    tocco = new float[] { fx, fy };
    invalidate();
    azioni.tocco(fx, fy);
    performClick();
    return true;
  }

  @Override
  public boolean performClick() { return super.performClick(); }
}
