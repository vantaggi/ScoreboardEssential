package it.vantaggi.scoreboardessential.core

/**
 * Quanti set si giocano, come lo sceglie chi prepara la partita: una voce sola al posto di due campi
 * di [SportConfig] che non tutte le combinazioni rendono sensate (un super tie-break a set unico non esiste).
 */
enum class SetFormat(
    val sets: Int,
    /** I punti del super tie-break che prende il posto del set decisivo; 0 se il decisivo e' un set normale. */
    val finalTieBreakTo: Int = 0,
) {
    ONE(1),
    BEST_OF_3(3),

    /** Due set e, sull'1-1, un super tie-break a 10 con scarto di due al posto del terzo. */
    BEST_OF_3_SUPER(3, 10),
    BEST_OF_5(5),
    ;

    companion object {
        /**
         * Il formato dal suo nome salvato (colonna `matches.setFormat`, chiave dell'orologio). Null per la
         * stringa vuota e per un nome che questa build non conosce: vale "quello dello sport".
         */
        fun daNome(nome: String?): SetFormat? = entries.firstOrNull { it.name == nome }

        /** Il formato di [config], o null se nessuna voce lo descrive. */
        fun di(config: SportConfig): SetFormat? =
            entries.firstOrNull { it.sets == config.sets && it.finalTieBreakTo == config.finalTieBreakTo }
    }
}
