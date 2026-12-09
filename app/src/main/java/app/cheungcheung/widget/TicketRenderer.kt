package app.cheungcheung.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import app.cheungcheung.data.FloorSpec
import app.cheungcheung.data.Repo
import app.cheungcheung.data.TicketState
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 주차권 배치 (dp). 위젯·앱의 투명 버튼이 같은 값을 쓴다. */
data class TicketGeometry(val widthDp: Float, val heightDp: Float) {
    val compact = widthDp < 230f || heightDp < 100f
    val buttonAreaDp = (heightDp * 0.38f).coerceIn(56f, 76f)
    val tearYDp = heightDp - buttonAreaDp
    val buttonPadDp = 12f
    val buttonGapDp = 5f
    val buttonHeightDp = (buttonAreaDp - 22f).coerceAtMost(50f)
}

/** 디자인 시안의 종이 주차권을 Canvas 로 그린다 (양쪽 홈, 절취선, 기울어진 도장). */
object TicketRenderer {
    private class Palette(dark: Boolean) {
        val paper = if (dark) 0xFF2A2926.toInt() else 0xFFFBF9F3.toInt()
        val ink = if (dark) 0xFFEDE8DC.toInt() else 0xFF23221F.toInt()
        val sub = if (dark) 0xFFABA597.toInt() else 0xFF5E5B53.toInt()
        val line = if (dark) 0xFF4A4842.toInt() else 0xFFD6CFBE.toInt()
        val faded = if (dark) 0xFF6F6B62.toInt() else 0xFFA9A497.toInt()
    }

    private var fonts: Triple<Typeface, Typeface, Typeface>? = null
    private fun fonts(ctx: Context) = fonts ?: Triple(
        Typeface.createFromAsset(ctx.assets, "fonts/BarlowCondensed-ExtraBold.ttf"),
        Typeface.createFromAsset(ctx.assets, "fonts/IBMPlexMono-Regular.ttf"),
        Typeface.createFromAsset(ctx.assets, "fonts/IBMPlexMono-SemiBold.ttf"),
    ).also { fonts = it }

    private val dateFmt = DateTimeFormatter.ofPattern("MM.dd E", Locale.KOREAN)
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    /** 화면에 보일 문구 */
    fun texts(state: TicketState): Triple<String, String, String> {
        val r = state.record
        if (r?.floor == null) return Triple("눌러서 기록", "--:--", "")
        val at = r.recordedAt?.let { Repo.millisToLocal(it) }
        val time = "IN " + (at?.format(timeFmt) ?: "--:--")
        val date = at?.format(dateFmt) ?: r.date
        val label = when {
            state.active -> "오늘 주차"
            r.btReconnectAt != null -> "지난 기록 · " + Repo.millisToLocal(r.btReconnectAt).format(timeFmt) + " 출차"
            else -> "지난 기록"
        }
        return Triple(label, time, date)
    }

    fun render(ctx: Context, state: TicketState, spec: FloorSpec, widthDp: Float, heightDp: Float, dark: Boolean, maxPixels: Int = 900_000): Bitmap {
        val g = TicketGeometry(widthDp, heightDp)
        var d = ctx.resources.displayMetrics.density
        val px = widthDp * heightDp * d * d
        if (px > maxPixels) d *= kotlin.math.sqrt(maxPixels / px)
        val w = (widthDp * d).toInt().coerceAtLeast(1)
        val h = (heightDp * d).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val pal = Palette(dark)
        if (g.compact) drawCompact(ctx, c, state, spec, dark, w, h, d, pal) else drawFull(ctx, c, state, spec, dark, g, w, h, d, pal)
        return bmp
    }

    private fun paint(color: Int, tf: Typeface? = null, sizePx: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        tf?.let { typeface = it }
        if (sizePx > 0) textSize = sizePx
    }

    private fun drawFull(ctx: Context, c: Canvas, state: TicketState, spec: FloorSpec, dark: Boolean, g: TicketGeometry, w: Int, h: Int, d: Float, pal: Palette) {
        val (barlow, mono, monoSemi) = fonts(ctx)
        val tearY = g.tearYDp * d

        // 종이 + 양쪽 홈
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 6 * d, 6 * d, paint(pal.paper))
        val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        c.drawCircle(0f, tearY, 9 * d, clear)
        c.drawCircle(w.toFloat(), tearY, 9 * d, clear)

        // 절취선
        c.drawLine(14 * d, tearY, w - 14 * d, tearY, paint(pal.line).apply {
            style = Paint.Style.STROKE; strokeWidth = 2 * d; pathEffect = DashPathEffect(floatArrayOf(6 * d, 5 * d), 0f)
        })

        // 왼쪽 위 이름표
        val labelP = paint(pal.sub, Typeface.DEFAULT, 11 * d)
        c.drawText("층층 · 회사 주차장", 18 * d, 14 * d - labelP.ascent(), labelP)

        // 도장
        val stampTop = 14 * d + 14 * d + 8 * d
        val sh = (tearY - stampTop - 12 * d).coerceIn(30 * d, 96 * d)
        val sw = sh * 1.48f
        val box = RectF(18 * d, stampTop, 18 * d + sw, stampTop + sh)
        val floor = state.floor
        if (floor == null) {
            c.drawRoundRect(box, 5 * d, 5 * d, paint(pal.sub).apply {
                style = Paint.Style.STROKE; strokeWidth = 2 * d; pathEffect = DashPathEffect(floatArrayOf(5 * d, 4 * d), 0f)
            })
            val tp = paint(pal.sub, null, 13 * d).apply { textAlign = Paint.Align.CENTER }
            c.drawText("기록 없음", box.centerX(), box.centerY() - (tp.ascent() + tp.descent()) / 2, tp)
        } else {
            val color = if (state.active) spec.ink(floor, dark) else pal.faded
            drawStamp(c, box, spec.short(floor), color, barlow, d, -4f)
        }

