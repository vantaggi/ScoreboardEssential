package it.vantaggi.scoreboardessential.ui

import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import it.vantaggi.scoreboardessential.R

/**
 * Aggiunge a questa fila una mattonella col numero grande e la sua parola; tutte larghe uguali. Col testo grande la fila
 * diventa una colonna: tre mattonelle affiancate spezzerebbero le parole. TalkBack legge «Partite: 12».
 */
fun LinearLayout.aggiungiMattonella(
    numero: String,
    parola: String,
): View {
    val vista = LayoutInflater.from(context).inflate(R.layout.item_mattonella_numero, this, false)
    vista.findViewById<TextView>(R.id.tile_number).text = numero
    vista.findViewById<TextView>(R.id.tile_label).text = parola
    vista.contentDescription = context.getString(R.string.tile_description, parola, numero)
    val inColonna = resources.configuration.fontScale >= SCALA_IN_COLONNA
    orientation = if (inColonna) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
    val stacco = if (childCount == 0) 0 else resources.getDimensionPixelSize(R.dimen.space_8)
    vista.layoutParams =
        if (inColonna) {
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = stacco
            }
        } else {
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = stacco }
        }
    addView(vista)
    return vista
}

private const val SCALA_IN_COLONNA = 1.5f
