package com.sknasim.bornoboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.widget.TextView;

/** A key that can also draw an icon in the middle and a small symbol in the corner. */
final class KeyView extends TextView {
    String hint;
    Drawable icon;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    KeyView(Context context) { super(context); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        if (icon != null) {
            int size = Math.min(Math.round(26 * density), Math.min(getWidth(), getHeight()));
            int left = (getWidth() - size) / 2, top = (getHeight() - size) / 2;
            icon.setBounds(left, top, left + size, top + size);
            icon.setTint(getCurrentTextColor());
            icon.draw(canvas);
        }
        if (hint != null) {
            paint.setColor(getCurrentTextColor());
            paint.setAlpha(140);
            paint.setTextSize(11 * density);
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(hint, getWidth() - 3 * density, 12 * density, paint);
        }
    }
}
