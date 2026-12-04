package com.caique.energy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

final class ScoreRingView extends View {
    private static final float START_ANGLE = 135f;
    private static final float SWEEP = 270f;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caption = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private int score = -1;

    ScoreRingView(Context context) {
        super(context);
        for (Paint p : new Paint[]{track, arc}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(dp(10));
        }
        track.setColor(Theme.TRACK);
        number.setColor(Color.WHITE);
        number.setTextAlign(Paint.Align.CENTER);
        number.setFakeBoldText(true);
        number.setTextSize(dp(40));
        caption.setColor(Theme.MUTED);
        caption.setTextAlign(Paint.Align.CENTER);
        caption.setTextSize(dp(12));
    }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }

    void show(int score) {
        this.score = score;
        setContentDescription(score < 0 ? "Energia estimada indisponível" : "Energia estimada " + score + " de 100");
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight()) - dp(12);
        float left = (getWidth() - size) / 2f, top = (getHeight() - size) / 2f;
        bounds.set(left, top, left + size, top + size);
        canvas.drawArc(bounds, START_ANGLE, SWEEP, false, track);
        arc.setColor(Theme.band(Rules.scoreBand(score)));
        if (score > 0) canvas.drawArc(bounds, START_ANGLE, SWEEP * Math.min(score, 100) / 100f, false, arc);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        canvas.drawText(score < 0 ? "—" : String.valueOf(score), cx, cy + dp(12), number);
        canvas.drawText("energia", cx, cy + dp(32), caption);
    }
}
