package it.vantaggi.scoreboardessential.cartelli

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/** Una fascia orizzontale del foglio: [altezza] px a [distanza] px dall'alto, o dal basso con [dalBasso]. */
data class Fascia(
    val distanza: Float,
    val altezza: Float,
    val colore: Int,
    val dalBasso: Boolean = false,
)

/**
 * Il disegno di un foglio: un corpo pieno, le sue fasce, un contorno se il colore non si stacca dal fondo, e i
 * fori in cui passano gli anelli. Lo compone [Cartelli], che sa quali colori valgono in ogni tema; qui ci sono
 * solo forme, in pixel.
 */
class FondoDelFoglio(
    val corpo: Int,
    val fasce: List<Fascia> = emptyList(),
    private val raggioInAlto: Float = 0f,
    private val raggioInBasso: Float = 0f,
    val contorno: Int? = null,
    private val spessoreDelContorno: Float = 0f,
    private val fori: Fori? = null,
) : Drawable() {
    /** I due fori: raggio, distanza dal bordo in alto e il colore di quello che si vede dietro. */
    data class Fori(
        val raggio: Float,
        val dallAlto: Float,
        val colore: Int,
    )

    private val pennello = Paint(Paint.ANTI_ALIAS_FLAG)
    private val forma = Path()
    private val filo = Path()

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        forma.reset()
        forma.addRoundRect(RectF(bounds), raggi(0f), Path.Direction.CW)
        filo.reset()
        val meta = spessoreDelContorno / 2
        filo.addRoundRect(RectF(bounds).apply { inset(meta, meta) }, raggi(meta), Path.Direction.CW)
    }

    private fun raggi(meno: Float): FloatArray {
        val alto = (raggioInAlto - meno).coerceAtLeast(0f)
        val basso = (raggioInBasso - meno).coerceAtLeast(0f)
        return floatArrayOf(alto, alto, alto, alto, basso, basso, basso, basso)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        pennello.style = Paint.Style.FILL
        pennello.color = corpo
        canvas.drawPath(forma, pennello)
        if (fasce.isNotEmpty()) {
            canvas.save()
            canvas.clipPath(forma)
            for (fascia in fasce) {
                pennello.color = fascia.colore
                val alto = if (fascia.dalBasso) b.bottom - fascia.distanza - fascia.altezza else b.top + fascia.distanza
                canvas.drawRect(b.left.toFloat(), alto, b.right.toFloat(), alto + fascia.altezza, pennello)
            }
            canvas.restore()
        }
        if (contorno != null && spessoreDelContorno > 0f) {
            pennello.style = Paint.Style.STROKE
            pennello.strokeWidth = spessoreDelContorno
            pennello.color = contorno
            canvas.drawPath(filo, pennello)
        }
        fori?.let {
            pennello.style = Paint.Style.FILL
            pennello.color = it.colore
            for (dove in POSIZIONI_DEGLI_ANELLI) canvas.drawCircle(b.left + b.width() * dove, b.top + it.dallAlto, it.raggio, pennello)
        }
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Serve ancora alla classe base")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** Dove stanno i due anelli lungo un foglio, in frazione della larghezza. */
        val POSIZIONI_DEGLI_ANELLI = floatArrayOf(0.26f, 0.74f)
    }
}
