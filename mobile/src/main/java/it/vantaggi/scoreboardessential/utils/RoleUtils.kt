package it.vantaggi.scoreboardessential.utils

import android.content.Context
import androidx.annotation.StringRes
import it.vantaggi.scoreboardessential.R

/**
 * I ruoli si distinguono per la sigla e per il nome, mai per il colore: la categoria non ha piu' una
 * tinta (rosa, ciano, giallo e verde erano colori Street, e il colore da solo non dice un ruolo).
 *
 * Il database tiene i ruoli e le categorie in italiano, che sono anche le loro chiavi (le statistiche e i moduli
 * filtrano su «ATTACCO»). A schermo si passa sempre da qui, che li dice nella lingua in uso: prima chi usava l'app
 * in inglese sceglieva fra «Terzino Sinistro» e «Seconda Punta». Un nome che non e' fra i predefiniti resta com'e'.
 */
object RoleUtils {
    private class Ruolo(
        @StringRes val nome: Int,
        @StringRes val sigla: Int,
    )

    private val ruoli =
        mapOf(
            "Portiere" to Ruolo(R.string.role_goalkeeper, R.string.role_goalkeeper_short),
            "Difensore Centrale" to Ruolo(R.string.role_centre_back, R.string.role_centre_back_short),
            "Terzino Sinistro" to Ruolo(R.string.role_left_back, R.string.role_left_back_short),
            "Terzino Destro" to Ruolo(R.string.role_right_back, R.string.role_right_back_short),
            "Libero" to Ruolo(R.string.role_sweeper, R.string.role_sweeper_short),
            "Mediano" to Ruolo(R.string.role_defensive_midfielder, R.string.role_defensive_midfielder_short),
            "Centrocampista Centrale" to Ruolo(R.string.role_central_midfielder, R.string.role_central_midfielder_short),
            "Trequartista" to Ruolo(R.string.role_attacking_midfielder, R.string.role_attacking_midfielder_short),
            "Esterno Sinistro" to Ruolo(R.string.role_left_midfielder, R.string.role_left_midfielder_short),
            "Esterno Destro" to Ruolo(R.string.role_right_midfielder, R.string.role_right_midfielder_short),
            "Ala Sinistra" to Ruolo(R.string.role_left_winger, R.string.role_left_winger_short),
            "Ala Destra" to Ruolo(R.string.role_right_winger, R.string.role_right_winger_short),
            "Seconda Punta" to Ruolo(R.string.role_second_striker, R.string.role_second_striker_short),
            "Centravanti" to Ruolo(R.string.role_striker, R.string.role_striker_short),
        )

    private val categorie =
        mapOf(
            "PORTA" to R.string.role_category_goal,
            "DIFESA" to R.string.role_category_defence,
            "CENTROCAMPO" to R.string.role_category_midfield,
            "ATTACCO" to R.string.role_category_attack,
        )

    fun nome(
        context: Context,
        roleName: String,
    ): String = ruoli[roleName]?.let { context.getString(it.nome) } ?: roleName

    fun categoria(
        context: Context,
        category: String,
    ): String = categorie[category]?.let { context.getString(it) } ?: category

    fun getRoleAbbreviation(
        context: Context,
        roleName: String,
    ): String {
        ruoli[roleName]?.let { return context.getString(it.sigla) }
        // Un nome non predefinito: le iniziali delle prime tre parole, o le prime tre lettere.
        val words = roleName.split(" ").filter { it.isNotEmpty() }
        return if (words.size > 1) {
            words.map { it.first().uppercase() }.take(3).joinToString("")
        } else {
            roleName.trim().take(3).uppercase()
        }
    }
}
