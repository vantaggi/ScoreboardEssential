package it.vantaggi.scoreboardessential.views

import android.content.Context
import android.graphics.drawable.LayerDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.domain.models.Formation

/**
 * Custom View che disegna una formazione tattica in stile "campo da calcio"
 * Refactored to use FrameLayout and View markers instead of Canvas drawing.
 */
class FormationView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0,
    ) : FrameLayout(context, attrs, defStyleAttr) {
        private var formation: Formation? = null
        private var onPlayerClickListener: ((PlayerWithRoles) -> Unit)? = null

        init {
            // Imposta il background del campo
            background = ContextCompat.getDrawable(context, R.drawable.bg_football_field)?.mutate()
        }

        fun setFormation(formation: Formation) {
            this.formation = formation
            updateViews()
        }

        fun setOnPlayerClickListener(listener: (PlayerWithRoles) -> Unit) {
            this.onPlayerClickListener = listener
        }

        override fun onSizeChanged(
            w: Int,
            h: Int,
            oldw: Int,
            oldh: Int,
        ) {
            super.onSizeChanged(w, h, oldw, oldh)
            // Aggiorna le posizioni quando la dimensione cambia
            if (formation != null) {
                updateViews()
            }
        }

        // Il primo e l'ultimo segnaposto non toccano la linea del campo.
        private val bordo = resources.getDimensionPixelSize(R.dimen.space_8)

        /** Quanto e' alto un segnaposto col carattere di adesso: decide l'altezza minima del campo. */
        private val altezzaDelSegnaposto: Int by lazy {
            val campione = LayoutInflater.from(context).inflate(R.layout.view_formation_player_marker, this, false)
            val libera = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            campione.measure(libera, libera)
            campione.measuredHeight
        }

        private fun updateViews() {
            // Se la view non ha ancora dimensioni, aspetta
            if (width == 0 || height == 0) return

            val currentFormation = formation ?: return

            removeAllViews()
            mostraIlCerchioSeCiSta()

            // Quattro fasce uguali, l'attacco in alto e il portiere in basso; il campo e' alto almeno quanto i
            // quattro segnaposto (onMeasure). Con le percentuali di prima (90 e 75) il difensore copriva il
            // portiere, e il nome del portiere finiva sotto il bordo.
            val fwdY = 0.125f
            val midY = 0.375f
            val defY = 0.625f
            val gkY = 0.875f

            val inflater = LayoutInflater.from(context)

            addPlayersRow(currentFormation.goalkeeper, gkY, inflater)
            addPlayersRow(currentFormation.defenders, defY, inflater)
            addPlayersRow(currentFormation.midfielders, midY, inflater)
            addPlayersRow(currentFormation.forwards, fwdY, inflater)
        }

        /** Il cerchio sta fra la fascia di centrocampo e quella della difesa: se non c'e' spazio, passava dietro i nomi. */
        private fun mostraIlCerchioSeCiSta() {
            val spazioFraLeFasce = (height - 2 * bordo) / LINEE - altezzaDelSegnaposto
            val ciSta = spazioFraLeFasce >= resources.getDimensionPixelSize(R.dimen.cerchio_di_centrocampo)
            (background as? LayerDrawable)?.findDrawableByLayerId(R.id.cerchio_di_centrocampo)?.alpha = if (ciSta) OPACO else 0
        }

        private fun addPlayersRow(
            players: List<PlayerWithRoles>,
            yPercent: Float,
            inflater: LayoutInflater,
        ) {
            if (players.isEmpty()) return

            val count = players.size
            // Una casella uguale per giocatore: nome e avatar non la superano, cosi' i nomi lunghi finiscono coi
            // puntini invece di scriversi uno sopra l'altro.
            val casella = width.toFloat() / count

            players.forEachIndexed { index, player ->
                val playerView = inflater.inflate(R.layout.view_formation_player_marker, this, false)

                // Setup dati giocatore
                val cardView = playerView.findViewById<MaterialCardView>(R.id.card_avatar)
                val initialText = playerView.findViewById<TextView>(R.id.text_initial)
                val nameText = playerView.findViewById<TextView>(R.id.text_name)

                val initial =
                    player.player.playerName
                        .firstOrNull()
                        ?.uppercase() ?: "?"
                initialText.text = initial
                nameText.text = player.player.playerName

                // Setup click listener
                playerView.setOnClickListener {
                    onPlayerClickListener?.invoke(player)
                }

                // Misura la view per centrarla correttamente
                playerView.measure(
                    MeasureSpec.makeMeasureSpec(casella.toInt(), MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                )

                val viewWidth = playerView.measuredWidth
                val viewHeight = playerView.measuredHeight

                // Calcola posizione
                val cx = casella * (index + 0.5f)
                val cy = bordo + (height - 2 * bordo) * yPercent

                val left = (cx - viewWidth / 2).toInt()
                val top = (cy - viewHeight / 2).toInt()

                val params = LayoutParams(viewWidth, viewHeight)
                params.leftMargin = left
                params.topMargin = top

                playerView.layoutParams = params
                addView(playerView)
            }
        }

        override fun onMeasure(
            widthMeasureSpec: Int,
            heightMeasureSpec: Int,
        ) {
            // Mantieni aspect ratio 2:3
            val widthMode = MeasureSpec.getMode(widthMeasureSpec)
            val widthSize = MeasureSpec.getSize(widthMeasureSpec)

            val desiredWidth = widthSize
            // Se width è UNSPECIFIED (es. ScrollView), potremmo avere problemi, ma assumiamo MATCH_PARENT o fisso
            val desiredHeight = maxOf((desiredWidth * 1.5f).toInt(), LINEE * altezzaDelSegnaposto + 2 * bordo)

            val newWidthSpec = MeasureSpec.makeMeasureSpec(desiredWidth, MeasureSpec.EXACTLY)
            val newHeightSpec = MeasureSpec.makeMeasureSpec(desiredHeight, MeasureSpec.EXACTLY)

            super.onMeasure(newWidthSpec, newHeightSpec)
        }

        private companion object {
            const val LINEE = 4
            const val OPACO = 255
        }
    }
