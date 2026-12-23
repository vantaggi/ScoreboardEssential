package it.vantaggi.scoreboardessential.cartelli

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.res.ResourcesCompat
import it.vantaggi.scoreboardessential.R
import kotlin.math.min
import it.vantaggi.scoreboardessential.shared.R as SharedR

/**
 * Due fogli in mostra: il segno dell'app dove non si gioca (benvenuto, scelta dello sport, scelta del tema, storico
 * vuoto). E' solo un disegno: chi lo usa scrive accanto le parole, e TalkBack non lo legge.
 */
class FogliInMostra
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0,
    ) : View(context, attrs, defStyleAttr) {
        /** Le due facce: foglio, cifra e il suo inchiostro. */
        data class Faccia(
            val foglio: FondoDelFoglio,
            val cifra: String,
            val inchiostro: Int,
        )

        private var facce: List<Faccia> = emptyList()
        private val conAnelli: Boolean

        /** Sopra le cifre c'e' il nome della squadra (il PDF): le cifre stanno piu' in basso e lasciano quel posto. */
        private val conNome: Boolean
        private val pennello = Paint(Paint.ANTI_ALIAS_FLAG)
        private val sagoma = Path()
        private val anello = Path()
        private val riquadro = RectF()

        init {
            val valori = context.obtainStyledAttributes(attrs, R.styleable.FogliInMostra, defStyleAttr, 0)
            conAnelli = valori.getBoolean(R.styleable.FogliInMostra_conAnelli, false)
            conNome = valori.getBoolean(R.styleable.FogliInMostra_conNome, false)
            valori.recycle()
            pennello.typeface = ResourcesCompat.getFont(context, SharedR.font.anton)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun mostra(
            sinistra: Faccia,
            destra: Faccia,
        ) {
            facce = listOf(sinistra, destra)
            invalidate()
        }

        /** Due cifre nei colori predefiniti dei lati, coi fogli di [cartelli]. */
        fun mostra(
            cifre: Pair<String, String>,
            cartelli: Cartelli = Cartelli(context),
        ) {
            mostra(faccia(1, cifre.first, cartelli), faccia(2, cifre.second, cartelli))
        }

        /** La faccia di un lato coi fogli di [cartelli], nel suo colore predefinito se non se ne da' un altro. */
        fun faccia(
            lato: Int,
            cifra: String,
            cartelli: Cartelli,
            colore: Int = context.getColor(if (lato == 1) R.color.team_side_1 else R.color.team_side_2),
        ): Faccia {
            val scala = if (conAnelli) 1f else SCALA_IN_PICCOLO
            return Faccia(
                cartelli.foglioAppeso(colore, lato, appeso = conAnelli, scala = scala),
                cifra,
                cartelli.inchiostroDellaCifra(colore),
            )
        }

        override fun onDraw(canvas: Canvas) {
            if (facce.isEmpty()) return
            val stacco = resources.getDimension(R.dimen.space_4)
            val alto = resources.getDimension(if (conAnelli) R.dimen.fogli_dall_alto else R.dimen.space_4)
            val asta = resources.getDimension(if (conAnelli) R.dimen.asta_altezza else R.dimen.space_4)
            val astaDallAlto = if (conAnelli) resources.getDimension(R.dimen.asta_dall_alto) else 0f
            pennello.style = Paint.Style.FILL
            pennello.color = context.getColor(R.color.ferro)
            canvas.drawRect(0f, astaDallAlto, width.toFloat(), astaDallAlto + asta, pennello)
            val margine = if (conAnelli) resources.getDimension(R.dimen.space_16) else stacco
            val largo = (width - 2 * margine - stacco) / 2
            // Una misura sola per i due fogli: la cifra piu' larga decide, e il «40» accanto ad «AV» resta alto uguale.
            val altezza = height - alto
            pennello.textSize = PROVA
            val piuLarga = facce.maxOf { pennello.measureText(it.cifra) }
            val misura =
                min(
                    altezza * (if (conNome) ALTEZZA_SOTTO_IL_NOME else ALTEZZA_DELLA_CIFRA),
                    PROVA * largo * LARGHEZZA_DELLA_CIFRA / piuLarga,
                )
            facce.forEachIndexed { indice, faccia ->
                val sinistra = margine + indice * (largo + stacco)
                faccia.foglio.setBounds(sinistra.toInt(), alto.toInt(), (sinistra + largo).toInt(), height)
                faccia.foglio.draw(canvas)
                pennello.style = Paint.Style.FILL
                pennello.color = faccia.inchiostro
                pennello.textSize = misura
                pennello.textAlign = Paint.Align.CENTER
                // Al centro va la cifra vera, non la sua riga: la sagoma toglie lo spazio sopra e sotto del carattere.
                sagoma.reset()
                pennello.getTextPath(CAMPIONE, 0, 1, 0f, 0f, sagoma)
                sagoma.computeBounds(riquadro, true)
                val centro = alto + altezza * (if (conNome) CENTRO_SOTTO_IL_NOME else CENTRO_DELLA_CIFRA)
                canvas.drawText(faccia.cifra, sinistra + largo / 2, centro - riquadro.centerY(), pennello)
                pennello.textAlign = Paint.Align.LEFT
            }
            if (conAnelli) disegnaGliAnelli(canvas, margine, largo, stacco)
        }

        private fun disegnaGliAnelli(
            canvas: Canvas,
            margine: Float,
            largo: Float,
            stacco: Float,
        ) {
            pennello.style = Paint.Style.STROKE
            pennello.strokeCap = Paint.Cap.ROUND
            pennello.strokeWidth = AnelliView.disegnaAnello(anello, resources.getDimension(R.dimen.anelli_altezza))
            pennello.color = context.getColor(R.color.text_secondary)
            facce.indices.forEach { indice ->
                FondoDelFoglio.POSIZIONI_DEGLI_ANELLI.forEach { dove ->
                    canvas.save()
                    canvas.translate(margine + indice * (largo + stacco) + largo * dove, resources.getDimension(R.dimen.anelli_dall_alto))
                    canvas.drawPath(anello, pennello)
                    canvas.restore()
                }
            }
        }

        companion object {
            /** Senza asta i fogli sono miniature alte un terzo: testata e fascia si riducono con loro. */
            private const val SCALA_IN_PICCOLO = 0.4f
            private const val PROVA = 100f
            private const val CAMPIONE = "0"
            private const val ALTEZZA_DELLA_CIFRA = 0.62f
            private const val LARGHEZZA_DELLA_CIFRA = 0.82f
            private const val CENTRO_DELLA_CIFRA = 0.5f
            private const val ALTEZZA_SOTTO_IL_NOME = 0.56f
            private const val CENTRO_SOTTO_IL_NOME = 0.63f

            /** Un foglio senza squadra: per dire che non c'e' ancora niente. */
            fun vuoto(context: Context): Faccia = senzaSquadra(context, "0", context.getColor(R.color.text_secondary))

            /** Una cifra che non e' di nessuna squadra (il tempo). */
            fun senzaSquadra(
                context: Context,
                cifra: String,
                inchiostro: Int = context.getColor(R.color.text_primary),
            ): Faccia = Faccia(Cartelli(context).foglioSenzaSquadra(), cifra, inchiostro)
        }
    }
