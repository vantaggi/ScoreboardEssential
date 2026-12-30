package it.vantaggi.scoreboardessential

import it.vantaggi.scoreboardessential.core.MatchNarrative
import it.vantaggi.scoreboardessential.domain.models.MatchEvent
import it.vantaggi.scoreboardessential.domain.models.MatchEventType

/**
 * Il registro a schermo del padel e del tennis: una riga per game al posto di una per punto.
 *
 * [registro] e' quello del ViewModel, in ordine cronologico inverso, con una riga per punto. Se
 * [narrativa] e' null (calcio) si restituisce com'e'. Altrimenti:
 *
 *  - i punti spariscono e le righe dei game vengono da [narrativa], cioe' dal registro del motore:
 *    un game esiste se il motore l'ha chiuso, e se un annullamento lo riapre la sua riga non c'e'
 *    piu', senza che nessuno la tolga;
 *  - le righe che il motore non conosce (partita pronta, ANNULLATO, partita ripresa...) restano,
 *    ognuna al suo posto. Il posto lo da' il punto del motore che le precede: la riga informativa
 *    si mette subito dopo l'ultima riga con un `engineIndex` piu' vecchia di lei, e la riga di un
 *    game sta all'indice del punto che l'ha chiuso. Ne' i punti ne' i game si cercano per
 *    posizione fra due liste che contengono cose diverse.
 *
 * Il game ancora aperto non ha riga: il tabellone e la striscia dicono gia' il punto in corso.
 * Sta fuori dal ViewModel perche' e' una funzione pura, e si prova da sola.
 */
internal fun registroAGame(
    registro: List<MatchEvent>,
    narrativa: MatchNarrative?,
    nomeSquadra1: String,
    nomeSquadra2: String,
): List<MatchEvent> {
    if (narrativa == null) return registro

    // Chiave di posizione sull'asse degli indici del motore: i game e le righe del motore stanno
    // sull'intero, le righe informative a meta' fra l'indice che le precede e il successivo.
    val dellaPartita = ArrayList<Pair<Double, MatchEvent>>()
    var ultimoIndice = -1
    // Dal piu' vecchio al piu' nuovo, perche' una riga informativa guarda quella che la precede.
    for (riga in registro.asReversed()) {
        val indice = riga.engineIndex
        when {
            indice != null -> {
                ultimoIndice = indice
                // Il punto e' sostituito dalla riga del suo game; le altre righe del motore, come una
                // correzione, che nel padel non esiste, restano.
                if (riga.type != MatchEventType.SCORE) dellaPartita.add(indice.toDouble() to riga)
            }

            else -> {
                dellaPartita.add(ultimoIndice + MEZZO to riga)
            }
        }
    }
    for (game in narrativa.games) {
        val nome = if (game.winner == 1) nomeSquadra1 else nomeSquadra2
        dellaPartita.add(
            game.lastLogIndex.toDouble() to
                MatchEvent(
                    timestamp = "",
                    // Non si mostra: e' la chiave con cui DiffUtil riconosce la riga fra due liste.
                    event = "Game ${game.index + 1}",
                    team = game.winner,
                    player = nome,
                    type = MatchEventType.GAME,
                    engineIndex = game.lastLogIndex,
                    game = game,
                    dopo = game.gamesAfter[0] to game.gamesAfter[1],
                ),
        )
    }
    // sortedBy e' stabile: a parita' di chiave resta l'ordine di inserimento, cioe' il cronologico.
    return dellaPartita.sortedBy { it.first }.map { it.second }.asReversed()
}

/**
 * Le righe del calcio che cambiano il punteggio (i gol e le correzioni) col risultato subito dopo di loro. [punteggi]
 * e' un punteggio per ogni evento del motore, nel suo ordine.
 */
internal fun conIlRisultato(
    registro: List<MatchEvent>,
    punteggi: List<Pair<Int, Int>>,
): List<MatchEvent> = registro.map { riga -> riga.engineIndex?.let(punteggi::getOrNull)?.let { riga.copy(dopo = it) } ?: riga }

/**
 * Le righe informative uguali e di fila (sei correzioni alla stessa squadra, due avvii del portiere) in una sola, che
 * tiene minuto e punteggio della piu' recente e dice quante sono. [registro] e' dal piu' nuovo al piu' vecchio. I gol e
 * i game non si uniscono mai: ognuno ha il suo marcatore o il suo risultato.
 */
internal fun righeUnite(registro: List<MatchEvent>): List<MatchEvent> {
    val unite = ArrayList<MatchEvent>()
    for (riga in registro) {
        val recente = unite.lastOrNull()
        if (recente != null && riga.type == MatchEventType.INFO && recente.type == riga.type &&
            recente.event == riga.event && recente.team == riga.team
        ) {
            unite[unite.lastIndex] = recente.copy(volte = recente.volte + 1)
        } else {
            unite.add(riga)
        }
    }
    return unite
}

/** Un registro piu' lungo di cosi' parte chiuso. Una riga in piu' delle recenti: per nasconderne una sola non serve un comando. */
internal const val RIGHE_SENZA_COMANDO = 6

/** Le azioni piu' recenti che si vedono a registro chiuso. */
internal const val RIGHE_RECENTI = 5

private const val MEZZO = 0.5
