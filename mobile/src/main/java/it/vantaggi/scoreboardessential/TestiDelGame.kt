package it.vantaggi.scoreboardessential

import android.content.Context
import it.vantaggi.scoreboardessential.core.GameLine
import it.vantaggi.scoreboardessential.core.GameOutcome

/**
 * I testi della riga di un game: tre righe a schermo e una frase sola per TalkBack.
 *
 * @property titolo «Game Rossi» («Super tie-break Rossi»): chi ha vinto il game. I game del set stanno accanto, nei due cartellini.
 * @property dettaglio «Tenuto», «Break» o «Tie-break 7-5»; null quando non si sa chi serviva.
 * @property chiusura «Set Rossi · 6-4» se il game chiude il set, «Partita Rossi» se chiude la
 *   partita; null per un game qualsiasi.
 * @property descrizione la frase che TalkBack legge, con i numeri a voce e non come «3-2».
 */
internal data class TestiDelGame(
    val titolo: String,
    val dettaglio: String?,
    val chiusura: String?,
    val descrizione: String,
)

/** Sta fuori dall'adapter perche' e' una funzione di [game] e del nome, e si prova da sola. */
internal fun testiDelGame(
    context: Context,
    game: GameLine,
    nomeVincitore: String,
): TestiDelGame {
    val (lato1, lato2) = game.gamesAfter
    val superTieBreak = game.outcome == GameOutcome.SUPER_TIE_BREAK
    val inGame = "$lato1-$lato2"
    val tieBreak = game.tieBreakScore?.let { (a, b) -> Triple("$a-$b", a, b) }
    // Il punteggio del tie-break e' lato 1 per primo anche lui: a voce parte dal vincitore.
    val tieBreakAVoce = tieBreak?.let { (_, a, b) -> if (game.winner == 1) a to b else b to a }

    val dettaglio =
        when (game.outcome) {
            GameOutcome.HELD -> context.getString(R.string.log_game_held)

            GameOutcome.BROKEN -> context.getString(R.string.log_game_break)

            GameOutcome.TIE_BREAK -> tieBreak?.let { context.getString(R.string.log_game_tiebreak, it.first) }

            // Il titolo dice gia' che e' un super tie-break, e i due cartellini il punteggio.
            GameOutcome.SUPER_TIE_BREAK, GameOutcome.UNKNOWN -> null
        }
    val chiusura =
        when {
            game.closesMatch -> context.getString(R.string.log_game_match, nomeVincitore)
            game.closesSet -> context.getString(R.string.log_game_set, nomeVincitore, inGame)
            else -> null
        }

    // A voce il punteggio parte da chi e' nominato nella frase, cioe' dal vincitore («Game vinto da
    // Bianchi, 3 a 2»): col lato 1 per primo Bianchi sentirebbe «2 a 3». Sullo schermo resta il
    // lato 1 per primo, come il tabellone.
    val (primo, secondo) = if (game.winner == 1) lato1 to lato2 else lato2 to lato1
    val frasi =
        buildList {
            val comeEVinto = if (superTieBreak) R.string.cd_log_super_tiebreak else R.string.cd_log_game
            add(context.getString(comeEVinto, nomeVincitore, primo, secondo))
            when (game.outcome) {
                GameOutcome.HELD -> {
                    add(context.getString(R.string.cd_log_game_held))
                }

                GameOutcome.BROKEN -> {
                    add(context.getString(R.string.cd_log_game_break))
                }

                GameOutcome.TIE_BREAK -> {
                    tieBreakAVoce?.let { (a, b) -> add(context.getString(R.string.cd_log_game_tiebreak, nomeVincitore, a, b)) }
                }

                GameOutcome.SUPER_TIE_BREAK, GameOutcome.UNKNOWN -> {
                    Unit
                }
            }
            if (game.closesSet && !superTieBreak) add(context.getString(R.string.cd_log_game_set, nomeVincitore, primo, secondo))
            if (game.closesMatch) add(context.getString(R.string.cd_log_game_match, nomeVincitore))
        }

    return TestiDelGame(
        titolo = context.getString(if (superTieBreak) R.string.log_super_tiebreak else R.string.log_game, nomeVincitore),
        dettaglio = dettaglio,
        chiusura = chiusura,
        descrizione = frasi.joinToString(". "),
    )
}
