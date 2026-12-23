package it.vantaggi.scoreboardessential.shared.communication

/**
 * Quanto tempo e' passato da quando l'altro lato ha scritto un DataItem ([WearConstants.KEY_TIMESTAMP]).
 *
 * Cronometro e portiere viaggiano come "sono a questo punto e sto correndo". Un DataItem puo' arrivare
 * in ritardo (al ricollegamento, o riletto alla riapertura dell'app), e senza togliere il ritardo il
 * conto ripartiva dal valore di allora: un portiere scaduto tornava intero, un cronometro al 20'
 * ripartiva da zero.
 *
 * I due orologi non sono lo stesso: se il messaggio risulta scritto nel futuro il ritardo e' zero.
 */
object RitardoDelMessaggio {
    /**
     * Oltre, per il cronometro, non e' piu' un ritardo da aggiungere ma un tempo lasciato acceso il
     * giorno prima (o un orologio sbagliato): si legge il valore com'e'. Il portiere non ha tetto: un
     * conto di ieri e' finito.
     */
    const val MASSIMO_MS = 4 * 60 * 60 * 1000L

    fun calcola(
        scrittoAlle: Long,
        adesso: Long,
    ): Long {
        if (scrittoAlle <= 0L) return 0L
        return (adesso - scrittoAlle).coerceAtLeast(0L)
    }

    /** Il cronometro della partita: se corre, e' andato avanti anche durante il viaggio. */
    fun cronometro(
        millis: Long,
        corre: Boolean,
        scrittoAlle: Long,
        adesso: Long,
    ): Long = if (corre) millis + (calcola(scrittoAlle, adesso).takeIf { it <= MASSIMO_MS } ?: 0L) else millis

    /** Il conto del portiere: se corre, il residuo e' calato anche durante il viaggio; 0 vuol dire scaduto. */
    fun portiere(
        millis: Long,
        corre: Boolean,
        scrittoAlle: Long,
        adesso: Long,
    ): Long = if (corre) (millis - calcola(scrittoAlle, adesso)).coerceAtLeast(0L) else millis
}
