package br.cacheta

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** Cores mais claras e mais escuras de uma cor, para dar relevo. */
internal fun misturar(cor: Int, fator: Float): Int =
    if (fator < 1f) {
        Color.rgb((Color.red(cor) * fator).toInt(), (Color.green(cor) * fator).toInt(), (Color.blue(cor) * fator).toInt())
    } else {
        val f = fator - 1f
        Color.rgb(
            (Color.red(cor) + (255 - Color.red(cor)) * f).toInt(),
            (Color.green(cor) + (255 - Color.green(cor)) * f).toInt(),
            (Color.blue(cor) + (255 - Color.blue(cor)) * f).toInt()
        )
    }

/**
 * A carcaça do aparelho: retângulo de cantos arredondados, lados retos com um pequeno
 * chanfro na divisão entre a telinha e os botões, e frente lisa. Pode ser transparente,
 * mostrando o circuito por dentro.
 */
internal class CarcacaDrawable(var cor: Int, var transparente: Boolean) : Drawable() {
    /** Altura (em pixels, dentro da carcaça) em que ficam os chanfros. Negativo = sem chanfro. */
    var yDaDivisao = -1f
        set(valor) {
            if (field != valor) {
                field = valor
                invalidateSelf()
            }
        }

    private val tinta = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        tinta.style = Paint.Style.FILL
        tinta.color = Color.parseColor("#0B0B0B")
        canvas.drawRect(b, tinta)

        val margem = w * 0.014f
        val area = RectF(b.left + margem, b.top + margem, b.right - margem, b.bottom - margem)
        val caminho = Path().apply { addRoundRect(area, w * 0.09f, w * 0.09f, Path.Direction.CW) }
        if (yDaDivisao > 0f) {
            val d = w * 0.028f
            val y = b.top + yDaDivisao
            val esquerda = Path().apply {
                moveTo(area.left - 1, y - d); lineTo(area.left + d, y); lineTo(area.left - 1, y + d); close()
            }
            val direita = Path().apply {
                moveTo(area.right + 1, y - d); lineTo(area.right - d, y); lineTo(area.right + 1, y + d); close()
            }
            caminho.op(esquerda, Path.Op.DIFFERENCE)
            caminho.op(direita, Path.Op.DIFFERENCE)
        }

