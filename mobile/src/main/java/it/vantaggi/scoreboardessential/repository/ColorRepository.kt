package it.vantaggi.scoreboardessential.repository

import android.content.Context
import androidx.core.content.ContextCompat
import it.vantaggi.scoreboardessential.R

/**
 * I colori predefiniti delle due squadre: arancio (lato 1) e celeste (lato 2), i due cartelli dell'icona. Valgono solo
 * finche' l'utente non sceglie un colore: le preferenze salvano la scelta e mai il predefinito, quindi chi non ha mai
 * scelto passa ai nuovi da solo e chi ha scelto (anche i vecchi lime e ciano) li tiene.
 */
class ColorRepository(
    private val context: Context,
) {
    fun getTeam1DefaultColor(): Int = ContextCompat.getColor(context, R.color.team_side_1)

    fun getTeam2DefaultColor(): Int = ContextCompat.getColor(context, R.color.team_side_2)
}
