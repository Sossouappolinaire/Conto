package com.voicecontrol;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/**
 * Grand micro animé : montre à l'écran si l'appli écoute, entend ta voix (ondes + barres qui
 * bougent avec le volume), réfléchit ou parle.
 */
public class MicView extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float d;

    private int state = VoiceService.STATE_OFF;
    private int color = Ui.MUTED;
    private float level = 0f;
    private float smooth = 0f;
    private float time = 0f;
    private long last = 0;

    public MicView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
    }

    public void setMode(int state, int color) {
        this.state = state;
        this.color = color;
        if (state == VoiceService.STATE_OFF) {
            level = 0f;
            smooth = 0f;
        }
        last = 0;
        invalidate();
    }

    /** Volume de la voix entre 0 et 1. */
    public void setLevel(float l) {
        level = Math.max(0f, Math.min(1f, l));
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Math.round(250 * d));
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0.016f : Math.min(0.05f, (now - last) / 1000f);
        last = now;
        time += dt;

        boolean active = state != VoiceService.STATE_OFF;
        boolean hearsVoice = state == VoiceService.STATE_LISTENING || state == VoiceService.STATE_HEARING;
        float target = hearsVoice ? level : 0f;
        smooth += (target - smooth) * Math.min(1f, dt * 12f);

        float cx = getWidth() / 2f;
        float cy = 108 * d;
        float r = 52 * d;

        // ondes qui s'éloignent du micro
        if (hearsVoice || state == VoiceService.STATE_SPEAKING || state == VoiceService.STATE_CLAPS) {
            float period = state == VoiceService.STATE_HEARING ? 1.4f : 2.4f;
            for (int i = 0; i < 3; i++) {
                float ph = ((time / period) + i / 3f) % 1f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.5f * d);
                p.setColor(color);
                p.setAlpha((int) (120 * (1f - ph)));
                c.drawCircle(cx, cy, r * (1.05f + 0.95f * ph), p);
            }
        }

        // halo qui grossit avec le volume de la voix
        if (active) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            p.setAlpha((int) (55 + 70 * smooth));
            c.drawCircle(cx, cy, r * (1.12f + 0.55f * smooth), p);
        }

        // disque central
        float breathe = state == VoiceService.STATE_LISTENING
                ? 1f + 0.03f * (float) Math.sin(time * 3f) : 1f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(active ? color : 0xFF2A3350);
        p.setAlpha(255);
        c.drawCircle(cx, cy, r * breathe, p);

        // arc qui tourne pendant la réflexion
        if (state == VoiceService.STATE_THINKING) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5 * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0xFFFFFFFF);
            p.setAlpha(230);
            float rr = r + 12 * d;
            rect.set(cx - rr, cy - rr, cx + rr, cy + rr);
            c.drawArc(rect, (time * 360f) % 360f, 100f, false, p);
        }

        drawMic(c, cx, cy, r * 0.6f, active ? 0xFFFFFFFF : 0xFFAAB4CC);

        // barres du volume
        int n = 15;
        float bw = 6 * d;
        float gap = 5 * d;
        float total = n * bw + (n - 1) * gap;
        float x0 = cx - total / 2f;
        float by = 214 * d;
        float minH = 5 * d;
        float maxH = 44 * d;
        p.setStyle(Paint.Style.FILL);
        p.setColor(active ? color : 0xFF2A3350);
        p.setAlpha(255);
        for (int i = 0; i < n; i++) {
            float amp;
            if (hearsVoice) {
                float wave = 0.5f + 0.5f * (float) Math.sin(time * 9f + i * 0.9f);
                amp = smooth * (0.35f + 0.65f * wave);
            } else if (state == VoiceService.STATE_SPEAKING) {
                amp = 0.25f + 0.5f * (0.5f + 0.5f * (float) Math.sin(time * 7f + i * 0.7f));
            } else {
                amp = 0f;
            }
            float hh = minH + (maxH - minH) * Math.min(1f, amp * 1.6f);
            float x = x0 + i * (bw + gap);
            c.drawRoundRect(x, by - hh / 2f, x + bw, by + hh / 2f, bw / 2f, bw / 2f, p);
        }

        if (active) postInvalidateOnAnimation();
    }

    private void drawMic(Canvas c, float cx, float cy, float u, int col) {
        p.setColor(col);
        p.setAlpha(255);
        p.setStyle(Paint.Style.FILL);
        float capW = 0.72f * u;
        float top = cy - 0.95f * u;
        rect.set(cx - capW / 2f, top, cx + capW / 2f, top + 1.45f * u);
        c.drawRoundRect(rect, capW / 2f, capW / 2f, p);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.16f * u);
        p.setStrokeCap(Paint.Cap.ROUND);
        float ar = 0.66f * u;
        float acy = cy - 0.12f * u;
        rect.set(cx - ar, acy - ar, cx + ar, acy + ar);
        c.drawArc(rect, 0f, 180f, false, p);
        float bottom = acy + ar;
        c.drawLine(cx, bottom, cx, bottom + 0.42f * u, p);
        c.drawLine(cx - 0.4f * u, bottom + 0.42f * u, cx + 0.4f * u, bottom + 0.42f * u, p);
    }
}
