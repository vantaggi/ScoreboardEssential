package it.vantaggi.scoreboardessential.shared.communication

/**
 * Single source of truth for the phone <-> watch wire protocol.
 *
 * Every path and DataMap key declared here is actively used by both ends of the
 * Wearable Data Layer sync. Do not add constants speculatively: an unused path is
 * indistinguishable from a protocol bug during debugging.
 */
object WearConstants {
    // Capability
    //
    // scoreboard_app e' dichiarata da ENTRAMBI i lati, quindi non distingue "esiste un telefono"
    // da "esiste un orologio". Le due nuove sono ADDITIVE e vanno dichiarate INSIEME alla vecchia
    // per almeno una release: se il telefono smettesse di cercare scoreboard_app mentre un
    // orologio non aggiornato dichiara solo quella, la coppia smetterebbe di vedersi.
    const val CAPABILITY_SCOREBOARD_APP = "scoreboard_app"
    const val CAPABILITY_PHONE = "scoreboard_phone"
    const val CAPABILITY_WATCH = "scoreboard_watch"

    // Data Paths (DataClient items, state that should persist on the node)
    const val PATH_SCORE = "/scoreboard/score"
    const val PATH_TEAM_NAMES = "/scoreboard/team_names"
    const val PATH_TEAM1_COLOR = "/scoreboard/team1_color"
    const val PATH_TEAM2_COLOR = "/scoreboard/team2_color"
    const val PATH_TIMER_STATE = "/scoreboard/timer_state"
    const val PATH_KEEPER_TIMER = "/scoreboard/keeper_timer"
    const val PATH_MATCH_STATE = "/scoreboard/match_state"
    const val PATH_PLAYERS = "/scoreboard/players"
    const val PATH_TEAM_PLAYERS = "/scoreboard/team_players"
    const val PATH_TEST_PING = "/scoreboard/test_ping"

    // --- Protocollo v2 ---------------------------------------------------------------------
    //
    // Regola assoluta: si AGGIUNGE un path, non se ne cambia mai uno. La leva di compatibilita'
    // e' verificata nel codice: ne' SimplifiedDataLayerListenerService ne' WearDataLayerService
    // hanno un ramo `else` nel loro `when` sul path, quindi un path sconosciuto e' un no-op
    // silenzioso su un orologio non aggiornato.
    //
    // Nel v2 il telefono e' AUTORITATIVO e manda il punteggio gia' impaginato. L'orologio non
    // esegue mai regole: rende stringhe. Cosi' aggiungere uno sport non richiede una riga di
    // codice sul lato orologio, e sparisce la classe di aggiornamenti perduti in cui i due lati
    // calcolavano il punteggio ciascuno dalla propria copia e pubblicavano il valore assoluto
    // sullo stesso path coalescente.
    const val PATH_STATE_V2 = "/scoreboard/v2/state"

    /** Il tocco sull'orologio e' un'INTENZIONE, non uno stato. Su MessageClient: non coalescente. */
    const val MSG_SCORE_INTENT = "/scoreboard/v2/intent"

    /**
     * Anche cambiare sport e' un'INTENZIONE, non uno stato.
     *
     * L'orologio non conosce gli sport e non ne decide nessuno: chiede, e il telefono -- che e'
     * l'unico a sapere se una partita e' in corso -- accetta o rifiuta. La risposta non e' un
     * messaggio a parte: e' lo stato v2 che torna indietro con lo sport nuovo, o senza.
     * Condivide [KEY_SEQ] con [MSG_SCORE_INTENT], perche' la sequenza e' UNA per nodo.
     */
    const val MSG_SPORT_INTENT = "/scoreboard/v2/sport"

    /**
     * L'arretrato registrato mentre il telefono non c'era, in UN messaggio solo.
     *
     * Non una raffica di [MSG_SCORE_INTENT]: MessageClient non garantisce l'ordine, e due tocchi
     * che arrivassero invertiti farebbero scartare il piu' vecchio dalla guardia sulla sequenza --
     * cioe' perdere un punto proprio nel momento in cui si sta recuperando una partita intera.
     * Un messaggio solo, una sequenza sola, applicato in ordine dall'altra parte.
     */
    const val MSG_INTENT_BATCH = "/scoreboard/v2/intent_batch"

