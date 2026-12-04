package com.caique.energy.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max

private val ptBr = Locale.forLanguageTag("pt-BR")

private fun View.px(dp: Float) = dp * resources.displayMetrics.density

internal class SleepChartView(context: Context) : View(context) {
    var nights: List<SleepRules.Night> = emptyList()
        set(value) { field = value; invalidate() }
    var goalHours: Float = 8f
        set(value) { field = value; invalidate() }

    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.ACCENT }
    private val short = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.SOFT_ACCENT }
    private val goal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.GOOD; style = Paint.Style.STROKE; strokeWidth = px(1.5f)
        pathEffect = DashPathEffect(floatArrayOf(px(6f), px(4f)), 0f)
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.MUTED; textSize = px(11f); textAlign = Paint.Align.CENTER }

    override fun onDraw(canvas: Canvas) {
        if (nights.isEmpty()) return
        val bottom = height - px(18f)
        val top = px(16f)
        val scale = max(10f, nights.maxOf { it.hours ?: 0f })
        val slot = width / nights.size.toFloat()
        val barWidth = slot * 0.55f
        nights.forEachIndexed { i, night ->
            val center = slot * i + slot / 2
            night.hours?.let { hours ->
                val y = bottom - (bottom - top) * hours / scale
                canvas.drawRoundRect(center - barWidth / 2, y, center + barWidth / 2, bottom, px(4f), px(4f), if (hours >= goalHours) bar else short)
                canvas.drawText(Dashboard.hours(hours), center, y - px(3f), label)
            }
            canvas.drawText(night.date.dayOfWeek.getDisplayName(TextStyle.SHORT, ptBr).take(3), center, height - px(4f), label)
        }
        val goalY = bottom - (bottom - top) * goalHours / scale
        canvas.drawLine(0f, goalY, width.toFloat(), goalY, goal)
    }
}

class ScoreChartView(context: Context) : View(context) {
    var points: List<Pair<Int, Int>> = emptyList()
        set(value) { field = value; invalidate() }

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.ACCENT; style = Paint.Style.STROKE; strokeWidth = px(2.5f); strokeJoin = Paint.Join.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.ACCENT }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.TRACK; strokeWidth = px(1f) }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.MUTED; textSize = px(11f) }

    override fun onDraw(canvas: Canvas) {
        val left = px(28f)
        val bottom = height - px(18f)
        val top = px(8f)
        listOf(0, 50, 100).forEach { value ->
            val y = bottom - (bottom - top) * value / 100f
            canvas.drawLine(left, y, width.toFloat(), y, grid)
            canvas.drawText(value.toString(), 0f, y + px(4f), label)
        }
        if (points.isEmpty()) {
            label.textAlign = Paint.Align.CENTER
            canvas.drawText("Sem leituras hoje", (left + width) / 2, (top + bottom) / 2, label)
            label.textAlign = Paint.Align.LEFT
            return
        }
        val first = points.first().first
        val span = max(60, points.last().first - first).toFloat()
        fun x(minute: Int) = left + px(6f) + (width - left - px(12f)) * (minute - first) / span
        fun y(score: Int) = bottom - (bottom - top) * score.coerceIn(0, 100) / 100f
        val path = Path()
        points.forEachIndexed { i, (minute, score) ->
            if (i == 0) path.moveTo(x(minute), y(score)) else path.lineTo(x(minute), y(score))
        }
        canvas.drawPath(path, line)
        val (lastMinute, lastScore) = points.last()
        canvas.drawCircle(x(lastMinute), y(lastScore), px(4f), dot)
        canvas.drawText(Dashboard.clock(first), left, height - px(4f), label)
        label.textAlign = Paint.Align.RIGHT
        canvas.drawText(Dashboard.clock(lastMinute), width.toFloat(), height - px(4f), label)
        label.textAlign = Paint.Align.LEFT
    }
}

