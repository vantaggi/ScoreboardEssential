package it.vantaggi.scoreboardessential.utils

import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.widget.TextView
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.core.TeamInk

/**
 * Il nome di una squadra nel foglio PARTITA (rose, coppie, formazioni): testo primario e il colore della
 * squadra solo come barretta di 4dp sul bordo iniziale (G-6). Niente blocco pieno con il testo sopra:
 * il colore sta nella grafica e la leggibilita' non dipende da lui. La barretta e' il colore scelto, o
 * [TeamInk.graphicOn] se sul fondo del gruppo non arriva a 3:1.
 *
 * Il report PDF sta su carta chiara (G-8): li' [sfondoChiaro] fa scurire la barretta con
 * [TeamInk.graphicOnLight] invece di schiarirla, e [testo] e' l'inchiostro della carta.
 */
fun TextView.etichettaConBarretta(
    colore: Int,
    sfondo: Int = context.getColor(R.color.background_surface),
    testo: Int = context.getColor(R.color.text_primary),
    sfondoChiaro: Boolean = false,
) {
    val densita = resources.displayMetrics.density
    val barretta =
        GradientDrawable().apply {
            setColor(if (sfondoChiaro) TeamInk.graphicOnLight(colore, sfondo) else TeamInk.graphicOnSurface(colore, sfondo))
            cornerRadius = 2 * densita
        }
    background =
        LayerDrawable(arrayOf(barretta)).apply {
            setLayerWidth(0, (4 * densita).toInt())
            setLayerGravity(0, Gravity.START or Gravity.FILL_VERTICAL)
        }
    setPaddingRelative((12 * densita).toInt(), (2 * densita).toInt(), 0, (2 * densita).toInt())
    setTextColor(testo)
}