    /**
     * Il telefono conferma di AVER APPLICATO l'arretrato. Senza, l'orologio non lo cancella.
     *
     * "Consegnato al nodo" non vuol dire "applicato": il messaggio arriva al servizio anche con
     * l'app chiusa, e il servizio non conosce le regole -- puo' solo inoltrare a un ViewModel che
     * potrebbe non esistere. Cancellare la coda sulla consegna butterebbe via una partita intera
     * proprio nel caso in cui e' piu' probabile che l'app non sia in primo piano.
     */
    const val MSG_BATCH_ACK = "/scoreboard/v2/batch_ack"

    const val PROTO_VERSION = 2

    const val KEY_PROTO_VERSION = "proto_version"
    const val KEY_SPORT_ID = "sport_id"
    const val KEY_SIDE1_PRIMARY = "side1_primary"
    const val KEY_SIDE1_SECONDARY = "side1_secondary"
    const val KEY_SIDE2_PRIMARY = "side2_primary"
    const val KEY_SIDE2_SECONDARY = "side2_secondary"
    const val KEY_PERIOD_LABEL = "period_label"
    const val KEY_SERVING_SIDE = "serving_side"

    /**
     * Quale giocatore della squadra al servizio batte, in coppia: 1 il primo, 2 il secondo.
     *
     * Additiva: 0 vuol dire "nessuno, o singolare", ed e' anche il valore di un telefono che non
     * la manda. Accanto a [KEY_SERVING_SIDE], che resta invariata, perche' l'orologio la usa sia
     * per i pallini sia per sapere che si gioca in coppia quando rifa' il calcolo da solo.
     */
    const val KEY_SERVING_SLOT = "serving_slot"

    /**
     * La regola del 40-40 della partita, col nome di `DeuceRule` di :core ("KILLER_POINT").
     *
     * Additiva: vuota vuol dire "quella dello sport", ed e' anche il valore di un telefono che non
     * la manda. Serve all'orologio quando rifa' il calcolo dei tocchi in coda: senza, un padel al
     * killer point gli chiudeva il game al primo 40-40.
     */
    const val KEY_DEUCE_RULE = "deuce_rule"

    /**
     * Quanti set si giocano, col nome di `SetFormat` di :core ("BEST_OF_3"). Serve come [KEY_DEUCE_RULE] al
     * conto che l'orologio fa da solo; vuota dove i set non ci sono e da un telefono che non la manda.
     */
    const val KEY_SET_FORMAT = "set_format"

    /**
     * Lo sport corrente e quelli scegliibili, gia' tradotti dal telefono.
     *
     * L'orologio non dipende da :core e non deve dipendervi: se conoscesse l'elenco degli sport,
     * aggiungerne uno richiederebbe di aggiornare DUE APK invece di uno. Quindi l'elenco arriva
     * dal telefono, che e' anche l'unico posto dove vivono le traduzioni.
     *
     * Gli elenchi viaggiano come stringhe separate da "|" e non come array: [OptimizedWearDataSync]
     * serializza solo tipi scalari, e allargare quel `when` per un caso solo sarebbe un cambio
     * piu' rischioso di un separatore. Gli id sono [a-z], le etichette vengono da strings.xml.
     */
    const val KEY_SPORT_LABEL = "sport_label"
    const val KEY_SPORT_IDS = "sport_ids"
    const val KEY_SPORT_LABELS = "sport_labels"
    const val SPORT_SEPARATOR = "|"

    /** Vero mentre una partita ha almeno un evento: il cambio sport allora viene rifiutato. */
    const val KEY_MATCH_IN_PROGRESS = "match_in_progress"

    /**
     * Il registro degli eventi della partita, come lo scrive MatchLogCodec.
     *
     * Serve all'orologio per mostrare il punteggio quando il telefono non risponde: senza, il
     * polso potrebbe calcolare solo i punti che ha segnato LUI da quando e' rimasto solo, e una
     * partita cominciata col telefono in mano ripartirebbe visivamente da zero. Con il registro,
     * il polso rifa' esattamente il calcolo che rifara' il telefono, con lo stesso codice.
     *
     * Cresce con la partita: un padel lungo sta sotto i 4 KB, molto dentro i limiti di un
     * DataItem. Viaggia a ogni aggiornamento perche' deve essere gia' li' quando il telefono
     * sparisce, che e' per definizione un momento che non si annuncia.
     */
    const val KEY_EVENT_LOG = "event_log"

