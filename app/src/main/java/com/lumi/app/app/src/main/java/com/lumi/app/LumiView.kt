package com.lumi.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/** Desenha a Lumi (e a família dela) e entende os toques. */
class LumiView(context: Context) : View(context) {

    interface Listener {
        fun onTaps(n: Int)
        fun onDragStart()
        fun onDrag(rawX: Float, rawY: Float)
        fun onRelease(velX: Float, velY: Float)
        fun onHold()
    }

    companion object {
        const val PARADA = 0
        const val ANDANDO = 1
        const val DORMINDO = 2
        const val COMENDO = 3
        const val BRINCANDO = 4
        const val NO_AR = 5
        const val DUR_COMER = 3500L
        const val DUR_BRINCAR = 4000L
    }

    var listener: Listener? = null
    var room = false
    var selfAnimate = false
    var facing = 1
    var happyUntil = 0L
    var sadUntil = 0L
    var wakeUntil = 0L
    var hopUntil = 0L

    var modo = PARADA
        private set
    private var modoStart = 0L

    fun mudarModo(m: Int) {
        if (m != modo) {
            modo = m
            modoStart = System.currentTimeMillis()
        }
    }

    // ---------- cores ----------

    private class Pal(
        val gray: Int, val dark: Int, val mid: Int, val saddle: Int,
        val white: Int, val belly: Int, val ear: Int
    )

    private class Pose {
        var walk = false
        var air = false
        var lie = false
        var closed = false
        var happy = false
        var angry = false
        var sad = false
        var eating = false
        var eatP = 0f
        var bob = 0f
        var wag = 0f
        var tilt = 0f
        var drop = 0f
    }

    private val palLumi = Pal(
        0xFF98A3B1.toInt(), 0xFF6F7A89.toInt(), 0xFF8E98A6.toInt(), 0xFF7F8A99.toInt(),
        0xFFF2F5F8.toInt(), 0xFFEEF2F6.toInt(), 0xFFD9C3C9.toInt()
    )
    private val palVisita = Pal(
        0xFF9A8A7A.toInt(), 0xFF5E5045.toInt(), 0xFF7A6A5B.toInt(), 0xFF6E5F52.toInt(),
        0xFFEFE6DC.toInt(), 0xFFE8DED2.toInt(), 0xFFD9C3C9.toInt()
    )
    private val cNose = 0xFF2A3038.toInt()
    private val cEyeRing = 0xFF2FB5AD.toInt()
    private val cEye = 0xFF7BE8DC.toInt()
    private val cPupil = 0xFF12303A.toInt()
    private val cInk = 0xFF26323E.toInt()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val box = RectF()
    private val startTime = System.currentTimeMillis()
    private val pose = Pose()
    private val poseVisita = Pose()
    private val poseFilhote = Pose()

    // ---------- formas ----------

    private fun oval(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        box.set(cx - rx, cy - ry, cx + rx, cy + ry)
        c.drawOval(box, paint)
    }

    private fun triangle(
        c: Canvas, color: Int,
        x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float
    ) {
        paint.style = Paint.Style.FILL
        paint.color = color
        path.reset()
        path.moveTo(x1, y1)
        path.lineTo(x2, y2)
        path.lineTo(x3, y3)
        path.close()
        c.drawPath(path, paint)
    }

    private fun leg(c: Canvas, x: Float, bob: Float, lift: Float, pal: Pal, color: Int, lie: Boolean) {
        val top = -48f + bob
        val foot = -10f - lift + (if (lie) 0f else bob)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 14f
        paint.color = color
        c.drawLine(x, top, x, foot, paint)
        oval(c, x, foot + 4f, 9f, 7f, pal.belly)
    }

    private fun eye(c: Canvas, x: Float, y: Float, closed: Boolean, look: Float) {
        if (closed) {
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = 3f
            paint.color = cInk
            box.set(x - 6f, y - 3f, x + 6f, y + 9f)
            c.drawArc(box, 198f, 144f, false, paint)
        } else {
            oval(c, x, y, 9f, 10f, cEyeRing)
            oval(c, x, y, 7.4f, 8.4f, cEye)
            oval(c, x + look, y, 4f, 4.8f, cPupil)
            oval(c, x + look - 2f, y - 3f, 2f, 2f, 0xFFFFFFFF.toInt())
        }
    }

