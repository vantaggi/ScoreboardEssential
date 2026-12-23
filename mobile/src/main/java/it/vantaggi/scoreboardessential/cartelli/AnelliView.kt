package it.vantaggi.scoreboardessential.cartelli

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import it.vantaggi.scoreboardessential.R

/**
 * Gli anelli che tengono i fogli all'asta: stanno davanti ai fogli e non si muovono mai. Disegna due anelli per
 * ognuno dei `fogli` affiancati, con lo stesso stacco che hanno i fogli; la grandezza segue l'altezza della vista.
 * E' solo un disegno: niente tocchi e niente TalkBack.
 */
class AnelliView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0,
    ) : View(context, attrs, defStyleAttr) {
        /** Quanti fogli tiene l'asta: uno solo quando stanno uno sotto l'altro. */
        var fogli: Int = 2
            set(valore) {
                field = valore
                invalidate()
            }
        private val stacco: Float
        private val anello = Path()
        private val pennello =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
            }

        init {
            val valori = context.obtainStyledAttributes(attrs, R.styleable.AnelliView, defStyleAttr, 0)
            fogli = valori.getInt(R.styleable.AnelliView_fogli, 2)
            stacco = valori.getDimension(R.styleable.AnelliView_staccoFraIFogli, 0f)
            pennello.color = valori.getColor(R.styleable.AnelliView_coloreDegliAnelli, context.getColor(R.color.ferro))
            valori.recycle()
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onSizeChanged(
            w: Int,
            h: Int,
            oldw: Int,
            oldh: Int,
        ) {
            pennello.strokeWidth = disegnaAnello(anello, h.toFloat())
        }

        override fun onDraw(canvas: Canvas) {
            val largo = (width - stacco * (fogli - 1)) / fogli
            for (foglio in 0 until fogli) {
                for (dove in FondoDelFoglio.POSIZIONI_DEGLI_ANELLI) {
                    canvas.save()
                    canvas.translate(foglio * (largo + stacco) + largo * dove, 0f)
                    canvas.drawPath(anello, pennello)
                    canvas.restore()
                }
            }
        }

        internal companion object {
            private const val ALTEZZA_DEL_DISEGNO = 40f
            private const val SPESSORE = 5f
            private const val RAGGIO = 6f
            private const val GAMBO = 30f
            private const val SPALLA = 11f
            private const val PUNTA = 15f

            /**
             * Mette in [anello] un anello alto [altezza], centrato su x = 0, e dice quanto e' spesso il tratto. Il disegno
             * e' alto 40 unita': il gambo esce dal foro (30), sale, gira attorno all'asta e torna davanti.
             */
            fun disegnaAnello(
                anello: Path,
                altezza: Float,
            ): Float {
                val u = altezza / ALTEZZA_DEL_DISEGNO
                anello.reset()
                anello.moveTo(-RAGGIO * u, GAMBO * u)
                anello.lineTo(-RAGGIO * u, SPALLA * u)
                anello.arcTo(-RAGGIO * u, (SPALLA - RAGGIO) * u, RAGGIO * u, (SPALLA + RAGGIO) * u, 180f, 180f, false)
                anello.lineTo(RAGGIO * u, PUNTA * u)
                return SPESSORE * u
            }
        }
    }