    /** La partita e' finita: l'orologio spegne i comandi invece di lasciarli premibili a vuoto. */
    const val KEY_MATCH_OVER = "match_over"

    // Capacita' che l'orologio deve conoscere per non mostrare comandi privi di senso.
    const val KEY_CAP_HAS_CLOCK = "cap_has_clock"
    const val KEY_CAP_HAS_AUX_TIMER = "cap_has_aux_timer"
    const val KEY_CAP_ATTRIBUTES_SCORER = "cap_attributes_scorer"
    const val KEY_CAP_DECREMENT_IS_UNDO = "cap_decrement_is_undo"

    /** Numero di sequenza monotono per nodo: il telefono ignora cio' che ha gia' visto. */
    const val KEY_SEQ = "seq"

    /** Il lato a cui l'intenzione si riferisce: sempre 1 o 2, mai altro. */
    const val KEY_SIDE = "side"

    /**
     * Che cosa vuole fare il tocco.
     *
     * Campo a se' invece di caricare [KEY_SIDE] di tre significati (1/2 punto, -1/-2 correzione,
     * 0 annullamento). Un campo con piu' semantiche e' un difetto che aspetta: la prima stesura
     * lo aveva, e il telefono scartava i valori negativi con la validazione del numero di squadra
     * -- sul calcio, con entrambi i lati aggiornati, il tocco di sottrazione sarebbe diventato
     * inerte. Il tipo esplicito rende quel guasto impossibile invece di allargare una guardia.
     */
    const val KEY_INTENT_KIND = "intent_kind"

    /**
     * QUANDO il tocco e' stato dato, non quando e' arrivato.
     *
     * Durate, serie e tempi esatti dei punti si calcolano da qui. Una partita giocata alle 18 e
     * consegnata al telefono alle 20 -- perche' il telefono era in borsa -- deve restare una
     * partita delle 18, altrimenti il riassunto direbbe che e' durata due ore e i tempi esportati
     * verso Padel Elite sarebbero tutti sbagliati nello stesso modo.
     */
    const val KEY_AT_MILLIS = "at_millis"

    /**
     * Le voci dell'arretrato: `kind,side,atMillis,seq` separate da `;`. L'ultimo campo e' la sequenza del
     * tocco ([KEY_SEQ]): il telefono salta le voci che ha gia' preso dal vivo, e il polso puo' rimettere in
     * coda un tocco consegnato ma senza conferma. Additivo: una voce senza si applica sempre, e un telefono
     * non aggiornato legge i primi tre campi.
     */
    const val KEY_INTENT_BATCH = "intent_batch"
    const val BATCH_SEPARATOR = ";"
    const val BATCH_FIELD_SEPARATOR = ","
    const val INTENT_POINT = "point"
    const val INTENT_CORRECTION = "correction"
    const val INTENT_UNDO = "undo"

    /**
     * Chiudere la partita: il telefono esegue endMatch sul PROPRIO stato, una volta sola per
     * sequenza ([KEY_SEQ], la stessa dei punti). Non porta [KEY_SIDE]: non riguarda un lato, e un
     * telefono che non la conosce scarta il messaggio per lato mancante invece di contarlo come
     * un punto. Non entra mai nell'arretrato: con punti in coda il polso non chiude.
     */
    const val INTENT_END_MATCH = "end_match"

    /**
     * Chi serve, scelto al polso a inizio set o corretto a partita in corso (`ScoringEvent.ServeChoice`).
     * Come [INTENT_END_MATCH] non porta [KEY_SIDE]: un telefono che non la conosce la scarta per lato
     * mancante invece di contarla come un punto. Il lato che serve e chi serve in ciascuna coppia
     * viaggiano in [KEY_SERVE_SIDE], [KEY_SERVE_SLOT1] e [KEY_SERVE_SLOT2]. Non entra mai
     * nell'arretrato: la scelta si fa col telefono raggiungibile, e torna al polso col registro.
     */
    const val INTENT_SERVE = "serve"

    /** Il lato che serve adesso, 1 o 2, in [INTENT_SERVE]. */
    const val KEY_SERVE_SIDE = "serve_side"

    /** Chi serve al prossimo turno della coppia 1: 1 il primo giocatore, 2 il secondo. */
    const val KEY_SERVE_SLOT1 = "serve_slot1"

