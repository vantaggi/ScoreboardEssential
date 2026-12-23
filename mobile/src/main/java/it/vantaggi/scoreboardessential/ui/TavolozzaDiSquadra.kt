package it.vantaggi.scoreboardessential.ui

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.cartelli.Cartelli
import it.vantaggi.scoreboardessential.core.TeamInk

/**
 * Gli otto colori di squadra: caselle col nome sotto, quattro per riga (due col testo grande). Quello scelto ha l'anello
 * d'inchiostro e il numero della squadra; quello dell'altra squadra porta il suo numero, cosi' non si prende per sbaglio.
 * Il primo e il secondo sono i predefiniti dei due lati.
 */
class TavolozzaDiSquadra
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : LinearLayout(context, attrs) {
        private val cartelli = Cartelli(context)
        private var allaScelta: (Int) -> Unit = {}
        private val celle: List<LinearLayout>

        init {
            orientation = VERTICAL
            val perRiga = if (resources.configuration.fontScale >= SCALA_A_DUE) 2 else 4
            celle =
                colori.chunked(perRiga).withIndex().flatMap { (numero, gruppo) ->
                    val riga = LinearLayout(context)
                    addView(riga, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                    gruppo.mapIndexed { posto, colore ->
                        val indice = numero * perRiga + posto
                        val cella = LayoutInflater.from(context).inflate(R.layout.item_colore, riga, false) as LinearLayout
                        cella.id = caselle[indice]
                        cella.findViewById<TextView>(R.id.colore_nome).setText(nomi[indice])
                        cella.setOnClickListener { allaScelta(context.getColor(colore)) }
                        riga.addView(cella)
                        cella
                    }
                }
        }

        fun quandoSiSceglie(azione: (Int) -> Unit) {
            allaScelta = azione
        }

        /** Segna [scelto] per la squadra [lato]; [altro] e' il colore dell'altra squadra. */
        fun mostra(
            lato: Int,
            scelto: Int,
            altro: Int?,
        ) {
            celle.forEachIndexed { indice, cella ->
                val colore = context.getColor(colori[indice])
                val campione = cella.findViewById<TextView>(R.id.colore_campione)
                val diChi =
                    when (colore) {
                        scelto -> lato
                        altro -> LATI - lato
                        else -> null
                    }
                campione.background = cartelli.cartellino(colore, diChi ?: 1)
                campione.setTextColor(TeamInk.on(colore))
                campione.text = diChi?.toString().orEmpty()
                val nome = context.getString(nomi[indice])
                cella.contentDescription =
                    if (diChi == null || diChi == lato) nome else context.getString(R.string.team_color_used, nome, diChi)
                cella.comeOpzione(colore == scelto)
            }
        }

        companion object {
            private const val SCALA_A_DUE = 1.5f

            /** La somma dei due lati: tolto uno resta l'altro. */
            private const val LATI = 3

            val colori =
                listOf(
                    R.color.user_1,
                    R.color.user_2,
                    R.color.user_3,
                    R.color.user_4,
                    R.color.user_5,
                    R.color.user_6,
                    R.color.user_7,
                    R.color.user_8,
                )

            val caselle =
                listOf(R.id.user_1, R.id.user_2, R.id.user_3, R.id.user_4, R.id.user_5, R.id.user_6, R.id.user_7, R.id.user_8)

            private val nomi =
                listOf(
                    R.string.team_palette_name_1,
                    R.string.team_palette_name_2,
                    R.string.team_palette_name_3,
                    R.string.team_palette_name_4,
                    R.string.team_palette_name_5,
                    R.string.team_palette_name_6,
                    R.string.team_palette_name_7,
                    R.string.team_palette_name_8,
                )
        }
    }
