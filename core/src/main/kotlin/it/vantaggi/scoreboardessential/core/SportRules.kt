package it.vantaggi.scoreboardessential.core

/** Un'azione che modifica il punteggio. Sempre attribuita a un lato (1 o 2). */
sealed interface ScoringEvent {
    val side: Int

    /**
     * Un punto a favore di [side]. [playerId] e' l'id del giocatore a cui attribuirlo, quando lo
     * sport lo prevede; [weight] serve agli sport in cui un'azione vale piu' di un punto.
     */
    data class Point(
        override val side: Int,
        val playerId: Int? = null,
        val weight: Int = 1,
    ) : ScoringEvent

    /** Il pulsante "-1": correzione manuale di un errore di battitura, non un annullamento. */
    data class Correction(
        override val side: Int,
    ) : ScoringEvent

    /**
     * Chi batte, scelto o corretto a mano: non e' un punto, e nessuno lo conta come tale.
     *
     * [side] e' il lato che serve adesso. [slot1] e [slot2] dicono quale giocatore di ciascuna
     * coppia batte al prossimo turno della sua squadra (1 il primo, 2 il secondo): per [side] e'
     * il turno in corso, per l'altra squadra il turno dopo. Si usa a inizio set (la coppia sceglie
     * chi apre) e per correggere un errore a partita in corso: da qui la rotazione riparte senza
     * riscrivere il passato, quindi i punti gia' giocati restano a chi li aveva serviti.
     *
     * Nel singolare gli slot non contano e valgono 1. Lo sport che non modella il servizio lo
     * ignora, come ogni evento senza effetto.
     */
    data class ServeChoice(
        override val side: Int,
        val slot1: Int = 1,
        val slot2: Int = 1,
    ) : ScoringEvent
}

/** Come si contano i punti. Rispecchia la modalita' gia' presente in Padel Elite. */
enum class ScoringMode {
    /** Un tocco = un game intero. Comodo in campo, ma perde l'andamento dei punti. */
    GAMES,

    /** Un tocco = un punto: 15/30/40 e oltre. */
    POINTS,
}

/** Cosa succede sul 40-40. */
enum class DeuceRule {
    /** Punto secco: il prossimo punto decide. E' il padel amatoriale. */
    GOLDEN_POINT,

    /** Un ciclo di vantaggi, poi punto secco. */
    KILLER_POINT,

    /** Vantaggi classici: si vince per due. E' il tennis. */
    ADVANTAGE,
    ;

    companion object {
        /**
         * La regola dal suo nome salvato (colonna `matches.deuceRule`, chiave dell'orologio). Null per
         * la stringa vuota e per un nome che questa build non conosce: vale "la regola dello sport".
         */
        fun daNome(nome: String?): DeuceRule? = entries.firstOrNull { it.name == nome }
    }
}

/** Se e come scorre il cronometro. */
enum class ClockMode {
    /** Cronometro che sale, come nel calcio. */
    COUNT_UP,

    /** Nessun cronometro: la partita finisce per punteggio. */
    NONE,
}

/**
 * Configurazione di uno sport.
 *
 * I primi cinque campi combaciano deliberatamente con il `config` che Padel Elite gia' scrive in
 * `v2_live_matches` (`{mode, goldenPoint, killerPoint, sets, tiebreak}`): il motore qui e' un
 * port di quello, non un progetto nuovo, e i due devono poter parlare senza traduzioni.
 */
data class SportConfig(
    val mode: ScoringMode = ScoringMode.POINTS,
    val deuce: DeuceRule = DeuceRule.GOLDEN_POINT,
    /** Al meglio di N set: 1, 3, 5. */
    val sets: Int = 1,
    val tieBreak: Boolean = true,
    val gamesPerSet: Int = 6,
    val tieBreakTo: Int = 7,
    /**
     * I punti del super tie-break che si gioca AL POSTO del set decisivo, con scarto di due; 0 se il
     * decisivo e' un set come gli altri. A set unico non vuol dire niente. Si sceglie con [SetFormat].
     */
    val finalTieBreakTo: Int = 0,
    /**
     * I quattro giocatori nell'ordine di servizio: A1, B1, A2, B2.
     *
     * Vuota quando lo sport non modella il servizio, o quando l'utente non l'ha impostata.
     */
    val serveOrder: List<Int> = emptyList(),
    /**
     * Si gioca in coppia anche quando l'ordine di servizio non e' impostato?
     *
     * Il padel si', sempre: la rotazione A1, B1, A2, B2 vale con o senza i nomi. Il tennis no:
     * senza le rose (due giocatori per squadra) e' un singolare, e un singolare ha un solo
     * giocatore per lato. Con un [serveOrder] di quattro giocatori si gioca in coppia comunque.
     */
    val doublesWithoutOrder: Boolean = true,
)