    /** Come [KEY_SERVE_SLOT1], per la coppia 2. */
    const val KEY_SERVE_SLOT2 = "serve_slot2"

    // --- L5: arretrato con identita' e base ------------------------------------------------
    //
    // Tutte ADDITIVE. Un telefono che non le conosce le ignora (applica come prima: solo a registro
    // vuoto, ack senza id); un orologio che non le conosce ignora il NACK, che sta su un path a
    // parte proprio perche' un orologio vecchio lo scambierebbe per un ack e butterebbe la coda.

    /**
     * L'identita' dell'arretrato, STABILE fra i tentativi: si assegna al primo invio e si salva con
     * la coda, e un rinvio dello stesso blocco la porta identica (con una [KEY_SEQ] nuova, che e'
     * la soglia del servizio e non l'identita'). Il telefono ricorda l'ultima applicata per nodo e
     * RICONFERMA un duplicato invece di rifiutarlo o riapplicarlo.
     */
    const val KEY_BATCH_ID = "batch_id"

    /**
     * Il registro del telefono su cui il polso ha calcolato quello che mostra, come impronta
     * (`MatchLogCodec.impronta`: "0" se vuoto, altrimenti "<numero eventi>:<hash>"). Il telefono
     * accoda l'arretrato solo se il proprio registro ha la stessa impronta; altrimenti lo rifiuta
     * con un NACK. Assente da un orologio non aggiornato: vale la regola di prima, registro vuoto.
     */
    const val KEY_BATCH_BASE = "batch_base"

    /**
     * Il telefono NON ha applicato l'arretrato. Path a parte da [MSG_BATCH_ACK]: se il NACK
     * viaggiasse sul path dell'ack, un orologio non aggiornato leggerebbe la sola [KEY_SEQ] e
     * cancellerebbe la coda come per un ack. Porta [KEY_SEQ], [KEY_BATCH_ID] e il motivo.
     */
    const val MSG_BATCH_NACK = "/scoreboard/v2/batch_nack"

    const val KEY_BATCH_NACK_REASON = "batch_nack_reason"

    /** Definitivo: la partita del telefono non e' quella su cui la coda e' stata calcolata. */
    const val NACK_REJECTED = "rejected"

    /** Passeggero: nessuno ha applicato (app chiusa). Si puo' riprovare, con lo stesso id. */
    const val NACK_RETRY = "retry"

    /**
     * L'id dell'ultimo arretrato che il telefono ha APPLICATO, nello stato v2: se l'ack si perde, e'
     * da qui che il polso capisce di poter togliere le voci dalla coda. Assente (0) da un telefono
     * non aggiornato.
     */
    const val KEY_LAST_BATCH_ID = "last_batch_id"

    /**
     * L'identita' della partita (il `matchUuid` del telefono), nello stato v2 e nel batch. Il polso la
     * legge dallo stato quando la coda nasce e la rimanda nel batch: il telefono accoda solo se la
     * partita e' la stessa. Vuota se la partita non ha ancora un uuid (nasce col primo punto) o da
     * un telefono non aggiornato: nel batch, vuota vuol dire "nessun controllo sull'identita'".
     */
    const val KEY_MATCH_UUID = "match_uuid"

    // --- L5: custodia degli intenti ---------------------------------------------------------

    /**
     * Il telefono ha MESSO DA PARTE il tocco perche' la sua app non e' aperta: lo applichera' alla
     * riapertura. Porta [KEY_SEQ], quella del tocco. Additivo: un orologio che non lo conosce
     * ignora il path (nessun ramo `else`) e dice NON CONFERMATO come prima; un telefono che non lo
     * manda lascia all'orologio la regola di prima. Senza, il polso non vedeva crescere il registro,
     * dopo 2,5s diceva NON CONFERMATO e l'utente ripeteva il tocco: alla riapertura i due si
     * applicavano entrambi.
     */
    const val MSG_INTENT_CUSTODIA = "/scoreboard/v2/intent_custody"

    // --- L5: ordine degli stati --------------------------------------------------------------

