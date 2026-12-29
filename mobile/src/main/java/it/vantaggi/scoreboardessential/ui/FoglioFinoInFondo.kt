package it.vantaggi.scoreboardessential.ui

import android.content.Context
import android.util.AttributeSet
import androidx.core.widget.NestedScrollView

/**
 * Il foglio Partita: alto quanto il contenuto, ma se allo schermo intero manca meno della barra di stato lo riempie.
 * In quel caso BottomSheetBehavior lo tratta come alto quanto lo schermo e lo appoggia in cima, senza rimisurarlo:
 * cio' che mancava restava scoperto in basso, coi comandi della partita in vista.
 */
class FoglioFinoInFondo
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : NestedScrollView(context, attrs) {
        override fun onMeasure(
            widthMeasureSpec: Int,
            heightMeasureSpec: Int,
        ) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.AT_MOST) return
            val schermo = MeasureSpec.getSize(heightMeasureSpec)
            // paddingTop e' la barra di stato: la mette MainActivity.
            if (schermo - measuredHeight in 1 until paddingTop) setMeasuredDimension(measuredWidth, schermo)
        }
    }
