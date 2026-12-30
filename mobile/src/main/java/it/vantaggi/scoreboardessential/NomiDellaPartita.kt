package it.vantaggi.scoreboardessential

import it.vantaggi.scoreboardessential.database.PlayerWithRoles

/** Il testo di un campo di "Chi gioca?" e, se il campo e' nato gia' pieno, il giocatore che ci stava. */
data class NomeScritto(
    val testo: String,
    val originale: Int? = null,
)

private fun List<PlayerWithRoles>.conId(id: Int?) = firstOrNull { it.player.playerId == id }

/** Il giocatore di prima, se il suo nome non e' stato toccato. */
private fun NomeScritto.intatto(inApp: List<PlayerWithRoles>): PlayerWithRoles? =
    inApp.conId(originale)?.takeIf { it.player.playerName == testo }

/**
 * I posti (squadra e campo, da 0) che ripetono un nome gia' scritto prima, maiuscole a parte. Due omonimi che c'erano
 * gia', e che nessuno ha toccato, sono due persone e vanno bene.
 */
internal fun nomiRipetuti(
    squadre: List<List<NomeScritto>>,
    inApp: List<PlayerWithRoles>,
): List<Pair<Int, Int>> {
    val visti = mutableMapOf<String, NomeScritto>()
    val ripetuti = mutableListOf<Pair<Int, Int>>()
    squadre.forEachIndexed { squadra, campi ->
        campi.forEachIndexed { campo, scritto ->
            val chiave = NomeGiocatore.pulito(scritto.testo).lowercase()
            if (chiave.isEmpty()) return@forEachIndexed
            val prima = visti.putIfAbsent(chiave, scritto) ?: return@forEachIndexed
            val dueOmonimi = prima.intatto(inApp) != null && scritto.intatto(inApp) != null && prima.originale != scritto.originale
            if (!dueOmonimi) ripetuti += squadra to campo
        }
    }
    return ripetuti
}

/**
 * Chi sono i nomi scritti, squadra per squadra e senza i campi vuoti: il giocatore che stava nel campo se il nome e'
 * rimasto quello, se no chi nell'app ha lo stesso nome (come l'ospite della Serata), se no null: e' da creare.
 */
internal fun giocatoriPer(
    squadre: List<List<NomeScritto>>,
    inApp: List<PlayerWithRoles>,
): List<List<Pair<String, PlayerWithRoles?>>> {
    val presi = squadre.flatten().mapNotNull { it.intatto(inApp)?.player?.playerId }.toMutableSet()
    return squadre.map { campi ->
        campi.filter { it.testo.isNotBlank() }.map { scritto ->
            val nome = NomeGiocatore.pulito(scritto.testo)
            val giocatore =
                scritto.intatto(inApp)
                    ?: inApp.firstOrNull { it.player.playerId !in presi && it.player.playerName.equals(nome, ignoreCase = true) }
            giocatore?.let { presi += it.player.playerId }
            nome to giocatore
        }
    }
}
