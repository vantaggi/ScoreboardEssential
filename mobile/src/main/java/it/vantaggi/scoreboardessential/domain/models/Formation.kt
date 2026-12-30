package it.vantaggi.scoreboardessential.domain.models

import it.vantaggi.scoreboardessential.database.PlayerWithRoles

/**
* Rappresenta una formazione tattica
*/
data class Formation(
    val goalkeeper: List<PlayerWithRoles>,
    val defenders: List<PlayerWithRoles>,
    val midfielders: List<PlayerWithRoles>,
    val forwards: List<PlayerWithRoles>,
) {
/**
* Ritorna la formazione in formato stringa (es. "4-4-2")
*/
    fun getFormationString(): String = "${defenders.size}-${midfielders.size}-${forwards.size}"

/**
* Verifica se la formazione è valida (almeno un portiere)
*/
    fun isValid(): Boolean = goalkeeper.isNotEmpty()

    companion object {
        /**
         * Il modulo di una squadra (es. "2-1-1"), o null: ci vogliono il portiere e un ruolo per ciascuno, perche' chi
         * non ce l'ha finirebbe a centrocampo e il modulo sarebbe inventato.
         */
        fun modulo(players: List<PlayerWithRoles>): String? =
            fromPlayers(players)
                .takeIf { it.isValid() && players.all { giocatore -> giocatore.roles.isNotEmpty() } }
                ?.getFormationString()

        /** Dalla porta all'attacco; chi non ha un ruolo resta in fondo, nell'ordine di prima. */
        fun dallaPorta(players: List<PlayerWithRoles>): List<PlayerWithRoles> {
            val reparti = listOf("PORTA", "DIFESA", "CENTROCAMPO", "ATTACCO")
            return players.sortedBy { giocatore ->
                giocatore.roles.firstOrNull()?.let { reparti.indexOf(it.category).takeIf { posto -> posto >= 0 } } ?: reparti.size
            }
        }

/**
* Crea una formazione dai giocatori, raggruppandoli per categoria di ruolo
*/
        fun fromPlayers(players: List<PlayerWithRoles>): Formation {
            val goalkeeper = mutableListOf<PlayerWithRoles>()
            val defenders = mutableListOf<PlayerWithRoles>()
            val midfielders = mutableListOf<PlayerWithRoles>()
            val forwards = mutableListOf<PlayerWithRoles>()

            players.forEach { player ->
// Prendi il primo ruolo come principale
                val primaryRole = player.roles.firstOrNull()
                when (primaryRole?.category) {
                    "PORTA" -> {
                        goalkeeper.add(player)
                    }

                    "DIFESA" -> {
                        defenders.add(player)
                    }

                    "CENTROCAMPO" -> {
                        midfielders.add(player)
                    }

                    "ATTACCO" -> {
                        forwards.add(player)
                    }

                    else -> {
// Fallback: se non ha ruolo o ruolo sconosciuto, metti a centrocampo
                        midfielders.add(player)
                    }
                }
            }

            return Formation(
                goalkeeper = goalkeeper,
                defenders = defenders,
                midfielders = midfielders,
                forwards = forwards,
            )
        }
    }
}
