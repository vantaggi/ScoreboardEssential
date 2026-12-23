package it.vantaggi.scoreboardessential.domain.models

import it.vantaggi.scoreboardessential.database.PlayerWithRoles

data class MatchReportData(
    val team1Name: String,
    val team1Score: Int,
    val team1Color: Int?,
    val team1Players: List<PlayerWithRoles>,
    val team2Name: String,
    val team2Score: Int,
    val team2Color: Int?,
    val team2Players: List<PlayerWithRoles>,
    val matchEvents: List<MatchEvent>,
    /** Sport, inizio e durata: la riga sotto il titolo. Quello che manca non si scrive. */
    val sportId: String? = null,
    val startedAt: Long? = null,
    val elapsedMillis: Long? = null,
)
