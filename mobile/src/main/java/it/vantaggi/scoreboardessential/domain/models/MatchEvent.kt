package it.vantaggi.scoreboardessential.domain.models

import androidx.annotation.StringRes
import it.vantaggi.scoreboardessential.core.GameLine

/**
 * Natura dell'evento, separata dal testo mostrato.
 *
 * Prima il letterale "Goal" faceva entrambi i lavori: era la copia visibile all'utente E la
 * chiave con cui annullamento, log e report riconoscevano una marcatura. Tradurlo o rinominarlo
 * avrebbe rotto in silenzio tre confronti sparsi, e persisterlo avrebbe congelato una stringa di
 * presentazione dentro i dati.
 */
enum class MatchEventType {
    /** Una marcatura attribuibile a un giocatore. */
    SCORE,

    /**
     * Un game chiuso, nel registro del padel e del tennis. Non sta mai in `matchEvents` (la
     * striscia e il report leggono da li'): nasce da `MatchNarrative` per la sola vista del foglio
     * PARTITA, con il game in [MatchEvent.game].
     */
    GAME,

    /**
     * La scelta di chi serve (`ScoringEvent.ServeChoice`): una riga del motore, che ANNULLA toglie
     * come un punto, ma non un punto. La striscia la distingue da una correzione.
     */
    SERVE,

    /** Tutto il resto: inizio partita, timer, correzioni, annullamenti. */
    INFO,
}

/** Il testo di una riga del registro prima di scriverlo: la risorsa e i suoi argomenti, per rifarlo in un'altra lingua. */
data class VoceDelRegistro(
    @StringRes val testo: Int,
    val argomenti: List<Any> = emptyList(),
)

data class MatchEvent(
    val timestamp: String,
    val event: String,
    val team: Int? = null,
    val player: String? = null,
    val playerRole: String? = null,
    val type: MatchEventType = MatchEventType.INFO,
    /**
     * Posizione, nel registro del motore, del punto a cui questa riga si riferisce.
     *
     * Serve ad attribuire un marcatore DOPO: senza, una riga del registro non avrebbe modo di
     * dire quale dei punti sia il suo, e l'unico aggancio sarebbe la posizione relativa fra due
     * liste che contengono cose diverse -- il registro del motore ha solo i punti, questo ha
     * anche gli avvii, i timer e le correzioni.
     */
    val engineIndex: Int? = null,
    /**
     * Chi ha segnato, quando lo si sa.
     *
     * E' il segnale affidabile di "attribuito". [player] non lo e': quando il marcatore manca
     * contiene comunque il nome della SQUADRA, quindi non e' mai nullo e non distingue i due casi.
     */
    val playerId: Int? = null,
    /** Il game, quando la riga e' di tipo [MatchEventType.GAME]; [team] e [player] sono chi l'ha vinto. */
    val game: GameLine? = null,
    /** Il punteggio subito dopo questa riga, lato 1 per primo: lo mostrano i cartellini. Null se la riga non lo cambia. */
    val dopo: Pair<Int, Int>? = null,
    /** Da dove viene [event]. Null per i punti e i game, che la schermata scrive da se'. */
    val voce: VoceDelRegistro? = null,
    /** I ruoli del marcatore come stanno nel database; [playerRole] e' lo stesso nella lingua in uso. Null senza marcatore. */
    val ruoli: List<String>? = null,
    /** Quante righe uguali di fila rappresenta questa, nella sola vista del foglio PARTITA (`righeUnite`). */
    val volte: Int = 1,
)