        tinta.color = cor
        canvas.drawPath(caminho, tinta)
        if (transparente) {
            canvas.save()
            canvas.clipPath(caminho)
            desenharCircuitos(canvas, area)
            canvas.restore()
        }
        tinta.style = Paint.Style.STROKE
        tinta.strokeWidth = max(2f, w * 0.006f)
        tinta.color = misturar(cor, 0.65f)
        canvas.drawPath(caminho, tinta)
    }

    private fun desenharCircuitos(canvas: Canvas, a: RectF) {
        val w = a.width()
        val h = a.height()
        val sorteio = Random(5)
        tinta.style = Paint.Style.STROKE
        tinta.strokeWidth = max(2f, w / 150f)
        tinta.color = Color.parseColor("#6BA38C")
        repeat(26) {
            var x = a.left + sorteio.nextFloat() * w
            var y = a.top + sorteio.nextFloat() * h
            var horizontal = sorteio.nextBoolean()
            repeat(3) {
                val tamanho = (0.05f + 0.18f * sorteio.nextFloat()) * (if (horizontal) w else h) * (if (sorteio.nextBoolean()) 1 else -1)
                val x2 = if (horizontal) (x + tamanho).coerceIn(a.left, a.right) else x
                val y2 = if (horizontal) y else (y + tamanho).coerceIn(a.top, a.bottom)
                canvas.drawLine(x, y, x2, y2, tinta)
                x = x2
                y = y2
                horizontal = !horizontal
            }
            tinta.style = Paint.Style.FILL
            canvas.drawCircle(x, y, w / 90f, tinta)
            tinta.style = Paint.Style.STROKE
        }
        tinta.style = Paint.Style.FILL
        tinta.color = Color.parseColor("#33403B")
        canvas.drawRect(a.left + w * 0.12f, a.top + h * 0.55f, a.left + w * 0.30f, a.top + h * 0.60f, tinta)
        canvas.drawRect(a.left + w * 0.66f, a.top + h * 0.20f, a.left + w * 0.88f, a.top + h * 0.25f, tinta)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/** Botão redondo com relevo, que afunda um pouco quando apertado, com o desenho de uma seta ou do giro. */
internal class BotaoRedondoDrawable(private val cor: Int, private val corDoSimbolo: Int, private val forma: Int) : Drawable() {
    private val tinta = Paint(Paint.ANTI_ALIAS_FLAG)
    private var apertado = false

    override fun isStateful(): Boolean = true

    override fun onStateChange(estado: IntArray): Boolean {
        val agora = estado.contains(android.R.attr.state_pressed)
        if (agora != apertado) {
            apertado = agora
            invalidateSelf()
            return true
        }
        return false
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val lado = min(b.width(), b.height()).toFloat()
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val r = lado / 2f * 0.97f
        val relevo = r * 0.14f

        // base escura (o encaixe na carcaça)
        tinta.style = Paint.Style.FILL
        tinta.shader = null
        tinta.color = misturar(cor, 0.45f)
        canvas.drawCircle(cx, cy + relevo * 0.5f, r, tinta)

        // face do botão
        val cyFace = cy - relevo * 0.5f + (if (apertado) relevo * 0.8f else 0f)
        val rFace = r - relevo
        tinta.shader = RadialGradient(
            cx - rFace * 0.3f, cyFace - rFace * 0.35f, rFace * 1.4f,
            misturar(cor, 1.45f), cor, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cyFace, rFace, tinta)
        tinta.shader = null
        tinta.style = Paint.Style.STROKE
        tinta.strokeWidth = max(1.5f, lado / 40f)
        tinta.color = misturar(cor, 0.6f)
        canvas.drawCircle(cx, cyFace, rFace, tinta)

        // desenho no meio
        tinta.style = Paint.Style.FILL
        tinta.color = corDoSimbolo
        val s = rFace * 0.9f
        when (forma) {
            FORMA_CIMA -> triangulo(canvas, cx, cyFace, s, 0)
            FORMA_BAIXO -> triangulo(canvas, cx, cyFace, s, 2)
            FORMA_ESQUERDA -> triangulo(canvas, cx, cyFace, s, 3)
            FORMA_DIREITA -> triangulo(canvas, cx, cyFace, s, 1)
            FORMA_GIRAR -> giro(canvas, cx, cyFace, s)
        }
    }

    /** Triângulo apontando: 0 cima, 1 direita, 2 baixo, 3 esquerda. */
    private fun triangulo(canvas: Canvas, cx: Float, cy: Float, s: Float, lado: Int) {
        val p = Path()
        val a = s * 0.5f
        when (lado) {
            0 -> { p.moveTo(cx, cy - a); p.lineTo(cx - a, cy + a * 0.7f); p.lineTo(cx + a, cy + a * 0.7f) }
            2 -> { p.moveTo(cx, cy + a); p.lineTo(cx - a, cy - a * 0.7f); p.lineTo(cx + a, cy - a * 0.7f) }
            1 -> { p.moveTo(cx + a, cy); p.lineTo(cx - a * 0.7f, cy - a); p.lineTo(cx - a * 0.7f, cy + a) }
            else -> { p.moveTo(cx - a, cy); p.lineTo(cx + a * 0.7f, cy - a); p.lineTo(cx + a * 0.7f, cy + a) }
        }
        p.close()
        canvas.drawPath(p, tinta)
    }

    private fun giro(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        val raio = s * 0.5f
        tinta.style = Paint.Style.STROKE
        tinta.strokeWidth = s * 0.14f
        val oval = RectF(cx - raio, cy - raio, cx + raio, cy + raio)
        val inicio = -60f
        val varredura = 270f
        canvas.drawArc(oval, inicio, varredura, false, tinta)
        // ponta da seta no fim do arco
        val ang = (inicio + varredura) * PI.toFloat() / 180f
        val px = cx + raio * cos(ang)
        val py = cy + raio * sin(ang)
        val tx = -sin(ang)
        val ty = cos(ang)
        val nx = cos(ang)
        val ny = sin(ang)
        val h = s * 0.3f
        val larg = s * 0.26f
        val cabeca = Path().apply {
            moveTo(px + tx * h, py + ty * h)
            lineTo(px + nx * larg, py + ny * larg)
            lineTo(px - nx * larg, py - ny * larg)
            close()
        }
        tinta.style = Paint.Style.FILL
        canvas.drawPath(cabeca, tinta)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        const val FORMA_NENHUMA = 0
        const val FORMA_CIMA = 1
        const val FORMA_BAIXO = 2
        const val FORMA_ESQUERDA = 3
        const val FORMA_DIREITA = 4
        const val FORMA_GIRAR = 5
    }
}
