package it.vantaggi.scoreboardessential.shared.cartelli

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Picture
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.animation.AnimationUtils
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import it.vantaggi.scoreboardessential.shared.R
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Il foglio di un cartello segnapunti, che gira sugli anelli quando il suo contenuto cambia.
 *
 * ```text
 * Transition name: Page flip
 * Trigger: cambia la faccia del foglio (punti, game, chi serve)
 * Source state: il foglio di prima
 * Destination state: il foglio nuovo
 * Persistent element: asta e anelli, che stanno fuori da questa vista
 * Spatial relationship: avanti il foglio vecchio si alza dagli anelli e scopre il nuovo; indietro il foglio
 *   nuovo torna giu' e copre il vecchio
 * Animated properties: l'angolo attorno al bordo in alto (0-90 gradi), disegnato qui; niente layout
 * Duration: duration_flip, in proporzione all'angolo che manca (almeno [DURATA_MINIMA_MS]), con ease_standard
 * Interruption behavior: un cambio nello stesso verso chiude il giro in corso e ne parte uno nuovo; il ritorno
 *   alla faccia di prima inverte dall'angolo di adesso; la stessa faccia non tocca niente
 * Reduced-motion fallback: la faccia cambia subito
 * Purpose: far vedere che il punteggio e' cambiato e in che verso
 * ```
 *
 * I figli sono il foglio VERO e portano sempre la faccia nuova, dal primo istante: tocchi, TalkBack e regione live
 * non aspettano il giro. In volo c'e' solo un disegno, una [Picture] della faccia, dipinta sopra i figli in
 * [dispatchDraw]: nessuna vista in piu', niente da toccare e niente da leggere.
 *
 * Il foglio in volo si allarga in basso di circa il 3% (l'occhio sta a [OCCHIO_IN_ALTEZZE] altezze): chi lo
 * contiene deve avere `clipChildren="false"`.
 */
class FoglioCheGira
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0,
    ) : FrameLayout(context, attrs, defStyleAttr) {
        private val durataDelGiroMs: Int
        private val curva: TimeInterpolator
        private val spessoreDelBordo: Float
        private val ombra: Float
        private val pennelloDelBordo = Paint()
        private val pennelloDellOmbra = Paint()
        private val coloreDelBordo: Int

        /** Il foglio in volo e, solo tornando indietro, quello fermo che copre i figli. */
        private var inVolo: Picture? = null
        private var fermoSopra: Picture? = null

        /** Tornando giu' il foglio in volo e' la faccia nuova: si disegna al primo fotogramma, a layout fatto. */
        private var daRegistrare = false

        private var animatore: ValueAnimator? = null

        /** `false` finche' il giro appena partito non e' andato a schermo nemmeno una volta. */
        private var visto = false

        /** 0 il foglio e' giu', 1 e' alzato di 90 gradi, di taglio. */
        var alzata: Float = 0f
            private set

        /** La faccia a schermo e quella da cui e' partito il giro in corso. */
        private var faccia: Any? = null
        private var facciaDiPartenza: Any? = null
        private var avanti = true

        private val matrice = Matrix()
        private val angoliDelFoglio = FloatArray(8)
        private val angoliInVolo = FloatArray(8)

        /** `true` mentre il foglio gira. */
        val gira: Boolean get() = animatore != null

        /** Quanti giri sono partiti: serve ai test. */
        var giriPartiti = 0
            private set

        init {
            val valori = context.obtainStyledAttributes(attrs, R.styleable.FoglioCheGira, defStyleAttr, 0)
            durataDelGiroMs = valori.getInt(R.styleable.FoglioCheGira_durataDelGiro, 0)
            val idDellaCurva = valori.getResourceId(R.styleable.FoglioCheGira_curvaDelGiro, 0)
            curva = if (idDellaCurva == 0) LinearInterpolator() else AnimationUtils.loadInterpolator(context, idDellaCurva)
            spessoreDelBordo = valori.getDimension(R.styleable.FoglioCheGira_spessoreDelBordo, 0f)
            coloreDelBordo = valori.getColor(R.styleable.FoglioCheGira_coloreDelBordo, Color.TRANSPARENT)
            ombra = valori.getFloat(R.styleable.FoglioCheGira_ombraDelGiro, 0f)
            valori.recycle()
        }

        /**
         * Porta il foglio alla [nuova] faccia, che [aggiorna] scrive nei figli. [verso] e' [AVANTI], [INDIETRO] o
         * [FERMO]; con [FERMO] il cambio e' immediato, e cosi' quando il foglio non e' ancora a schermo o le
         * animazioni di sistema sono spente. [nuova] si confronta con equals: due facce uguali sono lo stesso foglio.
         */
        fun cambia(
            nuova: Any,
            verso: Int,
            aggiorna: () -> Unit,
        ) {
            if (nuova == faccia) {
                // La stessa faccia riemessa non tocca il giro in corso. I figli si riscrivono lo stesso.
                aggiorna()
                return
            }
            val siMuove = verso != FERMO && faccia != null && isLaidOut && isShown && width > 0 && height > 0 && !movimentoRidotto()
            if (!siMuove) {
                ferma()
                faccia = nuova
                aggiorna()
                return
            }
            val versoNuovo = verso > 0
            if (gira && !visto) {
                accorpa(nuova, versoNuovo, aggiorna)
                return
            }
            if (gira && versoNuovo != avanti && nuova == facciaDiPartenza) {
                inverti(nuova, versoNuovo, aggiorna)
                return
            }
            ferma()
            val vecchia = ritratto()
            facciaDiPartenza = faccia
            faccia = nuova
            avanti = versoNuovo
            aggiorna()
            lancia(vecchia)
        }

        /** Chiude il giro in corso: la faccia nuova e' gia' nei figli, il foglio in volo sparisce. */
        fun ferma() {
            val attuale = animatore
            animatore = null
            attuale?.cancel()
            inVolo = null
            fermoSopra = null
            daRegistrare = false
            facciaDiPartenza = null
            alzata = 0f
            if (attuale != null) invalidate()
        }

        /**
         * Un altro cambio prima che il giro si sia visto (una coda di punti dall'orologio): il giro resta uno, dal
         * foglio che si vedeva davvero a quello finale.
         */
        private fun accorpa(
            nuova: Any,
            versoNuovo: Boolean,
            aggiorna: () -> Unit,
        ) {
            val partenza = facciaDiPartenza
            val aSchermo = if (avanti) inVolo else fermoSopra
            ferma()
            faccia = nuova
            avanti = versoNuovo
            aggiorna()
            if (nuova == partenza || aSchermo == null) return
            facciaDiPartenza = partenza
            lancia(aSchermo)
        }

        /** Parte un giro intero che lascia [vecchia]: sopra tutto se si alza, ferma sotto il foglio che scende se no. */
        private fun lancia(vecchia: Picture) {
            if (avanti) {
                inVolo = vecchia
                parti(da = 0f, a = 1f)
            } else {
                fermoSopra = vecchia
                daRegistrare = true
                parti(da = 1f, a = 0f)
            }
        }

        /** Il foglio torna da dove e' venuto, dall'angolo in cui si trova. */
        private fun inverti(
            nuova: Any,
            versoNuovo: Boolean,
            aggiorna: () -> Unit,
        ) {
            val attuale = animatore
            animatore = null
            attuale?.cancel()
            // Il foglio che sta tornando giu' non e' ancora stato disegnato: adesso i figli hanno la sua faccia.
            if (daRegistrare) registraIlFoglioInVolo()
            // Scendendo, il foglio in volo torna a coprire quello che adesso sta nei figli: lo si ritrae prima che cambi.
            fermoSopra = if (versoNuovo) null else ritratto()
            facciaDiPartenza = faccia
            faccia = nuova
            avanti = versoNuovo
            aggiorna()
            parti(da = alzata, a = if (versoNuovo) 1f else 0f)
            visto = true
        }

        private fun parti(
            da: Float,
            a: Float,
        ) {
            alzata = da
            visto = false
            giriPartiti++
            val corsa =
                ValueAnimator.ofFloat(da, a).apply {
                    duration = max(DURATA_MINIMA_MS, (durataDelGiroMs * kotlin.math.abs(a - da)).roundToLong())
                    interpolator = curva
                    addUpdateListener {
                        alzata = it.animatedValue as Float
                        invalidate()
                    }
                    addListener(
                        object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) {
                                if (animatore === animation) ferma()
                            }
                        },
                    )
                }
            animatore = corsa
            corsa.start()
            invalidate()
        }

        /** I figli come sono adesso, impaginati se un cambio appena fatto non lo e' ancora. */
        private fun ritratto(): Picture {
            for (i in 0 until childCount) {
                val figlio = getChildAt(i)
                if (!figlio.isLayoutRequested || figlio.visibility == View.GONE) continue
                figlio.measure(
                    MeasureSpec.makeMeasureSpec(figlio.width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(figlio.height, MeasureSpec.EXACTLY),
                )
                figlio.layout(figlio.left, figlio.top, figlio.right, figlio.bottom)
            }
            val disegno = Picture()
            super.dispatchDraw(disegno.beginRecording(width, height))
            disegno.endRecording()
            return disegno
        }

        private fun registraIlFoglioInVolo() {
            daRegistrare = false
            inVolo = ritratto()
        }

        override fun dispatchDraw(canvas: Canvas) {
            super.dispatchDraw(canvas)
            if (animatore == null) return
            visto = true
            if (daRegistrare) registraIlFoglioInVolo()
            fermoSopra?.let(canvas::drawPicture)
            inVolo?.let { disegnaInVolo(canvas, it) }
        }

        private fun disegnaInVolo(
            canvas: Canvas,
            foglio: Picture,
        ) {
            val angolo = alzata * Math.PI / 2
            val occhio = OCCHIO_IN_ALTEZZE * height
            // Il bordo in basso viene verso chi guarda: si allarga di poco e si accorcia col coseno.
            val scala = (occhio / (occhio - height * sin(angolo))).toFloat()
            val fondo = (height * cos(angolo)).toFloat() * scala
            val largo = width * scala
            val sinistra = (width - largo) / 2
            if (fondo >= 1f && prepara(sinistra, largo, fondo)) {
                canvas.save()
                canvas.concat(matrice)
                canvas.drawPicture(foglio)
                if (ombra > 0f) {
                    pennelloDellOmbra.color = Color.argb((ombra * alzata * 255).toInt(), 0, 0, 0)
                    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), pennelloDellOmbra)
                }
                canvas.restore()
            }
            if (spessoreDelBordo > 0f) {
                pennelloDelBordo.color = coloreDelBordo
                pennelloDelBordo.alpha = (min(1f, alzata * BORDO_PIENO_DA) * Color.alpha(coloreDelBordo)).toInt()
                canvas.drawRect(
                    sinistra,
                    max(0f, fondo - spessoreDelBordo),
                    sinistra + largo,
                    max(spessoreDelBordo, fondo),
                    pennelloDelBordo,
                )
            }
        }

        private fun prepara(
            sinistra: Float,
            largo: Float,
            fondo: Float,
        ): Boolean {
            val w = width.toFloat()
            val h = height.toFloat()
            // In ordine: alto a sinistra, alto a destra, basso a destra, basso a sinistra. In alto resta agli anelli.
            angoliDelFoglio[2] = w
            angoliDelFoglio[4] = w
            angoliDelFoglio[5] = h
            angoliDelFoglio[7] = h
            angoliInVolo[2] = w
            angoliInVolo[4] = sinistra + largo
            angoliInVolo[5] = fondo
            angoliInVolo[6] = sinistra
            angoliInVolo[7] = fondo
            return matrice.setPolyToPoly(angoliDelFoglio, 0, angoliInVolo, 0, 4)
        }

        override fun onSizeChanged(
            w: Int,
            h: Int,
            oldw: Int,
            oldh: Int,
        ) {
            super.onSizeChanged(w, h, oldw, oldh)
            // I ritratti hanno la misura di prima.
            ferma()
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            ferma()
        }

        private fun movimentoRidotto() =
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        companion object {
            const val AVANTI = 1
            const val INDIETRO = -1
            const val FERMO = 0

            private const val DURATA_MINIMA_MS = 100L
            private const val OCCHIO_IN_ALTEZZE = 30f

            /** Il bordo diventa pieno nel primo ottavo del giro: a foglio giu' non c'e'. */
            private const val BORDO_PIENO_DA = 8f
        }
    }
