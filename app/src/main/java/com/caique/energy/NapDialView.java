package com.caique.energy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

final class NapDialView extends View {
    private static final float START_ANGLE = 135f;
    private static final float SWEEP = 270f;
    private final Paint track = stroke(Color.rgb(38, 50, 62), 7);
    private final Paint day = stroke(Color.rgb(63, 106, 216), 7);
    private final Paint window = stroke(Color.rgb(255, 183, 77), 7);
    private final Paint asleep = stroke(Color.rgb(149, 117, 205), 7);
    private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = text(26, Color.WHITE);
    private final Paint small = text(11, Color.rgb(159, 179, 200));
    private final RectF bounds = new RectF();
    private int wakeMinute, bedMinute, nowMinute, sleptToday;
    private Rules.NapPlan plan;
    private long startedAt, deadline, asleepAt, now;

    NapDialView(Context context) {
        super(context);
        marker.setColor(Color.WHITE);
        big.setFakeBoldText(true);
    }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }

    private Paint stroke(int color, float width) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(dp(width));
        return paint;
    }

    private Paint text(float size, int color) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setTextSize(dp(size));
        paint.setTextAlign(Paint.Align.CENTER);
        return paint;
    }

    void show(int wakeMinute, int bedMinute, int nowMinute, Rules.NapPlan plan, int sleptToday, long startedAt, long deadline, long asleepAt, long now) {
        this.wakeMinute = wakeMinute; this.bedMinute = bedMinute; this.nowMinute = nowMinute; this.plan = plan; this.sleptToday = sleptToday;
        this.startedAt = startedAt; this.deadline = deadline; this.asleepAt = asleepAt; this.now = now;
        invalidate();
    }

    private float dayFraction(int minute) {
        int length = Math.max(1, Math.floorMod(bedMinute - wakeMinute, 1440));
        return Math.min(1f, Math.floorMod(minute - wakeMinute, 1440) / (float) length);
    }

    private void arc(Canvas canvas, float from, float to, Paint paint) {
        if (to > from) canvas.drawArc(bounds, START_ANGLE + SWEEP * from, SWEEP * (to - from), false, paint);
    }

    private void dot(Canvas canvas, float fraction) {
        double angle = Math.toRadians(START_ANGLE + SWEEP * fraction);
        canvas.drawCircle(bounds.centerX() + bounds.width() / 2 * (float) Math.cos(angle),
            bounds.centerY() + bounds.height() / 2 * (float) Math.sin(angle), dp(4), marker);
    }

    @Override protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight()) - dp(10);
        bounds.set((getWidth() - size) / 2, (getHeight() - size) / 2, (getWidth() + size) / 2, (getHeight() + size) / 2);
        arc(canvas, 0, 1, track);
        float centerY = bounds.centerY();
        if (deadline > now) {
            long from = startedAt > 0 && startedAt < deadline ? startedAt : now;
            float span = Math.max(1, deadline - from);
            float elapsed = Math.min(1f, (now - from) / span);
            arc(canvas, 0, elapsed, day);
            if (asleepAt > 0) arc(canvas, Math.max(0, (asleepAt - from) / span), elapsed, asleep);
            dot(canvas, elapsed);
            canvas.drawText(asleepAt > 0 ? (now - asleepAt) / 60_000 + " min" : "zZ", bounds.centerX(), centerY, big);
            canvas.drawText(asleepAt > 0 ? "dormindo" : "adormecendo", bounds.centerX(), centerY + dp(16), small);
            return;
        }
        boolean inDay = Math.floorMod(nowMinute - wakeMinute, 1440) <= Math.floorMod(bedMinute - wakeMinute, 1440);
        if (inDay) arc(canvas, 0, dayFraction(nowMinute), day);
        if (plan != null) arc(canvas, dayFraction(plan.startMinute), dayFraction(plan.startMinute + plan.inBedMinutes()), window);
        if (inDay) dot(canvas, dayFraction(nowMinute));
        String[] label = Rules.napDialText(plan, wakeMinute, bedMinute, nowMinute, sleptToday);
        canvas.drawText(label[0], bounds.centerX(), centerY, big);
        canvas.drawText(label[1], bounds.centerX(), centerY + dp(16), small);
    }
}
