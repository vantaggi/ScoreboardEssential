package it.vantaggi.scoreboardessential.wear

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.appcompat.widget.AppCompatImageButton

/**
 * Il bersaglio inferiore del quadrante: grande quanto il pollice e senza niente di disegnato. Chi si
 * vede (i tre puntini, la capsula CHI?) sta sopra come vista a parte: quando il bersaglio e' premuto lo
 * sono anche loro, cosi' danno la pressione condivisa (`?attr/pressFeedback`) degli altri comandi.
 * Prima rispondeva l'increspatura di sistema, l'unica rimasta nell'app.
 */
class BersaglioDelMenu
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : AppCompatImageButton(context, attrs) {
        internal var chiSiVede: List<View> = emptyList()

        override fun dispatchSetPressed(pressed: Boolean) {
            super.dispatchSetPressed(pressed)
            chiSiVede.forEach { it.isPressed = pressed }
        }
    }