    private fun lift(o: Pose, t: Float, w: Float, ph: Float): Float =
        if (o.walk) maxOf(0f, sin(w + ph)) * 9f
        else if (o.air) 7f + sin(t * 10f + ph) * 3f
        else 0f

    /** Um lobinho inteiro, com os pés no ponto (0,0). */
    private fun wolf(c: Canvas, pal: Pal, t: Float, o: Pose, acc: Int) {
        val w = t * 9f
        val bob = o.bob + (if (o.lie) 14f else 0f)
        val liftA = lift(o, t, w, 3.1416f)
        val liftB = lift(o, t, w, 0f)

        leg(c, -34f, bob, liftA, pal, pal.dark, o.lie)
        leg(c, 40f, bob, liftB, pal, pal.dark, o.lie)

        // rabo
        c.save()
        c.translate(-56f, -66f + bob)
        c.rotate((0.5f + o.wag) * 57.29578f)
        oval(c, -30f, 0f, 36f, 12f, pal.gray)
        oval(c, -58f, 0f, 12f, 10f, pal.white)
        c.restore()

        // corpo
        oval(c, 0f, -62f + bob, 62f, 36f, pal.gray)
        oval(c, -8f, -82f + bob, 50f, 14f, pal.saddle)
        oval(c, 4f, -44f + bob, 48f, 15f, pal.belly)
        oval(c, 50f, -62f + bob, 20f, 24f, pal.white)

        leg(c, -20f, bob, liftB, pal, pal.mid, o.lie)
        leg(c, 54f, bob, liftA, pal, pal.mid, o.lie)

        // cabeça
        c.save()
        c.translate(48f + o.drop * 0.4f, -82f + bob + o.drop)
        c.rotate(-o.tilt * 57.29578f)

        val cycle = t % 4f
        val ear = if (cycle < 0.4f) sin(cycle * 25f) * 3f else 0f
        triangle(c, pal.dark, -6f, -40f, -8f, -80f + ear, 16f, -52f)
        oval(c, 16f, -20f, 36f, 32f, pal.gray)
        oval(c, 24f, -6f, 30f, 20f, pal.white)
        triangle(c, pal.mid, 22f, -50f, 44f, -82f + ear, 44f, -40f)
        triangle(c, pal.ear, 27f, -50f, 41f, -72f + ear, 41f, -46f)
        oval(c, 46f, -8f, 24f, 16f, 0xFFF8FAFC.toInt())
        oval(c, 67f, -14f, 6.5f, 5f, cNose)

        // boca
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 2.2f
        paint.color = 0xFF4A5560.toInt()
        when {
            o.eating -> {
                oval(c, 56f, 3f, 8f, 3f + abs(sin(t * 10f)) * 5f, 0xFF7A2E3C.toInt())
                val len = 28f * (1f - o.eatP)
                if (len > 5f) {
                    paint.style = Paint.Style.STROKE
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.strokeWidth = 6f
                    paint.color = 0xFFFFFFFF.toInt()
                    c.drawLine(70f, 10f, 70f + len, 10f, paint)
                    oval(c, 70f, 10f, 6f, 6f, 0xFFFFFFFF.toInt())
                    oval(c, 70f + len, 10f, 6f, 6f, 0xFFFFFFFF.toInt())
                }
            }
            o.angry -> {
                path.reset()
                path.moveTo(46f, 0f)
                path.lineTo(66f, -2f)
                c.drawPath(path, paint)
                triangle(c, 0xFFFFFFFF.toInt(), 51f, -1f, 56f, -1f, 53.5f, 5f)
                triangle(c, 0xFFFFFFFF.toInt(), 59f, -2f, 64f, -2f, 61.5f, 4f)
            }
            o.sad -> {
                path.reset()
                path.moveTo(46f, 5f)
                path.quadTo(56f, -3f, 66f, 4f)
                c.drawPath(path, paint)
            }
            else -> {
                path.reset()
                path.moveTo(46f, -1f)
                path.quadTo(56f, 7f, 66f, -2f)
                c.drawPath(path, paint)
                if (o.happy) oval(c, 56f, 6f, 6f, 7f, 0xFFF28AA3.toInt())
            }
        }

        // olhos
        val look = sin(t * 0.6f) * 2f
        eye(c, 32f, -26f, o.closed, look)
        eye(c, 9f, -26f, o.closed, look)
        if (o.angry || o.sad) {
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = 3f
            paint.color = cInk
            for (ex in floatArrayOf(9f, 32f)) {
                if (o.angry) c.drawLine(ex - 8f, -41f, ex + 8f, -35f, paint)
                else c.drawLine(ex - 8f, -35f, ex + 8f, -41f, paint)
            }
        }

        // acessórios
        when (acc) {
            1 -> {
                triangle(c, 0xFFFF8FB1.toInt(), 20f, -52f, 4f, -64f, 4f, -42f)
                triangle(c, 0xFFFF8FB1.toInt(), 20f, -52f, 36f, -64f, 36f, -42f)
                oval(c, 20f, -52f, 5f, 5f, 0xFFE0557F.toInt())
            }
            2 -> {
                triangle(c, 0xFFFFC857.toInt(), 4f, -52f, 34f, -52f, 19f, -98f)
                triangle(c, 0xFFFF8FB1.toInt(), 10f, -64f, 28f, -64f, 19f, -82f)
                oval(c, 19f, -100f, 5f, 5f, 0xFFFF8FB1.toInt())
            }
            3 -> {
                oval(c, 9f, -26f, 11f, 8f, 0xFF1D232B.toInt())
                oval(c, 32f, -26f, 11f, 8f, 0xFF1D232B.toInt())
                oval(c, 6f, -29f, 3f, 2f, 0x66FFFFFF)
                oval(c, 29f, -29f, 3f, 2f, 0x66FFFFFF)
            }
        }
        c.restore()
    }

    // ---------- desenho principal ----------

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.currentTimeMillis()
        val t = (now - startTime) / 1000f
        val dormindo = modo == DORMINDO
        val acordada = now < wakeUntil
        val feliz = now < happyUntil
        val brava = Pet.estresse >= 70f && now >= sadUntil
        val triste = !brava && (now < sadUntil || Pet.vida < 30f || Pet.fome > 88f)
        val piscou = (t % 3.6f) < 0.14f

        val o = pose
        o.walk = modo == ANDANDO
        o.air = modo == NO_AR
        o.lie = dormindo
        o.closed = (dormindo && !acordada) || piscou || feliz || now < sadUntil
        o.happy = feliz
        o.angry = brava
        o.sad = triste
        o.eating = modo == COMENDO
        o.eatP = ((now - modoStart) / DUR_COMER.toFloat()).coerceIn(0f, 1f)
        var bob = sin(t * 2f) * 1.2f
        if (dormindo) bob = sin(t * 1.2f) * 1.2f
        else if (modo == BRINCANDO) bob = -abs(sin(t * 5f)) * 6f
        else if (modo == ANDANDO) bob = sin(t * 18f) * 1.8f
        if (now < hopUntil) bob -= sin(((hopUntil - now) / 300f) * 3.1416f) * 8f
        o.bob = bob
        o.wag = if (feliz) sin(t * 20f) * 0.5f else sin(t * 3.5f) * 0.15f
        o.tilt = if (modo == BRINCANDO) sin(t * 5f) * 0.12f
        else if (feliz) sin(t * 10f) * 0.06f
        else sin(t * 0.8f) * 0.04f
        o.drop = if (dormindo) 12f else if (o.eating) 10f else 0f

        if (room) canvas.drawColor(0xFFE9E3F7.toInt())
        val s = minOf(width / 320f, height / 200f)
        canvas.save()
        canvas.translate(width / 2f, height - 24f * s)
        canvas.scale(s, s)

        val ps = if (Pet.fase == Fase.FILHOTA) 0.72f else 1f
        if (room) oval(canvas, 0f, 2f, 150f, 22f, 0xFFF6DDE8.toInt())
        oval(canvas, 8f, 3f, 66f * ps, 8f, 0x33000000)

        canvas.save()
        if (facing < 0) canvas.scale(-1f, 1f)

        // visitante (fase de cortejo)
        if (Pet.fase == Fase.CORTEJO) {
            val v = poseVisita
            v.happy = true
            v.closed = piscou
            v.bob = sin(t * 2f + 1f) * 1.2f
            v.wag = sin(t * 8f) * 0.3f
            canvas.save()
            canvas.translate(108f, 0f)
            canvas.scale(-0.45f, 0.45f)
            wolf(canvas, palVisita, t, v, 0)
            canvas.restore()
        }

        // a Lumi
        canvas.save()
        canvas.scale(ps, ps)
        wolf(canvas, palLumi, t, o, Pet.acessorio)
        canvas.restore()

