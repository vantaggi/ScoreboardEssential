package it.vantaggi.scoreboardessential.cartelli

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/**
 * La barra col colore di una squadra davanti a una riga (Cronaca): piena per il lato 1, spezzata in due per il
 * lato 2, cosi' i lati si riconoscono anche senza il colore. Il [contorno] c'e' solo se il colore non si stacca
 * dalla pagina: lo decide [Cartelli.barra].
 */
class BarraDiSquadra(
    val colore: Int,
    val spezzata: Boolean,
    private val stacco: Float,
    private val contorno: Int?,
    private val spessore: Float,
) : Drawable() {
    private val pennello = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val alto = bounds.top.toFloat()
        val basso = bounds.bottom.toFloat()
        if (!spezzata) return pezzo(canvas, alto, basso)
        val meta = (alto + basso) / 2
        pezzo(canvas, alto, meta - stacco / 2)
        pezzo(canvas, meta + stacco / 2, basso)
    }

    private fun pezzo(
        canvas: Canvas,
        alto: Float,
        basso: Float,
    ) {
        val sinistra = bounds.left.toFloat()
        val destra = bounds.right.toFloat()
        pennello.style = Paint.Style.FILL
        pennello.color = colore
        canvas.drawRect(sinistra, alto, destra, basso, pennello)
        if (contorno == null) return
        pennello.style = Paint.Style.STROKE
        pennello.strokeWidth = spessore
        pennello.color = contorno
        val m = spessore / 2
        canvas.drawRect(sinistra + m, alto + m, destra - m, basso - m, pennello)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(filtro: ColorFilter?) = Unit

    @Deprecated("Lo chiede Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
