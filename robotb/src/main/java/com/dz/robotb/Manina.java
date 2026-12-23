// Il saluto a tutto schermo: sfondo bianco, il sole di Claudio (la bolla della suite, pwa/claudio.png) che si muove mentre parla e la manina
// che saluta accanto. Nessuna scritta, per non confonderlo con l'avviso della chantilly (Guardiano.saluta).
package com.dz.robotb;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

final class Manina extends Drawable {
  static final String MANO = "\uD83D\uDC4B";
  final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  final Bitmap sole;
  final int sfondo;
  final RectF dove = new RectF();
  final long t0 = SystemClock.uptimeMillis();

  Manina(Bitmap sole, int sfondo) {
    this.sole = sole;
    this.sfondo = sfondo;
    p.setTextAlign(Paint.Align.CENTER);
  }

  @Override public void draw(Canvas c) {
    Rect r = getBounds();
    double t = SystemClock.uptimeMillis() - t0;
    float lato = Math.min(r.width(), r.height()) * 0.9f, x = r.exactCenterX(), y = r.top + r.height() * 0.42f, piu = (float) (1 + 0.04 * Math.sin(t / 130));
    c.drawColor(sfondo);
    c.save();
    c.rotate((float) (4 * Math.sin(t / 260)), x, y);
    c.scale(piu, piu, x, y);
    dove.set(x - lato / 2, y - lato / 2, x + lato / 2, y + lato / 2);
    c.drawBitmap(sole, null, dove, p);
    c.restore();
    float mx = x + lato * 0.3f, my = y + lato * 0.62f;
    p.setTextSize(lato * 0.26f);
    c.save();
    c.rotate((float) (18 * Math.sin(t / 160)), mx, my);
    c.drawText(MANO, mx, my, p);
    c.restore();
    invalidateSelf();   // si ferma da sola quando il velo si toglie
  }

  @Override public void setAlpha(int a) { p.setAlpha(a); }
  @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
  @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