        // 오른쪽: 라벨 / 시각 / 날짜
        val (label, time, date) = texts(state)
        val rx = w - 18 * d
        val l1 = paint(pal.sub, Typeface.DEFAULT, 11 * d).apply { textAlign = Paint.Align.RIGHT }
        val l2 = paint(if (state.active || floor == null) pal.ink else pal.faded, monoSemi, 22 * d).apply { textAlign = Paint.Align.RIGHT }
        val l3 = paint(pal.sub, mono, 13 * d).apply { textAlign = Paint.Align.RIGHT }
        val blockH = 14 * d + 4 * d + 28 * d + 4 * d + 16 * d
        var y = box.centerY() - blockH / 2
        c.drawText(label, rx, y - l1.ascent(), l1); y += 14 * d + 4 * d
        c.drawText(time, rx, y - l2.ascent(), l2); y += 28 * d + 4 * d
        if (date.isNotEmpty()) c.drawText(date, rx, y - l3.ascent(), l3)

        // 층 버튼
        val pad = g.buttonPadDp * d
        val gap = g.buttonGapDp * d
        val n = spec.count
        val bw = (w - 2 * pad - (n - 1) * gap) / n
        val bh = g.buttonHeightDp * d
        val by = tearY + (h - tearY - bh) / 2
        val tp = paint(0, barlow, (bh * 0.44f).coerceAtMost(22 * d)).apply { textAlign = Paint.Align.CENTER }
        for (i in 0 until n) {
            val r = RectF(pad + i * (bw + gap), by, pad + i * (bw + gap) + bw, by + bh)
            val col = spec.ink(i + 1, dark)
            val on = state.active && floor == i + 1
            if (on) c.drawRoundRect(r, 4 * d, 4 * d, paint(col))
            c.drawRoundRect(RectF(r.left + d, r.top + d, r.right - d, r.bottom - d), 4 * d, 4 * d,
                paint(col).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d })
            tp.color = if (on) pal.paper else col
            val label = spec.short(i + 1)
            tp.textSize = (bh * 0.44f).coerceAtMost(22 * d).coerceAtMost(bw * 0.9f / (label.length.coerceAtLeast(2) * 0.5f))
            c.drawText(label, r.centerX(), r.centerY() - (tp.ascent() + tp.descent()) / 2, tp)
        }
    }

    private fun drawCompact(ctx: Context, c: Canvas, state: TicketState, spec: FloorSpec, dark: Boolean, w: Int, h: Int, d: Float, pal: Palette) {
        val (barlow, mono, monoSemi) = fonts(ctx)
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 6 * d, 6 * d, paint(pal.paper))
        val (label, time, date) = texts(state)
        val small = paint(pal.sub, Typeface.DEFAULT, 11 * d)
        c.drawText("층층", 14 * d, 14 * d - small.ascent(), small)
        small.textAlign = Paint.Align.RIGHT
        c.drawText(date.take(5), w - 14 * d, 14 * d - small.ascent(), small)

        val sh = (h - 14 * d * 2 - 16 * d * 2).coerceAtMost(w * 0.6f / 1.48f).coerceAtLeast(24 * d)
        val sw = sh * 1.48f
        val box = RectF((w - sw) / 2, (h - sh) / 2, (w + sw) / 2, (h + sh) / 2)
        val floor = state.floor
        if (floor == null) {
            val tp = paint(pal.sub, null, 13 * d).apply { textAlign = Paint.Align.CENTER }
            c.drawText("눌러서 기록", w / 2f, h / 2f, tp)
            return
        }
        drawStamp(c, box, spec.short(floor), if (state.active) spec.ink(floor, dark) else pal.faded, barlow, d, -4f)
        val bottom = paint(if (state.active) pal.ink else pal.sub, if (state.active) monoSemi else mono, 14 * d).apply { textAlign = Paint.Align.CENTER }
        c.drawText(if (state.active) time else label.substringBefore(" ·"), w / 2f, h - 12 * d, bottom)
    }

    /** 이중 테두리 고무도장 */
    fun drawStamp(c: Canvas, box: RectF, text: String, color: Int, tf: Typeface, d: Float, angle: Float) {
        c.save()
        c.rotate(angle, box.centerX(), box.centerY())
        val alpha = (0.94f * 255).toInt()
        val outer = paint(color).apply { style = Paint.Style.STROKE; strokeWidth = 3 * d; this.alpha = alpha }
        c.drawRoundRect(RectF(box.left + 1.5f * d, box.top + 1.5f * d, box.right - 1.5f * d, box.bottom - 1.5f * d), 5 * d, 5 * d, outer)
        val inner = paint(color).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d; this.alpha = alpha }
        c.drawRoundRect(RectF(box.left + 7 * d, box.top + 7 * d, box.right - 7 * d, box.bottom - 7 * d), 3 * d, 3 * d, inner)
        val tp = paint(color, tf, box.height() * 0.72f).apply { textAlign = Paint.Align.CENTER; this.alpha = alpha }
        val maxW = box.width() - 18 * d
        if (tp.measureText(text) > maxW) tp.textSize *= maxW / tp.measureText(text)
        c.drawText(text, box.centerX(), box.centerY() - (tp.ascent() + tp.descent()) / 2, tp)
        c.restore()
    }
}
