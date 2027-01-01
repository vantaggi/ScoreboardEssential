package it.vantaggi.scoreboardessential.core

/**
 * Gli sport che l'applicazione sa giocare.
 *
 * E' un `object` con un `firstOrNull`, non una tabella di database: le regole non sono
 * esprimibili in colonne (nessuna colonna dice "sul 40-40 si gioca il punto secco"), quindi una
 * tabella `sports` duplicherebbe cio' che questo registro gia' sa e potrebbe divergerne senza
 * poter comunque essere autoritativa. Nel database `sportId` resta un TEXT non interpretato.
 *
 * Il tennis costa **una riga**, ed e' il test di estensibilita' del modello: se aggiungere uno
 * sport con racchetta richiedesse di toccare [RacketRules] invece di aggiungere una
 * configurazione, la separazione fra classe e configurazione sarebbe sbagliata e andrebbe rivista
 * prima della pallavolo -- al prezzo di una giornata, non di una release.
 */
object SportRegistry {
    const val FOOTBALL = "football"
    const val PADEL = "padel"
    const val TENNIS = "tennis"

    private val all: List<SportRules> =
        listOf(
            FootballRules,
            // Padel amatoriale: punto secco sul 40-40, set unico.
            RacketRules(
                id = PADEL,
                config = SportConfig(mode = ScoringMode.POINTS, deuce = DeuceRule.GOLDEN_POINT, sets = 1),
            ),
            // Tennis: vantaggi, al meglio di tre set. Una riga di configurazione. Senza le rose e'
            // un singolare: in coppia si gioca solo con l'ordine di servizio a quattro.
            RacketRules(
                id = TENNIS,
                config =
                    SportConfig(
                        mode = ScoringMode.POINTS,
                        deuce = DeuceRule.ADVANTAGE,
                        sets = 3,
                        doublesWithoutOrder = false,
                    ),
            ),
        )

    /** Gli sport selezionabili dall'utente, nell'ordine in cui vanno mostrati. */
    fun selectable(): List<SportRules> = all

    /**
     * La regola del 40-40 di una partita nuova per chi non ha mai scelto: nel padel il killer point,
     * negli altri sport quella della configurazione. Non e' `byId(id).config.deuce`, che resta il
     * punto secco: e' la regola con cui si rigiocano le partite salvate con `deuceRule` vuoto (prima
     * della versione 16 dello schema), e cambiarla riscriverebbe il loro registro. Chi ha una regola
     * salvata la tiene: questo vale solo dove non c'e' scelta.
     */
    fun defaultDeuce(id: String): DeuceRule = if (id == PADEL) DeuceRule.KILLER_POINT else byId(id).config.deuce

    /**
     * Ripiega sul calcio invece di lanciare.
     *
     * Una riga di database con uno `sportId` che questa build non conosce -- perche' l'utente ha
     * installato una versione precedente, o perche' uno sport e' stato rimosso -- deve degradare,
     * non far crashare l'apertura della cronologia.
     */
    fun byId(id: String): SportRules = all.firstOrNull { it.id == id } ?: FootballRules

    /**
     * Le regole per una partita, con l'ordine di servizio scelto dall'utente, la regola del 40-40 e i
     * set innestati nella configurazione. Una [deuce] null lascia quella dello sport (il padel a punto
     * secco, il tennis ai vantaggi), un [setFormat] null i suoi set (il padel uno, il tennis al meglio
     * di tre). Gli sport che non sono con racchetta ignorano tutti e tre.
     */
    fun forMatch(
        id: String,
        serveOrder: List<Int> = emptyList(),
        deuce: DeuceRule? = null,
        setFormat: SetFormat? = null,
    ): SportRules {
        val base = byId(id)
        if (base !is RacketRules) return base
        val config =
            base.config.copy(
                serveOrder = serveOrder,
                deuce = deuce ?: base.config.deuce,
                sets = setFormat?.sets ?: base.config.sets,
                finalTieBreakTo = setFormat?.finalTieBreakTo ?: base.config.finalTieBreakTo,
            )
        return if (config == base.config) base else RacketRules(id = base.id, config = config)
    }
}