    /**
     * La versione MONOTONA dello stato v2, Long. Il telefono la assegna quando CATTURA lo stato (non
     * quando lo pubblica) e la semina da `System.currentTimeMillis()` come la [KEY_SEQ] dell'orologio,
     * cosi' cresce anche fra due vite del processo del telefono. Il Data Layer non garantisce che
     * l'ultimo `putDataItem` a finire sia l'ultimo chiamato, e gli `onDataChanged` possono arrivare
     * invertiti: l'orologio IGNORA uno stato con versione minore dell'ultima vista. Additiva: assente
     * da un telefono non aggiornato (0), e allora lo stato si applica come prima.
     */
    const val KEY_STATE_VERSION = "state_version"

    // --- Coppie e prossima partita della serata ----------------------------------------------
    //
    // Tutto ADDITIVO e su path suoi: lo stato v2 non cambia, e un orologio non aggiornato ignora
    // path che non conosce (nessun ramo `else`), un telefono non aggiornato ignora il messaggio.

    /**
     * Chi gioca adesso e chi giocherebbe la prossima partita della serata, gia' scritti dal telefono.
     *
     * DataItem a parte dallo stato v2: cambia di rado (una rosa, una rotazione), e lo stato v2 viaggia
     * a ogni punto. Gli elenchi sono nomi separati da [SPORT_SEPARATOR]; il telefono toglie il
     * separatore dai nomi prima di mandarli. La versione ([KEY_PAIRS_VERSION]) e' monotona come
     * [KEY_STATE_VERSION]: l'orologio ignora un elenco piu' vecchio dell'ultimo visto.
     */
    const val PATH_PAIRS = "/scoreboard/v2/pairs"

    /** I giocatori della squadra 1 e della squadra 2 della partita a tabellone, nell'ordine della rosa. */
    const val KEY_TEAM1_ROSTER = "team1_roster"
    const val KEY_TEAM2_ROSTER = "team2_roster"
    const val KEY_PAIRS_VERSION = "pairs_version"

    /** Il numero della prossima partita della serata (la prima e' 1); 0 se non c'e' niente da proporre. */
    const val KEY_NEXT_NUMBER = "next_number"

    /** I quattro della prossima partita nell'ordine dei posti: i primi due sono la prima coppia. */
    const val KEY_NEXT_PLAYERS = "next_players"

    /**
     * La prossima partita come la scrive SerataCodec (`a,b/c,d`, id locali): e' la base su cui il polso
     * chiede uno scambio o una rotazione, e il telefono applica solo se la sua bozza e' ancora questa.
     */
    const val KEY_NEXT_BASE = "next_base"

    /** Le sigle delle due coppie della prossima partita ("VAN/GLO"), separate da [SPORT_SEPARATOR]. */
    const val KEY_NEXT_LABELS = "next_labels"

    /** Chi resta fuori dalla prossima partita, nell'ordine di arrivo. */
    const val KEY_NEXT_BENCH = "next_bench"

    /** La prossima partita rigioca la piu' combattuta dei quattro (lo spareggio della serata). */
    const val KEY_NEXT_TIEBREAK = "next_tiebreak"

    /** La prossima partita e' gia' a tabellone (consegnata e non ancora cominciata). */
    const val KEY_NEXT_DELIVERED = "next_delivered"

    /**
     * L'orologio chiede di cambiare la prossima partita: ruotare, scambiare due posti o cominciarla.
     * Porta [KEY_SEQ] (la stessa sequenza dei punti, una per nodo), [KEY_SERATA_ACTION] e
     * [KEY_NEXT_BASE]; lo scambio anche [KEY_SWAP_FROM] e [KEY_SWAP_TO]. La risposta non e' un
     * messaggio: e' [PATH_PAIRS] che torna con la versione nuova.
     */
    const val MSG_SERATA_INTENT = "/scoreboard/v2/serata_intent"

    const val KEY_SERATA_ACTION = "serata_action"
    const val SERATA_ROTATE = "rotate"
    const val SERATA_SWAP = "swap"
    const val SERATA_START = "start"

    /** I due posti da scambiare, 0..3 (0 e 1 la prima coppia, 2 e 3 la seconda). */
    const val KEY_SWAP_FROM = "swap_from"
    const val KEY_SWAP_TO = "swap_to"

    // --- Impostazioni essenziali dal polso ---------------------------------------------------
    //
    // ADDITIVE come le coppie: chiavi nuove nello stato v2 e un messaggio suo. Il telefono resta
    // l'autorita': scrive le sue impostazioni, e la risposta e' lo stato v2 che torna.

