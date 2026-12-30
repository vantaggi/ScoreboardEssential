package it.vantaggi.scoreboardessential.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.view.marginStart
import it.vantaggi.scoreboardessential.R
import kotlin.math.ceil

/**
 * Lo stato dell'orologio nella testata del foglio Partita, fra il titolo e Chiudi: icona e parola. La parola c'e'
 * solo se entra intera: su uno schermo stretto col testo doppio resta l'icona, e accanto a un titolo lungo nemmeno
 * quella (lo stato e' anche in cima al tabellone). Si decide mentre si misura, perche'
 * cambiare la visibilita' a disposizione gia' fatta lasciava l'icona al posto di prima.
 */
class StatoDellOrologioView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : LinearLayout(context, attrs) {
        override fun onMeasure(
            widthMeasureSpec: Int,
            heightMeasureSpec: Int,
        ) {
            val icona = findViewById<View>(R.id.watch_status_icon)
            val parola = findViewById<TextView>(R.id.watch_status_text)
            val serve = icona.layoutParams.width + parola.marginStart + ceil(parola.paint.measureText(parola.text.toString()))
            val spazio = MeasureSpec.getSize(widthMeasureSpec)
            parola.isVisible = serve <= spazio
            icona.isVisible = icona.layoutParams.width <= spazio
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }
