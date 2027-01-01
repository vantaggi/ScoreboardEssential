package it.vantaggi.scoreboardessential.core

/*
 * In che verso gira il cartello di un lato, letto da due tabelloni: quello di prima e quello di adesso.
 * Qui e non in un modulo solo perche' telefono e polso si fanno la stessa domanda sugli stessi dati, in
 * stringhe, e due risposte diverse sarebbero due app che si muovono in modo opposto.
 */

/** Il verso di un foglio: avanti si alza dagli anelli, indietro torna giu', fermo non gira. */
enum class VersoDelFoglio { AVANTI, INDIETRO, FERMO }

/** Quello che un tabellone dice di un lato e della partita: basta per decidere il verso. */
data class TabelloneInParole(
    val punti1: String,
    val punti2: String,
    /** I game dal lato 1, come li scrive [RacketRules]: "6-4 · 3-2"; null o vuoto nel calcio. */
    val game: String? = null,
)

private val COPPIA_DI_GAME = Regex("""(\d+)-(\d+)""")

/** Il vantaggio ("AV") e il killer point ("PV") stanno sopra il 40 e sotto ogni punteggio a game chiuso. */
private const val VALORE_VANTAGGIO = 41
private val VANTAGGI = setOf("AV", "PV")

/** Quanti punti vale quello che si legge nel game: 15 e' uno, 30 due. Serve solo a contare quanto si e' tolto. */
private val PUNTI_NEL_GAME = mapOf(15 to 1, 30 to 2, 40 to 3, VALORE_VANTAGGIO to 4)

/**
 * Il verso del foglio [lato] (1 o 2) quando il tabellone passa da [prima] a [dopo], per un cambio di cui non
 * si sa la causa (un punto arrivato dall'orologio). Chi la causa la conosce (annulla, −1, nuova partita) la
 * dichiara e non passa di qui.
 *
 * Se la partita ha piu' game di prima, un game e' stato vinto: girano avanti tutti e due i fogli, anche quello
 * che da 40 torna a 0. Se ne ha meno, un game e' stato tolto: indietro tutti e due. A parita' di game decide il
 * numero del lato: salito avanti, sceso indietro (il vantaggio perso), uguale fermo.
 *
 * Il tabellone azzerato in un colpo solo (piu' di un punto sparito) e' una partita nuova: si gira avanti, verso
 * lo zero, un foglio per lato che non era gia' a zero.
 */
fun versoDelFoglio(
    lato: Int,
    prima: TabelloneInParole,
    dopo: TabelloneInParole,
): VersoDelFoglio {
    val game = gameGiocati(dopo.game) - gameGiocati(prima.game)
    if (game > 0) return VersoDelFoglio.AVANTI
    if (partitaNuova(prima, dopo)) {
        val era = if (lato == 2) prima.punti2 else prima.punti1
        return if (era == ZERO && gameGiocati(prima.game) == 0) VersoDelFoglio.FERMO else VersoDelFoglio.AVANTI
    }
    if (game < 0) return VersoDelFoglio.INDIETRO
    val primaDelLato = valore(if (lato == 2) prima.punti2 else prima.punti1)
    val dopoDelLato = valore(if (lato == 2) dopo.punti2 else dopo.punti1)
    if (primaDelLato == null || dopoDelLato == null) return VersoDelFoglio.FERMO
    return when {
        dopoDelLato > primaDelLato -> VersoDelFoglio.AVANTI
        dopoDelLato < primaDelLato -> VersoDelFoglio.INDIETRO
        else -> VersoDelFoglio.FERMO
    }
}

private fun gameGiocati(game: String?): Int =
    COPPIA_DI_GAME.findAll(game.orEmpty()).sumOf { it.groupValues[1].toInt() + it.groupValues[2].toInt() }

private fun partitaNuova(
    prima: TabelloneInParole,
    dopo: TabelloneInParole,
): Boolean {
    if (dopo.punti1 != ZERO || dopo.punti2 != ZERO || gameGiocati(dopo.game) != 0) return false
    return gameGiocati(prima.game) > 1 || puntiContati(prima.punti1) + puntiContati(prima.punti2) > 1
}

private const val ZERO = "0"

private fun puntiContati(punti: String): Int = valore(punti)?.let { PUNTI_NEL_GAME[it] ?: it } ?: 0

private fun valore(punti: String): Int? = if (punti.trim().uppercase() in VANTAGGI) VALORE_VANTAGGIO else punti.trim().toIntOrNull()

/** Quello che un lato ha scritto in fondo al suo foglio, negli sport a set. */
data class DettaglioDelLato(
    /** I set vinti, null dove si gioca un set solo. */
    val set: Int?,
    /** I game del set in corso, null a partita finita e nel super tie-break, che non ne ha. */
    val game: Int?,
    /** I game di ogni set chiuso, dal lato di chi legge: a partita finita sono il risultato, nel super tie-break vuoto. */
    val setChiusi: List<Int>,
)

/**
 * Il dettaglio di un lato dal suo secondario ("6-4 · 3-2", con il suo punteggio per primo), o null se non c'e'
 * niente da scrivere (calcio, un punteggio illeggibile). [aPiuSet] dice se la partita si gioca in piu' set,
 * [superTieBreak] se si sta giocando il super tie-break: restano i soli set vinti.
 */
fun dettaglioDelLato(
    secondario: String?,
    partitaFinita: Boolean,
    aPiuSet: Boolean,
    superTieBreak: Boolean = false,
): DettaglioDelLato? {
    val set = COPPIA_DI_GAME.findAll(secondario.orEmpty()).map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }.toList()
    if (set.isEmpty()) return null
    val chiusi = if (partitaFinita) set else set.dropLast(1)
    return DettaglioDelLato(
        set = if (aPiuSet) chiusi.count { it.first > it.second } else null,
        game = if (partitaFinita || superTieBreak) null else set.last().first,
        setChiusi = if (superTieBreak) emptyList() else chiusi.map { it.first },
    )
}