    /**
     * Le regole del 40-40 fra cui scegliere nello sport corrente: i nomi di `DeuceRule` e le loro
     * etichette gia' tradotte, separati da [SPORT_SEPARATOR]. Vuoti dove il 40-40 non esiste (calcio)
     * e da un telefono che non li manda: allora l'orologio non offre la scelta. La regola in vigore
     * e' [KEY_DEUCE_RULE].
     */
    const val KEY_DEUCE_IDS = "deuce_ids"
    const val KEY_DEUCE_LABELS = "deuce_labels"

    /** I formati dei set fra cui scegliere e le loro etichette, nella stessa forma. Quello in uso e' [KEY_SET_FORMAT]. */
    const val KEY_SET_FORMAT_IDS = "set_format_ids"
    const val KEY_SET_FORMAT_LABELS = "set_format_labels"

    /** La durata del timer del portiere in secondi; 0 dove lo sport non ha il portiere o se il portiere e' spento. */
    const val KEY_KEEPER_SECONDS = "keeper_seconds"

    /** Lo sport ha il portiere, acceso o spento: il menu del polso offre la scelta (con Off) anche a 0 secondi. */
    const val KEY_KEEPER_OFFERED = "keeper_offered"

    /**
     * L'orologio chiede di cambiare un'impostazione del telefono: [KEY_SEQ], [KEY_SETTING] e
     * [KEY_SETTING_VALUE]. La regola del 40-40 cambia solo a partita ferma, come lo sport.
     */
    const val MSG_SETTING_INTENT = "/scoreboard/v2/setting_intent"
    const val KEY_SETTING = "setting"
    const val KEY_SETTING_VALUE = "setting_value"

    /** Quale impostazione: la regola del 40-40 (valore: il nome di `DeuceRule`) o il portiere (secondi, 0 per spegnerlo). */
    const val SETTING_DEUCE = "deuce"

    /** I set della prossima partita (valore: il nome di `SetFormat`). */
    const val SETTING_SETS = "sets"
    const val SETTING_KEEPER = "keeper"

    // Message Paths (MessageClient, fire-and-forget triggers)
    const val MSG_SCORER_SELECTED = "/scoreboard/scorer_selected"
    const val MSG_REQUEST_SYNC = "/scoreboard/request_sync"

    // DataMap Keys
    const val KEY_TEAM1_SCORE = "team1_score"
    const val KEY_TEAM2_SCORE = "team2_score"
    const val KEY_TEAM1_NAME = "team1_name"
    const val KEY_TEAM2_NAME = "team2_name"
    const val KEY_TIMER_MILLIS = "timer_millis"
    const val KEY_TIMER_RUNNING = "timer_running"
    const val KEY_KEEPER_MILLIS = "keeper_millis"
    const val KEY_KEEPER_RUNNING = "keeper_running"

    /**
     * La durata CONFIGURATA del portiere, in millisecondi, accanto a [KEY_KEEPER_MILLIS].
     *
     * [KEY_KEEPER_MILLIS] porta la durata alla partenza ma il RESIDUO in pausa e alla ripresa, e
     * chi lo riceveva lo salvava come durata: dopo una pausa a 2:00 ogni conto successivo durava
     * 2 minuti invece di 5 (L8). Quella chiave resta scritta con gli stessi valori di prima,
     * perche' un lato non aggiornato legge solo lei. Chi conosce questa prende la durata da qui e
     * da [KEY_KEEPER_MILLIS] solo il conto; se manca, il mittente e' vecchio e vale la regola di prima.
     */
    const val KEY_KEEPER_DURATION = "keeper_duration"
    const val KEY_TIMESTAMP = "timestamp"
    const val KEY_PLAYERS = "players"
    const val KEY_TEAM1_PLAYERS = "team1_players"
    const val KEY_TEAM2_PLAYERS = "team2_players"
    const val KEY_PLAYER_NAME = "player_name"
    const val KEY_PLAYER_ID = "player_id"
    const val KEY_PLAYER_ROLES = "player_roles"
    const val KEY_TEAM_COLOR = "team_color"
    const val KEY_MATCH_ACTIVE = "match_active"
    const val KEY_TEST_DATA = "test_data"
    const val EXTRA_TEAM_NUMBER = "team_number"

    // Retry Logic
    const val MAX_RETRY_ATTEMPTS = 3
    const val RETRY_DELAY_MS = 200L
    const val MESSAGE_TIMEOUT_MS = 5000L
}
