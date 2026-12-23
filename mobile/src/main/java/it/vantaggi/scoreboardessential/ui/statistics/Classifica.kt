package it.vantaggi.scoreboardessential.ui.statistics

/** Una classifica di soli zeri (gol o vittorie) non e' una classifica: e' lo stato vuoto. */
object Classifica {
    fun eVuota(valori: List<Int>): Boolean = valori.none { it > 0 }
}
