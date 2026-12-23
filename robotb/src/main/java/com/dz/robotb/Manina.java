// La manina che saluta: l'emoji che dondola, disegnata sopra "Ciao Rosy!" (Guardiano.saluta).
package com.dz.robotb;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

final class Manina extends Drawable {
  static final String MANO = "\uD83D\uDC4B";
  final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  final int lato;
  final long t0 = SystemClock.uptimeMillis();

  Manina(int lato) {
    this.lato = lato;
    p.setTextSize(lato * 0.75f);
    p.setTextAlign(Paint.Align.CENTER);
  }

  @Override public void draw(Canvas c) {
    Rect r = getBounds();
    c.save();
    c.rotate((float) (18 * Math.sin((SystemClock.uptimeMillis() - t0) / 160.0)), r.exactCenterX(), r.bottom);
    c.drawText(MANO, r.exactCenterX(), r.exactCenterY() - (p.ascent() + p.descent()) / 2, p);
    c.restore();
    invalidateSelf();   // si ferma da sola quando il velo si toglie
  }

  @Override public int getIntrinsicWidth() { return lato; }
  @Override public int getIntrinsicHeight() { return lato; }
  @Override public void setAlpha(int a) { p.setAlpha(a); }
  @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
  @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
