// Il lampo a schermo spento: un cerchio pieno, largo meta dello schermo, su fondo nero (Daniel 24/12/2026: "basta che fai un cerchio").
package com.dz.robotb;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

final class Cerchio extends Drawable {
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

  Cerchio(int tinta) { p.setColor(tinta); }

  @Override public void draw(Canvas c) {
    Rect b = getBounds();
    c.drawColor(Color.BLACK);
    c.drawCircle(b.exactCenterX(), b.exactCenterY(), Math.min(b.width(), b.height()) / 4f, p);
  }
  @Override public void setAlpha(int a) { p.setAlpha(a); }
  @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
  @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
