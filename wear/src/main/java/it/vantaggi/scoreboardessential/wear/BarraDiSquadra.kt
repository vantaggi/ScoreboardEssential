package it.vantaggi.scoreboardessential.wear

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import it.vantaggi.scoreboardessential.core.TeamInk

/**
 * La barra del colore di una squadra: sotto la cifra del quadrante, accanto a un nome, sotto il titolo del
 * marcatore. Quella del lato 2 e' spezzata in due tratti lungo il verso piu' lungo, cosi' il lato si riconosce
 * anche senza il colore (due squadre con lo stesso colore, chi non li distingue, il sole).
 */
internal class BarraDiSquadra(
    val colore: Int,
    val spezzata: Boolean,
    private val stacco: Int,
) : Drawable() {
    private val pennello = Paint().apply { color = colore }

    override fun draw(canvas: Canvas) {
        val area = bounds
        if (!spezzata) {
            canvas.drawRect(area, pennello)
            return
        }
        // Tratti di pixel interi e uguali: se avanza un pixel va al vuoto.
        val distesa = area.width() >= area.height()
        val tratto = ((if (distesa) area.width() else area.height()) - stacco) / 2
        canvas.save()
        canvas.translate(area.left.toFloat(), area.top.toFloat())
        val largo = area.width().toFloat()
        val alto = area.height().toFloat()
        if (distesa) {
            canvas.drawRect(0f, 0f, tratto.toFloat(), alto, pennello)
            canvas.drawRect(largo - tratto, 0f, largo, alto, pennello)
        } else {
            canvas.drawRect(0f, 0f, largo, tratto.toFloat(), pennello)
            canvas.drawRect(0f, alto - tratto, largo, alto, pennello)
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        pennello.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        pennello.colorFilter = colorFilter
    }

    @Deprecated("Lo chiede Drawable")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Mette la barra del [lato] (1 o 2) su questa vista: il colore e' solo grafica, portato a 3:1 sul nero. */
internal fun View.mostraLaBarra(
    lato: Int,
    colore: Int,
) {
    background =
        BarraDiSquadra(
            colore = TeamInk.graphicOnBlack(colore) or TeamInk.NERO,
            spezzata = lato == 2,
            stacco = resources.getDimensionPixelSize(R.dimen.team_bar_gap),
        )
}