class NapChartView(context: Context) : View(context) {
    private var wakeMinute = 420
    private var bedMinute = 1395
    private var nowMinute = -1
    private var napMinute = -1
    private var napInBed = 0
    private var activeStart = -1
    private var activeEnd = -1

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.TRACK }
    private val elapsed = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.ACCENT }
    private val window = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 166, 35) }
    private val napping = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(149, 117, 205) }
    private val dip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 245, 166, 35) }
    private val now = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.TEXT }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.CARD; style = Paint.Style.STROKE; strokeWidth = px(2f) }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.MUTED; textSize = px(11f) }
    private val strong = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.WARM; textSize = px(12f); isFakeBoldText = true; textAlign = Paint.Align.CENTER }

    fun show(wakeMinute: Int, bedMinute: Int, nowMinute: Int, napMinute: Int, napInBed: Int, activeStart: Int, activeEnd: Int) {
        this.wakeMinute = wakeMinute; this.bedMinute = bedMinute; this.nowMinute = nowMinute
        this.napMinute = napMinute; this.napInBed = napInBed; this.activeStart = activeStart; this.activeEnd = activeEnd
        invalidate()
    }

    private fun fraction(minute: Int): Float {
        val length = max(1, Math.floorMod(bedMinute - wakeMinute, 1440))
        return (Math.floorMod(minute - wakeMinute, 1440) / length.toFloat()).coerceAtMost(1f)
    }

    override fun onDraw(canvas: Canvas) {
        val left = px(8f)
        val right = width - px(8f)
        val trackTop = height - px(34f)
        val trackBottom = trackTop + px(10f)
        fun x(minute: Int) = left + (right - left) * fraction(minute)
        if (napMinute >= 0) {
            val center = x(napMinute + napInBed / 2)
            val spread = (right - left) * 0.12f
            val path = Path().apply {
                moveTo(center - spread * 2, trackTop)
                cubicTo(center - spread, trackTop, center - spread / 2, trackTop - px(48f), center, trackTop - px(48f))
                cubicTo(center + spread / 2, trackTop - px(48f), center + spread, trackTop, center + spread * 2, trackTop)
                close()
            }
            canvas.drawPath(path, dip)
            canvas.drawText("Soneca ${Dashboard.clock(napMinute)}", center, max(px(14f), trackTop - px(52f)), strong)
        }
        canvas.drawRoundRect(left, trackTop, right, trackBottom, px(5f), px(5f), track)
        val inDay = nowMinute >= 0 && Math.floorMod(nowMinute - wakeMinute, 1440) <= Math.floorMod(bedMinute - wakeMinute, 1440)
        if (inDay) canvas.drawRoundRect(left, trackTop, x(nowMinute), trackBottom, px(5f), px(5f), elapsed)
        if (napMinute >= 0) canvas.drawRoundRect(x(napMinute), trackTop - px(3f), x(napMinute + napInBed), trackBottom + px(3f), px(4f), px(4f), window)
        if (activeStart >= 0 && activeEnd >= 0)
            canvas.drawRoundRect(x(activeStart), trackTop - px(3f), x(activeEnd), trackBottom + px(3f), px(4f), px(4f), napping)
        if (inDay) {
            val cx = x(nowMinute)
            canvas.drawCircle(cx, (trackTop + trackBottom) / 2, px(6f), now)
            canvas.drawCircle(cx, (trackTop + trackBottom) / 2, px(6f), ring)
        }
        label.textAlign = Paint.Align.LEFT
        canvas.drawText("${Dashboard.clock(wakeMinute)} acordar", left, height - px(6f), label)
        label.textAlign = Paint.Align.RIGHT
        canvas.drawText("deitar ${Dashboard.clock(bedMinute)}", right, height - px(6f), label)
        label.textAlign = Paint.Align.LEFT
    }
}

internal object Palette {
    val BACKGROUND = Color.rgb(10, 18, 28)
    val CARD = Color.rgb(22, 33, 46)
    val RAISED = Color.rgb(36, 52, 70)
    val TRACK = Color.rgb(44, 58, 74)
    val TEXT = Color.rgb(234, 240, 246)
    val MUTED = Color.rgb(159, 179, 200)
    val ACCENT = Color.rgb(96, 150, 255)
    val SOFT_ACCENT = Color.rgb(70, 92, 140)
    val GOOD = Color.rgb(102, 214, 140)
    val WARM = Color.rgb(255, 193, 77)

    fun band(band: ScoreBand) = when (band) {
        ScoreBand.HIGH -> GOOD
        ScoreBand.MID -> WARM
        ScoreBand.LOW -> Color.rgb(255, 110, 110)
        ScoreBand.UNKNOWN -> Color.rgb(120, 140, 160)
    }
}

class ScoreRingView(context: Context) : View(context) {
    private fun px(dp: Float) = dp * resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.TRACK; style = Paint.Style.STROKE; strokeWidth = px(9f); strokeCap = Paint.Cap.ROUND
    }
    private val arc = Paint(track).apply { color = Palette.band(ScoreBand.UNKNOWN) }
    private val bounds = android.graphics.RectF()

    var score: Int = -1
        set(value) { field = value; arc.color = Palette.band(Dashboard.scoreBand(value)); invalidate() }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height) - px(10f)
        val left = (width - size) / 2f
        val top = (height - size) / 2f
        bounds.set(left, top, left + size, top + size)
        canvas.drawArc(bounds, 135f, 270f, false, track)
        if (score > 0) canvas.drawArc(bounds, 135f, 270f * minOf(score, 100) / 100f, false, arc)
    }
}