/**
 * Tutto cio' che l'interfaccia, l'orologio e il service devono sapere **senza** conoscere lo
 * sport. Sette campi, ciascuno con almeno un consumatore reale: nessuno e' speculativo.
 */
data class SportCapabilities(
    val clock: ClockMode,
    /** Il countdown ausiliario. Oggi esiste solo per la rotazione del portiere nel calcio. */
    val hasAuxCountdown: Boolean,
    /** Le formazioni (modulo e ruoli in campo) hanno senso per questo sport? Oggi solo il calcio. */
    val hasFormations: Boolean,
    /**
     * Quanti giocatori ha ogni lato in campo: 2 nel padel e nel tennis in doppio, 1 nel tennis
     * singolare, null quando lo sport non ha coppie ne' singoli da ordinare (il calcio).
     * Il tennis e' un singolare finche' non c'e' un ordine di servizio a quattro: lo decide
     * [SportConfig.doublesWithoutOrder], lo stesso criterio di [MatchStats.isSingles].
     */
    val playersPerSide: Int?,
    /** Segnando si chiede chi ha realizzato il punto? */
    val attributesScorer: Boolean,
    /** Il pulsante "-" e' un annullamento invece di una correzione? */
    val decrementIsUndo: Boolean,
    /** Chiave semantica dell'evento di punteggio: "goal", "point". Non e' testo da mostrare. */
    val scoreEventKey: String,
)

/**
 * Le stringhe gia' impaginate che il telefono spedisce all'orologio.
 *
 * L'orologio non esegue MAI regole: riceve testo pronto. Cosi' aggiungere uno sport non richiede
 * una riga di codice sul lato orologio, e sparisce l'intera classe di aggiornamenti perduti in
 * cui i due lati calcolavano il punteggio ciascuno dalla propria copia.
 */
data class ScoreDisplay(
    val side1Primary: String,
    val side1Secondary: String? = null,
    val side2Primary: String,
    val side2Secondary: String? = null,
    /** "Set 2", "Tie-break", [SUPER_TIE_BREAK], oppure null quando lo sport non ha periodi. */
    val periodLabel: String? = null,
    /** Lato al servizio (1 o 2), quando lo sport lo modella. */
    val servingSide: Int? = null,
    /** Giocatore al servizio, quando l'ordine di servizio e' stato impostato. */
    val servingPlayerId: Int? = null,
    /**
     * Quale giocatore della squadra al servizio batte, in coppia: 1 il primo, 2 il secondo.
     * Null nel singolare, quando nessuno serve e a partita finita. Si ricava dal solo
     * `serveIndex` (vedi [servingPlayerSlot]), quindi non richiede i nomi.
     */
    val servingPlayerSlot: Int? = null,
    /**
     * La partita e' finita: da qui in poi nessun punto puo' cambiare il risultato.
     *
     * Vive qui e non in una LiveData a parte perche' il display e' costruito da UN solo punto per
     * sport, a ogni cambiamento di stato: cosi' non esiste un posto in cui qualcuno possa
     * dimenticarsi di aggiornarlo. Serve all'interfaccia per spegnere i comandi che non possono
     * piu' fare niente -- un comando premibile che non fa nulla non si distingue da un'app rotta.
     */
    val matchOver: Boolean = false,
)

/**
 * Le regole di uno sport.
 *
 * [apply] e' **pura e totale**: stesso stato piu' stesso evento danno sempre lo stesso risultato,
 * e non lancia mai. Un evento senza senso per lo stato corrente (un punto a partita finita, un
 * lato fuori range) restituisce lo stato invariato. E' quello che rende l'annullamento un
 * semplice rifacimento del fold, e i test una tabella di casi.
 */
interface SportRules {
    val id: String
    val config: SportConfig
    val capabilities: SportCapabilities

    fun initial(): ScoreState

    fun apply(
        state: ScoreState,
        event: ScoringEvent,
    ): ScoreState

    fun display(state: ScoreState): ScoreDisplay
}
