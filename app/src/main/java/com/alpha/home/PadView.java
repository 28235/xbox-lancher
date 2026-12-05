package com.alpha.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.View;
import java.util.HashSet;
import java.util.Set;

/** Drawing of a game pad or a remote; pressed buttons light up. */
final class PadView extends View {
    private final boolean remote;
    private final Set<Integer> down = new HashSet<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    PadView(Context c, boolean remote) { super(c); this.remote = remote; }

    void key(int code, boolean pressed) {
        if (pressed) down.add(code); else down.remove(code);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float s = Math.min(getWidth() / 400f, getHeight() / 240f);
        c.translate((getWidth() - 400 * s) / 2, (getHeight() - 240 * s) / 2);
        c.scale(s, s);
        paint.setColor(0xFF3A403D);
        if (remote) {
            c.drawRoundRect(new RectF(150, 0, 250, 240), 40, 40, paint);
            dot(c, 200, 70, 13, "OK", KeyEvent.KEYCODE_DPAD_CENTER);
            dot(c, 200, 35, 10, "▲", KeyEvent.KEYCODE_DPAD_UP);
            dot(c, 200, 105, 10, "▼", KeyEvent.KEYCODE_DPAD_DOWN);
            dot(c, 167, 70, 10, "◀", KeyEvent.KEYCODE_DPAD_LEFT);
            dot(c, 233, 70, 10, "▶", KeyEvent.KEYCODE_DPAD_RIGHT);
            dot(c, 175, 145, 15, "↩", KeyEvent.KEYCODE_BACK);
            dot(c, 225, 145, 15, "≡", KeyEvent.KEYCODE_MENU);
            dot(c, 200, 190, 15, "⏯", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            return;
        }
        c.drawRoundRect(new RectF(60, 40, 340, 180), 70, 70, paint);
        c.drawCircle(95, 170, 50, paint);
        c.drawCircle(305, 170, 50, paint);
        dot(c, 110, 25, 17, "LB", KeyEvent.KEYCODE_BUTTON_L1);
        dot(c, 290, 25, 17, "RB", KeyEvent.KEYCODE_BUTTON_R1);
        dot(c, 60, 20, 15, "LT", KeyEvent.KEYCODE_BUTTON_L2);
        dot(c, 340, 20, 15, "RT", KeyEvent.KEYCODE_BUTTON_R2);
        dot(c, 115, 95, 22, "L", KeyEvent.KEYCODE_BUTTON_THUMBL);
        dot(c, 240, 145, 22, "R", KeyEvent.KEYCODE_BUTTON_THUMBR);
        dot(c, 290, 120, 13, "A", KeyEvent.KEYCODE_BUTTON_A);
        dot(c, 316, 94, 13, "B", KeyEvent.KEYCODE_BUTTON_B);
        dot(c, 264, 94, 13, "X", KeyEvent.KEYCODE_BUTTON_X);
        dot(c, 290, 68, 13, "Y", KeyEvent.KEYCODE_BUTTON_Y);
        dot(c, 175, 90, 10, "⧉", KeyEvent.KEYCODE_BUTTON_SELECT);
        dot(c, 220, 90, 10, "≡", KeyEvent.KEYCODE_BUTTON_START);
        dot(c, 160, 127, 10, "▲", KeyEvent.KEYCODE_DPAD_UP);
        dot(c, 160, 169, 10, "▼", KeyEvent.KEYCODE_DPAD_DOWN);
        dot(c, 139, 148, 10, "◀", KeyEvent.KEYCODE_DPAD_LEFT);
        dot(c, 181, 148, 10, "▶", KeyEvent.KEYCODE_DPAD_RIGHT);
    }

    private void dot(Canvas c, float x, float y, float r, String label, int code) {
        paint.setColor(down.contains(code) ? 0xFF3DDC5A : 0xFF171A19);
        c.drawCircle(x, y, r, paint);
        paint.setColor(0xFFFFFFFF);
        paint.setTextSize(r);
        paint.setTextAlign(Paint.Align.CENTER);
        c.drawText(label, x, y + r / 3, paint);
    }
}