        // bolinha
        if (modo == BRINCANDO) {
            val by = -14f - abs(sin(t * 5f)) * 42f
            oval(canvas, 126f, by, 11f, 11f, 0xFFE8708A.toInt())
            oval(canvas, 123f, by - 4f, 3.5f, 3.5f, 0x88FFFFFF.toInt())
        }

        // filhotinhos
        if (Pet.fase == Fase.FILHOTES) {
            val f = poseFilhote
            for (i in 0 until Pet.filhotes) {
                f.bob = sin(t * 3f + i * 2f) * 1.5f
                f.lie = dormindo
                f.closed = dormindo || piscou
                f.wag = sin(t * 10f + i) * 0.4f
                f.drop = if (dormindo) 12f else 0f
                canvas.save()
                canvas.translate(52f + i * 30f, 0f)
                canvas.scale(0.38f, 0.38f)
                wolf(canvas, if (i % 2 == 1) palVisita else palLumi, t + i, f, 0)
                canvas.restore()
            }
        }
        canvas.restore()

        // corações e "z" (sem espelhar o texto)
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        if (feliz) {
            paint.textSize = 26f
            paint.color = 0xFFFF9FB8.toInt()
            for (i in 0..2) {
                val k = (t * 0.7f + i * 0.33f) % 1f
                paint.alpha = ((1f - k) * 255f).toInt().coerceIn(0, 255)
                canvas.drawText("♥", facing * (100f * ps + i * 20f), -100f * ps - k * 60f, paint)
            }
            paint.alpha = 255
        }
        if (dormindo && !acordada) {
            paint.color = 0xFF5B4B8A.toInt()
            for (i in 0..2) {
                val k = (t * 0.4f + i * 0.33f) % 1f
                paint.textSize = 16f + i * 6f
                paint.alpha = ((1f - k) * 255f).toInt().coerceIn(0, 255)
                canvas.drawText("z", facing * (92f * ps + i * 14f + k * 10f), -80f * ps - k * 50f, paint)
            }
            paint.alpha = 255
        }
        canvas.restore()

        if (selfAnimate) postInvalidateDelayed(33L)
    }

    // ---------- toques ----------

    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var holdFired = false
    private var taps = 0
    private var vt: VelocityTracker? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private val holdRunnable = Runnable {
        holdFired = true
        listener?.onHold()
    }
    private val tapRunnable = Runnable {
        val n = taps
        taps = 0
        if (n > 0) listener?.onTaps(n)
    }

    private fun rastrear(e: MotionEvent) {
        val m = MotionEvent.obtain(e)
        m.setLocation(e.rawX, e.rawY)
        vt?.addMovement(m)
        m.recycle()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                dragging = false
                holdFired = false
                removeCallbacks(tapRunnable)
                vt?.recycle()
                vt = VelocityTracker.obtain()
                rastrear(e)
                postDelayed(holdRunnable, 1500L)
            }
            MotionEvent.ACTION_MOVE -> {
                rastrear(e)
                if (!dragging && !holdFired &&
                    hypot(e.rawX - downX, e.rawY - downY) > slop * 1.5f
                ) {
                    dragging = true
                    removeCallbacks(holdRunnable)
                    taps = 0
                    listener?.onDragStart()
                }
                if (dragging) listener?.onDrag(e.rawX, e.rawY)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(holdRunnable)
                if (dragging) {
                    rastrear(e)
                    vt?.computeCurrentVelocity(1000)
                    listener?.onRelease(vt?.xVelocity ?: 0f, vt?.yVelocity ?: 0f)
                    dragging = false
                } else if (e.actionMasked == MotionEvent.ACTION_UP && !holdFired) {
                    taps++
                    postDelayed(tapRunnable, 320L)
                }
                vt?.recycle()
                vt = null
            }
        }
        return true
    }
}

/** Barrinha de status (vida, fome, etc.). */
class BarView(context: Context, private val cor: Int, private val valor: Float) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(canvas: Canvas) {
        val rad = height / 2f
        p.color = 0xFFE3DDF0.toInt()
        r.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(r, rad, rad, p)
        p.color = cor
        r.set(0f, 0f, width * (valor / 100f).coerceIn(0f, 1f), height.toFloat())
        canvas.drawRoundRect(r, rad, rad, p)
    }
}
