package it.vantaggi.scoreboardessential

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.Wearable
import it.vantaggi.scoreboardessential.core.ClockMode
import it.vantaggi.scoreboardessential.core.Composizione
import it.vantaggi.scoreboardessential.core.DeuceRule
import it.vantaggi.scoreboardessential.core.EtichettaSquadra
import it.vantaggi.scoreboardessential.core.ExportOrigin
import it.vantaggi.scoreboardessential.core.ExportResult
import it.vantaggi.scoreboardessential.core.MatchClock
import it.vantaggi.scoreboardessential.core.MatchEngine
import it.vantaggi.scoreboardessential.core.MatchExporter
import it.vantaggi.scoreboardessential.core.MatchLogCodec
import it.vantaggi.scoreboardessential.core.MatchNarrative
import it.vantaggi.scoreboardessential.core.MatchPlayer
import it.vantaggi.scoreboardessential.core.MatchSummarizer
import it.vantaggi.scoreboardessential.core.MatchSummary
import it.vantaggi.scoreboardessential.core.GamePoints
import it.vantaggi.scoreboardessential.core.RacketRules
import it.vantaggi.scoreboardessential.core.RacketScore
import it.vantaggi.scoreboardessential.core.Risultato
import it.vantaggi.scoreboardessential.core.ScoreDisplay
import it.vantaggi.scoreboardessential.core.ScoreState
import it.vantaggi.scoreboardessential.core.ScoringEvent
import it.vantaggi.scoreboardessential.core.Serata
import it.vantaggi.scoreboardessential.core.SportCapabilities
import it.vantaggi.scoreboardessential.core.SetFormat
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.core.SportRules
import it.vantaggi.scoreboardessential.database.AppDatabase
import it.vantaggi.scoreboardessential.database.Match
import it.vantaggi.scoreboardessential.database.MatchDao
import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.database.PlayerDao
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.database.Team
import it.vantaggi.scoreboardessential.domain.models.MatchEvent
import it.vantaggi.scoreboardessential.domain.models.MatchEventType
import it.vantaggi.scoreboardessential.domain.models.MatchReportData
import it.vantaggi.scoreboardessential.domain.models.VoceDelRegistro
import it.vantaggi.scoreboardessential.padelelite.ChiusuraFase
import it.vantaggi.scoreboardessential.padelelite.DirettaFase
import it.vantaggi.scoreboardessential.padelelite.DirettaFoto
import it.vantaggi.scoreboardessential.padelelite.DirettaServizioFase
import it.vantaggi.scoreboardessential.padelelite.DirettaStato
import it.vantaggi.scoreboardessential.padelelite.ElencoDellaScelta
import it.vantaggi.scoreboardessential.padelelite.GiocatoriDalGruppo
import it.vantaggi.scoreboardessential.padelelite.PadelEliteConfig
import it.vantaggi.scoreboardessential.padelelite.PadelEliteServices
import it.vantaggi.scoreboardessential.padelelite.RemotePlayer
import it.vantaggi.scoreboardessential.padelelite.RosaGruppo
import it.vantaggi.scoreboardessential.padelelite.SceltaDallaDashboard
import it.vantaggi.scoreboardessential.repository.ColorRepository
import it.vantaggi.scoreboardessential.repository.MatchRepository
import it.vantaggi.scoreboardessential.repository.MatchSettingsRepository
import it.vantaggi.scoreboardessential.repository.PlayerRepository
import it.vantaggi.scoreboardessential.repository.SerataPrefsStore
import it.vantaggi.scoreboardessential.repository.SerataStore
import it.vantaggi.scoreboardessential.repository.UserPreferencesRepository
import it.vantaggi.scoreboardessential.service.MatchTimerService
import it.vantaggi.scoreboardessential.service.PartitaInCorsoServizio
import it.vantaggi.scoreboardessential.shared.HapticFeedbackManager
import it.vantaggi.scoreboardessential.shared.PlayerData
import it.vantaggi.scoreboardessential.shared.communication.OptimizedWearDataSync
import it.vantaggi.scoreboardessential.shared.communication.WearConstants
import it.vantaggi.scoreboardessential.shared.utils.WearDataValidator
import it.vantaggi.scoreboardessential.utils.LocaleHelper
import it.vantaggi.scoreboardessential.utils.RoleUtils
import it.vantaggi.scoreboardessential.utils.SingleLiveEvent
import it.vantaggi.scoreboardessential.utils.TimeUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZoneId
import java.util.UUID

/** Com'e' andato "Inizia la partita" della serata. */
enum class EsitoAvvioSerata {
    /** Le coppie sono nelle rose. */
    AVVIATA,

    /** Il ripristino di una partita e' in corso: l'avvio segue alla sua fine, se lecito. */
    RIMANDATA,

    /** Si sta gia' giocando: le coppie sono quelle della partita. */
    PARTITA_IN_CORSO,

    /** Lo sport non e' a coppie (calcio). */
    SPORT_NON_AMMESSO,

    /** Niente serata o niente partita composta (meno di quattro presenti). */
    NESSUNA_BOZZA,
}

// Gli sport in cui si gioca a coppie e quindi si puo' fare una serata.
private val SPORT_DELLA_SERATA = setOf(SportRegistry.PADEL, SportRegistry.TENNIS)

// Chi gioca in una partita a coppie sono i primi due di ogni rosa: gli altri sono di riserva.
private const val POSTI_DELLA_COPPIA = 2

// Chiavi in app_prefs: le squadre fatte e quando. Tornano entro la serata, non la settimana dopo.
private const val CHIAVE_SQUADRA_1 = "squadra_1"
private const val CHIAVE_SQUADRA_2 = "squadra_2"
private const val CHIAVE_SQUADRE_ALLE = "squadre_salvate_alle"
private const val DURATA_DELLE_SQUADRE_MS = 12 * 60 * 60 * 1000L

// Chiavi in app_prefs: l'ultimo arretrato dell'orologio applicato (per nodo, e l'ultimo di tutti).
private const val PREF_BATCH_APPLICATO = "batch_applicato_"
private const val PREF_BATCH_APPLICATO_ULTIMO = "batch_applicato_ultimo"

/** I minuti del registro della partita in corso: `uuid|indice:minuto,...`. */
private const val PREF_MINUTI = "minuti_del_registro"

/**
 * The primary ViewModel for the application's main scoring screen.
 * It manages the state of the match, including scores, timer, team names/colors, players, and match events.
 * It also handles the connection to the Wear OS device and the synchronization of data.
 *
 * This ViewModel acts as the central coordinator for:
 * - Match state management (Score, Timer, Teams)
 * - Wear OS communication (Sending/Receiving updates)
 * - Persistence (Saving match history, Settings)
 * - Service binding (MatchTimerService)
 */
class MainViewModel(
    private val repository: MatchRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val matchSettingsRepository: MatchSettingsRepository,
    application: Application,
    colorRepository: ColorRepository = ColorRepository(application),
    // Le dipendenze con un thread proprio si iniettano: i default sono quelli della produzione, ma
    // un test che le sostituisse DOPO la costruzione avrebbe gia' aperto il database vero e
    // lanciato il refresh del connection manager vero su Dispatchers.IO, che poi tornano su Main
    // fuori tempo.
    private val playerDao: PlayerDao = AppDatabase.getDatabase(application).playerDao(),
    private val matchDao: MatchDao = AppDatabase.getDatabase(application).matchDao(),
    /** Component handling efficient data synchronization with Wear OS nodes. */
    val connectionManager: OptimizedWearDataSync = OptimizedWearDataSync(application),
    // La serata in corso (una sola, ricordata fra due aperture): il ViewModel la consegna al motore e la
    // chiude a fine partita. Come i DAO, si inietta: il default e' quello della produzione.
    private val serataStore: SerataStore = SerataPrefsStore(application.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)),
    // L'invio a Padel Elite e la diretta (D-2). Spento senza configurazione: allora nessun comando e nessuna richiesta.
    private val padelElite: PadelEliteServices =
        (application as? ScoreboardEssentialApplication)?.padelElite ?: PadelEliteServices(application, PadelEliteConfig.OFF, repository),
) : AndroidViewModel(application) {
    private var matchTimerService: MatchTimerService? = null
    private var isServiceBound = false

    /**
     * LiveData indicating if the [MatchTimerService] is currently bound and accessible.
     */
    private val _serviceBindingStatus = MutableLiveData(false)
    val serviceBindingStatus: LiveData<Boolean> = _serviceBindingStatus

    // Annullamento
    //
    // Non c'e' piu' una pila di azioni tenuta accanto al motore. Viveva in parallelo al suo
    // registro e ne divergeva: non conteneva le correzioni del calcio, non vedeva i marcatori
    // attribuiti dopo, restava vuota dopo una partita consegnata dall'orologio. Ogni volta
    // l'annullamento toglieva dal motore una cosa e dal registro a schermo un'altra. Ora si
    // annulla l'ultimo evento del motore, e tutto il resto (marcatore, riga) si ricava da quello.
    private val _canUndo = MutableLiveData(false)

    /** Vero quando il motore ha qualcosa da annullare. */
    val canUndo: LiveData<Boolean> = _canUndo

    private val _isWearConnected = MutableLiveData(false)

    /** LiveData indicating if a Wear OS device is currently connected. */
    val isWearConnected: LiveData<Boolean> = _isWearConnected

    private var verificaDellOrologio: Job? = null

    /**
     * Chiede di nuovo se l'orologio e' collegato: il listener della capability non vede il Bluetooth che cade.
     * Sta qui e non nell'Activity perche' una richiesta interrotta vale "scollegato": fermata da una pausa,
     * l'icona direbbe il falso. Una alla volta, e se i servizi Google non rispondono la prossima parte lo stesso.
     */
    fun ricontrollaLOrologio() {
        if (verificaDellOrologio?.isActive == true) return
        verificaDellOrologio =
            viewModelScope.launch {
                withTimeoutOrNull(TIMEOUT_VERIFICA_OROLOGIO_MS) { connectionManager.refreshConnection() }
            }
    }

    // LiveData for scores
    private val _team1Score = MutableLiveData(0)

    /** Current score for Team 1. */
    val team1Score: LiveData<Int> = _team1Score

    private val _team2Score = MutableLiveData(0)

    /** Current score for Team 2. */
    val team2Score: LiveData<Int> = _team2Score

    // LiveData for timer
    private val _matchTimerValue = MutableLiveData(0L)

    /** Current elapsed time of the match in milliseconds. */
    val matchTimerValue: LiveData<Long> = _matchTimerValue

    private val _isMatchTimerRunning = MutableLiveData(false)

    /** Status of the match timer (running or paused). */
    val isMatchTimerRunning: LiveData<Boolean> = _isMatchTimerRunning

    // LiveData for players
    private val _team1Players = MutableLiveData<List<PlayerWithRoles>>(emptyList())

    /** List of players currently assigned to Team 1 roster. */
    val team1Players: LiveData<List<PlayerWithRoles>> = _team1Players

    private val _team2Players = MutableLiveData<List<PlayerWithRoles>>(emptyList())

    /** List of players currently assigned to Team 2 roster. */
    val team2Players: LiveData<List<PlayerWithRoles>> = _team2Players

    private val serviceConnection =
        object : ServiceConnection {
            override fun onServiceConnected(
                name: ComponentName?,
                service: IBinder?,
            ) {
                android.util.Log.d("MainViewModel", "Service connected!")
                val binder = service as MatchTimerService.MatchTimerBinder
                matchTimerService = binder.getService()
                isServiceBound = true
                _serviceBindingStatus.postValue(true)

                // Collect flows from service to update UI
                viewModelScope.launch {
                    binder.getService().matchTimerValue.collect {
                        _matchTimerValue.postValue(it)
                    }
                }
                viewModelScope.launch {
                    binder.getService().isMatchTimerRunning.collect { running ->
                        _isMatchTimerRunning.postValue(running)
                    }
                }
                viewModelScope.launch {
                    binder.getService().keeperTimerValue.collect {
                        _keeperTimerValue.postValue(it)
                    }
                }
                viewModelScope.launch {
                    binder.getService().isKeeperTimerRunning.collect { isRunning ->
                        _isKeeperTimerRunning.postValue(isRunning)
                    }
                }
                // La riga del registro solo sulla scadenza vera, detta dal service. Dedurla dal
                // passaggio da "in corso" a "fermo" la scriveva anche su pausa e azzeramento.
                // Nessun dialogo: quello che c'era non aveva osservatori ed e' stato tolto, perche'
                // un dialogo bloccante a partita in corso e' dannoso (DESIGN.md, pista Telefono).
                // Avvisano la notifica e la vibrazione del service; e lo slot del portiere diventa
                // rosso (SCADUTO) da questo stesso evento, finche' non si tocca o si azzera.
                viewModelScope.launch {
                    binder.getService().keeperTimerExpired.collect {
                        _isKeeperTimerExpired.postValue(true)
                        addMatchEvent(voce(R.string.log_keeper_expired))
                    }
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                android.util.Log.d("MainViewModel", "Service disconnected!")
                matchTimerService = null
                isServiceBound = false
                _serviceBindingStatus.postValue(false)
            }
        }
    private val vibrator = ContextCompat.getSystemService(application, Vibrator::class.java)

    /*
     * Receives local broadcasts from the Wear OS listener service.
     * This handles updates coming from the watch when the app is in the background or foreground.
     */
    private val broadcastReceiver =
        object : android.content.BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                // Durante il ripristino il motore e' ancora vuoto: un punto applicato adesso
                // creerebbe una riga nuova, e restoreLog lo cancellerebbe subito dopo. Si tiene da
                // parte e si applica alla fine, nell'ordine di arrivo.
                if (ripristinoInCorso && intent.action in azioniSullaPartita) {
                    azioniRimandate.add { onReceive(context, intent) }
                    return
                }
                when (intent.action) {
                    SimplifiedDataLayerListenerService.ACTION_SCORE_UPDATE -> {
                        // Il v1 spedisce due interi ASSOLUTI: sono un punteggio solo per il
                        // calcio. Un orologio non aggiornato che li mandasse durante una partita
                        // di padel sovrascriverebbe uno stato strutturato (game, set, servizio)
                        // con la sua idea piatta di esso. Qui si degrada -- l'aggiornamento non
                        // arriva -- invece di corrompere.
                        if (sportRules.id != SportRegistry.FOOTBALL) return

                        val team1 = intent.getIntExtra(WearConstants.KEY_TEAM1_SCORE, 0)
                        val team2 = intent.getIntExtra(WearConstants.KEY_TEAM2_SCORE, 0)
                        // Uno 0-0 che non puo' essere un singolo decremento non e' un tocco: e' l'azzeramento
                        // v1 di un orologio che sta chiudendo (AZZERA, poi MATCH_STATE). Applicarlo svuotava
                        // il motore PRIMA di endMatch, e la partita andava persa o salvata 0-0 (L4).
                        // Il MATCH_STATE che segue chiude la partita vera, col suo registro. Un decremento
                        // v1 cambia un solo lato di 1: da 1-0 a 0-0 e' la correzione legittima e passa,
                        // quindi si ignora solo se il punteggio di testata ha somma maggiore di 1.
                        if (team1 == 0 && team2 == 0 && engine.state.headline().let { it.first + it.second } > 1) return
                        Log.d("VM", "📥 Score update received from Wear")
                        // Anche il motore va riallineato, non solo le LiveData: altrimenti il
                        // primo tocco locale ripartirebbe dal punteggio che il motore aveva
                        // prima dell'aggiornamento remoto, facendo saltare il tabellone
                        // all'indietro.
                        seedEngineFromAbsolute(team1, team2)
                        _team1Score.value = team1
                        _team2Score.value = team2
                    }

                    SimplifiedDataLayerListenerService.ACTION_TIMER_UPDATE -> {
                        val millis = intent.getLongExtra(WearConstants.KEY_TIMER_MILLIS, 0L)
                        val running = intent.getBooleanExtra(WearConstants.KEY_TIMER_RUNNING, false)
                        Log.d("VM", "📥 Timer update received from Wear")

                        if (millis == 0L && !running) {
                            resetMatchTimer(fromRemote = true)
                        } else {
                            if (isServiceBound) {
                                matchTimerService?.updateMatchTimer(millis, fromRemote = true)
                                if (running != (_isMatchTimerRunning.value ?: false)) {
                                    // fromRemote = true come per updateMatchTimer appena sopra:
                                    // senza, il telefono ri-pubblica all'orologio lo stato che
                                    // l'orologio gli ha appena mandato.
                                    if (running) {
                                        matchTimerService?.startTimer(fromRemote = true)
                                    } else {
                                        matchTimerService?.pauseTimer(fromRemote = true)
                                    }
                                }
                            }
                        }
                    }

                    SimplifiedDataLayerListenerService.ACTION_KEEPER_TIMER_UPDATE -> {
                        val millis = intent.getLongExtra(WearConstants.KEY_KEEPER_MILLIS, 0L)
                        val running = intent.getBooleanExtra(WearConstants.KEY_KEEPER_RUNNING, false)
                        val durata = intent.getLongExtra(WearConstants.KEY_KEEPER_DURATION, 0L)
                        if (!running && millis == 0L) {
                            resetKeeperTimer(fromRemote = true)
                        } else if (keeperTimerDuration > 0 && running != (_isKeeperTimerRunning.value ?: false)) {
                            // Portiere spento (durata 0): un avvio dall'orologio non lo riaccende.
                            if (running) {
                                if (millis > 0) {
                                    // La durata configurata, mai il residuo di una ripresa. Senza la
                                    // chiave nuova il mittente e' un orologio vecchio, che alla
                                    // partenza manda sempre la durata piena: li' vale come prima.
                                    keeperTimerDuration = if (durata > 0) durata else millis
                                    _keeperTimerValue.postValue(millis)
                                }
                                startKeeperTimer(fromRemote = true)
                            } else {
                                pauseKeeperTimer(fromRemote = true)
                            }
                        }
                    }

                    SimplifiedDataLayerListenerService.ACTION_MATCH_STATE_UPDATE -> {
                        val isActive = intent.getBooleanExtra(WearConstants.KEY_MATCH_ACTIVE, true)
                        if (!isActive) {
                            endMatch()
                        }
                    }

                    SimplifiedDataLayerListenerService.ACTION_REQUEST_SYNC -> {
                        // L'orologio la manda a ogni avvio a freddo. Finora l'azione era
                        // registrata nell'IntentFilter ma non aveva alcun ramo qui, quindi
                        // veniva scartata in silenzio: l'orologio restava a 0-0 finche' il
                        // collector di ConnectionState non scattava per conto suo.
                        Log.d("VM", "Richiesta di risincronizzazione ricevuta dall'orologio")
                        syncAllDataToWear()
                    }

                    SimplifiedDataLayerListenerService.ACTION_SCORE_INTENT -> {
                        // La chiusura non riguarda un lato: endMatch sul MIO stato, e il servizio ha gia'
                        // lasciato passare questa sequenza una volta sola. Su una partita non
                        // cominciata endMatch dice no da solo, quindi una riconsegna non chiude due partite.
                        if (intent.getStringExtra(WearConstants.KEY_INTENT_KIND) == WearConstants.INTENT_END_MATCH) {
                            endMatch()
                            return
                        }
                        // Chi serve, scelto al polso: ha il suo lato e i suoi slot, il motore scarta
                        // valori fuori range da solo.
                        if (intent.getStringExtra(WearConstants.KEY_INTENT_KIND) == WearConstants.INTENT_SERVE) {
                            scegliChiServe(
                                lato = intent.getIntExtra(WearConstants.KEY_SERVE_SIDE, 0),
                                slot1 = intent.getIntExtra(WearConstants.KEY_SERVE_SLOT1, 0),
                                slot2 = intent.getIntExtra(WearConstants.KEY_SERVE_SLOT2, 0),
                                atMillis = intent.getLongExtra(WearConstants.KEY_AT_MILLIS, 0L).takeIf { it > 0L },
                            )
                            return
                        }
                        val side = intent.getIntExtra(WearConstants.KEY_SIDE, 0)
                        if (side != 1 && side != 2) return
                        // Il lato dice DOVE, il tipo dice COSA. Tenerli separati e' cio' che evita
                        // di caricare un campo di piu' significati.
                        // Zero da un orologio che non manda l'orario: si usa quello di arrivo.
                        val quando = intent.getLongExtra(WearConstants.KEY_AT_MILLIS, 0L).takeIf { it > 0L }
                        when (intent.getStringExtra(WearConstants.KEY_INTENT_KIND)) {
                            WearConstants.INTENT_UNDO -> undoLastGoal()
                            WearConstants.INTENT_CORRECTION -> subtractScore(side, quando)
                            else -> addRemotePoint(side, quando)
                        }
                    }

                    SimplifiedDataLayerListenerService.ACTION_INTENT_BATCH -> {
                        applyWatchBatch(
                            intent.getStringExtra(WearConstants.KEY_INTENT_BATCH).orEmpty(),
                            intent.getLongExtra(WearConstants.KEY_SEQ, 0L),
                            batchId = intent.getLongExtra(WearConstants.KEY_BATCH_ID, 0L),
                            // Assente (null) = orologio non aggiornato: vale la regola di prima, registro vuoto.
                            base = intent.getStringExtra(WearConstants.KEY_BATCH_BASE),
                            nodo = intent.getStringExtra(SimplifiedDataLayerListenerService.EXTRA_NODE_ID),
                            uuidPartita = intent.getStringExtra(WearConstants.KEY_MATCH_UUID),
                            sportId = intent.getStringExtra(WearConstants.KEY_SPORT_ID),
                        )
                    }

                    SimplifiedDataLayerListenerService.ACTION_SPORT_INTENT -> {
                        // La guardia e' UNA sola e vive in selectSport: qui non si ricontrolla se
                        // la partita sia iniziata, perche' due guardie che dicono la stessa cosa
                        // finiscono prima o poi per non dirla piu' uguale.
                        val sportId = intent.getStringExtra(WearConstants.KEY_SPORT_ID) ?: return
                        if (!selectSport(sportId)) sportChangeRejected.value = Unit
                    }

                    SimplifiedDataLayerListenerService.ACTION_SERATA_INTENT -> {
                        applicaIntentoDellaSerata(
                            azione = intent.getStringExtra(WearConstants.KEY_SERATA_ACTION).orEmpty(),
                            base = intent.getStringExtra(WearConstants.KEY_NEXT_BASE).orEmpty(),
                            da = intent.getIntExtra(WearConstants.KEY_SWAP_FROM, -1),
                            a = intent.getIntExtra(WearConstants.KEY_SWAP_TO, -1),
                        )
                    }

                    SimplifiedDataLayerListenerService.ACTION_SETTING_INTENT -> {
                        applicaImpostazioneDalPolso(
                            impostazione = intent.getStringExtra(WearConstants.KEY_SETTING).orEmpty(),
                            valore = intent.getStringExtra(WearConstants.KEY_SETTING_VALUE).orEmpty(),
                        )
                    }

                    SimplifiedDataLayerListenerService.ACTION_SCORER_SELECTED -> {
                        val playerName = intent.getStringExtra(WearConstants.KEY_PLAYER_NAME) ?: return
                        val team = intent.getIntExtra(WearConstants.EXTRA_TEAM_NUMBER, 1)
                        val playerId = intent.getIntExtra(WearConstants.KEY_PLAYER_ID, -1).takeIf { it >= 0 }
                        attributeRemoteScorer(team, playerName, playerId)
                    }
                }
            }
        }

    class MainViewModelFactory(
        private val repository: MatchRepository,
        private val userPreferencesRepository: UserPreferencesRepository,
        private val matchSettingsRepository: MatchSettingsRepository,
        private val application: Application,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return MainViewModel(repository, userPreferencesRepository, matchSettingsRepository, application) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }

    // Avvisa i nomi mostrati che la lingua puo' essere cambiata (vedi [rileggiLaLingua]).
    private val linguaInUso = MutableLiveData(Unit)

    // Team Names: i nomi scelti (impostazioni o dialogo) e quelli mostrati, che senza un nome
    // scelto sono le sigle della coppia ([EtichettaSquadra]).
    private val _team1Name = MutableLiveData("TEAM 1")
    private val _team2Name = MutableLiveData("TEAM 2")

    /** Il nome scelto per la squadra 1, da proporre nel dialogo che lo cambia. */
    val team1ChosenName: LiveData<String> = _team1Name

    /** Il nome scelto per la squadra 2, da proporre nel dialogo che lo cambia. */
    val team2ChosenName: LiveData<String> = _team2Name

    /** Il nome mostrato della squadra 1: quello scelto, "VAN/GLO" o "Squadra 1" nella lingua in uso. */
    val team1Name: LiveData<String> = nomeMostrato(_team1Name, _team1Players, _team2Players, R.string.label_team_1)

    /** Il nome mostrato della squadra 2: quello scelto, "VAN/GLO" o "Squadra 2" nella lingua in uso. */
    val team2Name: LiveData<String> = nomeMostrato(_team2Name, _team2Players, _team1Players, R.string.label_team_2)

    private fun nomeMostrato(
        scelto: LiveData<String>,
        rosa: LiveData<List<PlayerWithRoles>>,
        avversari: LiveData<List<PlayerWithRoles>>,
        @StringRes predefinitoLocale: Int,
    ): LiveData<String> =
        MediatorLiveData<String>().apply {
            fun ricalcola() {
                val nome = EtichettaSquadra.mostrato(nomeSegnale(scelto, rosa, avversari), testo(predefinitoLocale))
                if (value != nome) value = nome
            }
            addSource(scelto) { ricalcola() }
            addSource(rosa) { ricalcola() }
            addSource(avversari) { ricalcola() }
            addSource(linguaInUso) { ricalcola() }
        }

    /**
     * Riscrive nella lingua in uso i nomi predefiniti e le righe del registro. Il modello vive piu' della schermata:
     * cambiata la lingua, il tabellone diceva ancora "Team 1" e le righe gia' scritte restavano in quella di prima.
     */
    fun rileggiLaLingua() {
        linguaInUso.value = Unit
        synchronized(matchEventLog) {
            val righe = matchEventLog.map(::nellaLinguaInUso)
            if (righe == matchEventLog) return
            matchEventLog.clear()
            matchEventLog.addAll(righe)
            pubblicaRegistro()
        }
    }

    /**
     * Il nome come lo leggono l'orologio e le partite salvate: il predefinito resta "TEAM 1" nei dati
     * (e' il segnale "nessun nome scelto"), a schermo diventa il predefinito della lingua.
     */
    private fun nomeSegnale(
        scelto: LiveData<String>,
        rosa: LiveData<List<PlayerWithRoles>>,
        avversari: LiveData<List<PlayerWithRoles>>,
    ): String =
        EtichettaSquadra.di(
            scelto.value.orEmpty(),
            rosa.value.orEmpty().map { it.player.playerName },
            avversari.value.orEmpty().map { it.player.playerName },
        )

    // Team Colors: i predefiniti hanno una sola fonte, ColorRepository (giallo e verde).
    private val _team1Color = MutableLiveData(colorRepository.getTeam1DefaultColor())
    val team1Color: LiveData<Int> = _team1Color

    private val _team2Color = MutableLiveData(colorRepository.getTeam2DefaultColor())
    val team2Color: LiveData<Int> = _team2Color

    // Keeper Timer
    private val _keeperTimerValue = MutableLiveData(0L)
    val keeperTimerValue: LiveData<Long> = _keeperTimerValue
    private val _isKeeperTimerRunning = MutableLiveData(false)
    val isKeeperTimerRunning: LiveData<Boolean> = _isKeeperTimerRunning

    // Vero dalla scadenza vera (l'evento del service) finche' il conto non riparte o si azzera. E'
    // solo in memoria: dopo un riavvio del processo non c'e' nessuna scadenza da mostrare.
    private val _isKeeperTimerExpired = MutableLiveData(false)
    val isKeeperTimerExpired: LiveData<Boolean> = _isKeeperTimerExpired
    private var keeperTimerDuration = 300000L // 5 minutes default

    /** La durata del portiere scelta nelle Impostazioni: quella da cui parte il prossimo conto. */
    val durataDelPortiere: Long get() = keeperTimerDuration

    private val _keeperAttivo = MutableLiveData(true)

    /** Falso quando la durata e' 0: il portiere e' spento e lo slot del conto non si mostra. */
    val keeperAttivo: LiveData<Boolean> = _keeperAttivo

    // All Players (for selection)
    private val _allPlayers = MutableLiveData<List<PlayerWithRoles>>(emptyList())
    val allPlayers: LiveData<List<PlayerWithRoles>> = _allPlayers

    // Match Events Log

    /**
     * Le regole in vigore. Oggi sempre il calcio: il selettore dello sport arriva dopo, e
     * introdurlo qui senza un'interfaccia che lo mostri sarebbe codice senza consumatori.
     */
    private var sportRules: SportRules = SportRegistry.byId(SportRegistry.FOOTBALL)

    /**
     * Sorgente di verita' del punteggio.
     *
     * [_team1Score] e [_team2Score] restano `LiveData<Int>` con la stessa identica superficie
     * pubblica di prima -- l'interfaccia, i binding e i test esistenti non si accorgono di nulla
     * -- ma ora sono una PROIEZIONE di `engine.state.headline()` invece di essere loro stessi lo
     * stato. E' l'unico cambiamento di questo passo: nessuna rinomina, nessuna firma toccata.
     */
    private var engine = MatchEngine(sportRules)

    /**
     * Traduce l'epoch nel tempo di partita, che e' cio' che il log vuole davvero.
     *
     * Prima del suo arrivo: i punti segnati sul telefono non portavano NESSUN tempo, quindi il
     * riassunto del padel non aveva una durata (il cronometro, unica alternativa, nel padel non
     * gira); quelli arrivati dall'orologio portavano un epoch, che letto come tempo di partita
     * diceva cinquantacinque anni. Ora la conversione sta in un posto solo e la fanno tutti.
     */
    private val matchClock = MatchClock()

    private val _activeSport = MutableLiveData(SportRegistry.FOOTBALL)

    /** Identificativo dello sport in corso. L'interfaccia lo usa solo per la selezione. */
    val activeSport: LiveData<String> = _activeSport

    private val _sportCapabilities = MutableLiveData(sportRules.capabilities)

    /**
     * Cosa lo sport corrente prevede.
     *
     * E' l'unica cosa che l'interfaccia deve sapere: non c'e' alcun `when (sport)` nei layout ne'
     * nelle Activity. Accendere uno sport nuovo non tocca una riga di codice di presentazione.
     */
    val sportCapabilities: LiveData<SportCapabilities> = _sportCapabilities

    /**
     * Cambia sport, se e' lecito farlo.
     *
     * Ritorna false quando una partita e' gia' in corso: convertire un punteggio vivo fra due
     * regolamenti diversi non ha una risposta giusta (quanti game vale un 3-1 di calcio?), quindi
     * la si evita invece di inventarne una. Una guardia al posto di un problema.
     */
    fun selectSport(sportId: String): Boolean {
        if (engine.log.isNotEmpty()) return false
        if (sportId == _activeSport.value) return true
        applySport(sportId)
        viewModelScope.launch { matchSettingsRepository.setActiveSport(sportId) }
        return true
    }

    /**
     * L'ordine di servizio si DERIVA dai roster invece di chiederlo.
     *
     * Nel padel la rotazione e' A1, B1, A2, B2: alternando i due roster si ottiene esattamente
     * quella, quindi l'unica cosa che l'utente deve davvero decidere -- chi serve per primo --
     * coincide con chi mette per primo nel roster. Una schermata in meno da compilare a bordo
     * campo, che e' il posto peggiore per compilare schermate.
     *
     * Si applica solo a partita ferma: cambiare la rotazione a meta' partita falserebbe
     * l'attribuzione dei punti gia' giocati. Una scelta di chi serve fatta prima del primo punto non
     * ferma la partita: le rose si possono ancora cambiare, e la scelta si rifa' sulle regole nuove.
     */
    private fun refreshServeOrder() {
        val scelte = engine.log
        if (scelte.any { it.event !is ScoringEvent.ServeChoice }) return
        val uno = _team1Players.value.orEmpty()
        val due = _team2Players.value.orEmpty()
        // Con meno di due per lato non c'e' un ordine: se ce n'era uno (una rosa che si svuota)
        // si toglie, altrimenti un tennis tornato a un giocatore per lato resterebbe in coppia.
        val ordine =
            if (uno.size < 2 || due.size < 2) {
                emptyList()
            } else {
                listOf(
                    uno[0].player.playerId,
                    due[0].player.playerId,
                    uno[1].player.playerId,
                    due[1].player.playerId,
                )
            }
        if (ordine == sportRules.config.serveOrder) return
        cambiaOrdineDiServizio(ordine)
    }

    /** Le regole con l'ordine nuovo, lo stesso registro: il motore si rifa' e lo stato si rilegge da li'. */
    private fun cambiaOrdineDiServizio(ordine: List<Int>) {
        val registro = engine.log
        sportRules = SportRegistry.forMatch(sportRules.id, ordine, sportRules.config.deuce, SetFormat.di(sportRules.config))
        engine = MatchEngine(sportRules)
        if (registro.isNotEmpty()) engine.restoreLog(registro)
        _scoreDisplay.value = sportRules.display(engine.state)
        // Il tennis diventa doppio o singolare con le rose: i giocatori per lato seguono l'ordine.
        if (_sportCapabilities.value != sportRules.capabilities) _sportCapabilities.value = sportRules.capabilities
        // Le regole sono cambiate, quindi lo stato autoritativo e' cambiato: l'orologio va
        // riallineato anche se oggi l'unico campo diverso -- chi serve -- non lo mostra ancora.
        // Uno stato spedito solo a meta' e' il modo in cui nascono le divergenze.
        sendStateV2()
    }

    private fun applySport(sportId: String) {
        // Si cambia sport solo a registro vuoto: una partita consegnata dalla serata e mai cominciata
        // non e' piu' sua (il calcio non ha coppie).
        if (sportId != _activeSport.value) annullaLaPartitaDellaSerata()
        // La diretta e' del padel e di QUESTA partita: cambiando sport non c'e' piu' niente da trasmettere.
        chiudiLaDiretta(conRisultato = false)
        sportRules =
            SportRegistry.forMatch(
                sportId,
                deuce = regoleDel40[sportId] ?: SportRegistry.defaultDeuce(sportId),
                setFormat = formatiDeiSet[sportId],
            )
        engine = MatchEngine(sportRules)
        matchClock.reset()
        _activeSport.value = sportRules.id
        _sportCapabilities.value = sportRules.capabilities
        // Si cambia sport solo a registro vuoto, quindi una riga viva qui non ha eventi (un gol e
        // poi ANNULLA: '1|'). Dimenticarla e basta la lasciava orfana e attiva: al riavvio tornava
        // come 'Partita ripresa', e poteva ricevere la partita del nuovo sport con lo sport vecchio.
        scartaRigaViva()
        // Anche qui comincia una partita nuova (il motore e' nuovo): un Rejected, possibile dopo
        // ANNULLA fino a registro vuoto, riguardava quella di prima e non deve seguirla.
        setWatchNotice(null)
        matchUuid = null
        matchStartedAt = null
        inizioDaFissare = false
        ripresaAlle = null
        _team1Score.value = 0
        _team2Score.value = 0
        _scoreDisplay.value = sportRules.display(engine.state)
        // Il cambio di sport non passa da updateScore (che qui non va chiamata: spedirebbe un
        // azzeramento v1 che oggi non parte), ma cambia le CAPACITA'. Senza questo invio
        // l'orologio continuerebbe a mostrare i comandi del calcio fino al primo punto.
        sendStateV2()
        // Le regole base nascono con l'ordine vuoto, ma le rose restano in memoria: con due contro
        // due il tennis e' un doppio e il padel torna con il suo primo servente. Il registro qui
        // e' vuoto per costruzione, quindi refreshServeOrder non si ferma alla guardia.
        refreshServeOrder()
    }

    /**
     * La regola del 40-40 scelta nelle impostazioni, per sport. Si applica come lo sport: solo a
     * registro vuoto, e mai durante il ripristino, quando la regola e' quella della riga che torna.
     */
    private var regoleDel40: Map<String, DeuceRule> = emptyMap()

    /** I set scelti nelle impostazioni, per sport: valgono come [regoleDel40]. */
    private var formatiDeiSet: Map<String, SetFormat> = emptyMap()

    /**
     * Porta la partita non ancora cominciata sulla regola del 40-40 e sui set scelti. A partita cominciata non
     * fa niente: rigiocare i punti gia' dati con un'altra regola cambierebbe un game chiuso sul
     * campo. Il cambio vale allora dalla partita dopo, che passa di qui da [startNewMatch].
     */
    private fun allineaLeRegole() {
        if (puntiSegnati() || ripristinoInAttesa) return
        val voluta = regoleDel40[sportRules.id] ?: SportRegistry.defaultDeuce(sportRules.id)
        val set = formatiDeiSet[sportRules.id] ?: SetFormat.di(SportRegistry.byId(sportRules.id).config)
        if (sportRules !is RacketRules || (voluta == sportRules.config.deuce && set == SetFormat.di(sportRules.config))) return
        // La scelta di chi serve fatta prima del primo punto resta: si rifa' sulla regola nuova.
        rigiocaCon(SportRegistry.forMatch(sportRules.id, sportRules.config.serveOrder, voluta, set))
        _scoreDisplay.value = sportRules.display(engine.state)
        // Una riga viva senza eventi (un punto e ANNULLA) c'e' gia': tornerebbe con la regola vecchia.
        val regola = Match.encodeDeuceRule(sportRules)
        inFilaSullaRigaViva { currentMatchId?.let { matchDao.updateLiveDeuceRule(it.toInt(), regola) } }
        salvaISetDellaRigaViva()
        // L'orologio rifa' il calcolo da solo: deve farlo con la stessa regola.
        sendStateV2()
    }

    /** Le regole nuove sullo stesso registro: lo stato si rilegge da li'. */
    private fun rigiocaCon(regole: SportRules) {
        val registro = engine.log
        sportRules = regole
        engine = MatchEngine(regole)
        if (registro.isNotEmpty()) engine.restoreLog(registro)
    }

    private fun salvaISetDellaRigaViva() {
        val formato = Match.encodeSetFormat(sportRules)
        inFilaSullaRigaViva { currentMatchId?.let { matchDao.updateLiveSetFormat(it.toInt(), formato) } }
    }

    /** Il set unico e' finito e si puo' andare avanti: «Continua al meglio di 3» nella finestra di fine partita. */
    fun puoContinuareAlMeglioDiTre(): Boolean =
        SetFormat.di(sportRules.config) == SetFormat.ONE && engine.state is RacketScore && engine.state.wonBy != null && !chiusuraInCorso

    /**
     * Il set unico appena finito diventa il primo di una partita al meglio di tre. Il registro non cambia: si rigioca
     * con le regole nuove, e il secondo set comincia con chi deve servire. Vale per questa partita, non per le prossime.
     */
    fun continuaAlMeglioDiTre(): Boolean {
        if (!puoContinuareAlMeglioDiTre()) return false
        cambiaISetInCorso(SetFormat.BEST_OF_3)
        return true
    }

    /**
     * Chi ha toccato «Continua» e poi si e' fermato li' ha giocato un set unico: si salva 6-3, non 1-0. Vale dove il
     * set unico e' la regola dello sport.
     */
    private fun tornaASetUnicoSeNonSiEContinuato() {
        val stato = engine.state as? RacketScore ?: return
        val soloIlPrimoSet =
            stato.wonBy == null &&
                stato.closedSets.size == 1 &&
                stato.gamesInSet.sum() == 0 &&
                stato.game == GamePoints.Normal()
        if (soloIlPrimoSet && SportRegistry.byId(sportRules.id).config.sets == 1) cambiaISetInCorso(SetFormat.ONE)
    }

    private fun cambiaISetInCorso(formato: SetFormat) {
        rigiocaCon(SportRegistry.forMatch(sportRules.id, sportRules.config.serveOrder, sportRules.config.deuce, formato))
        salvaISetDellaRigaViva()
        publishEngineState()
    }

    /**
     * Sorgente di verita' del registro eventi.
     *
     * Prima ogni scrittura faceva leggi-modifica-postValue su [_matchEvents]. postValue e'
     * asincrono, quindi due eventi ravvicinati leggevano lo stesso valore e il secondo
     * sovrascriveva il primo. L'annullamento era il caso peggiore: rimuoveva il gol dalla lista
     * e subito dopo registrava "Undo", che ripubblicava la lista PRIMA della rimozione -- quindi
     * il gol restava. La lista vive qui, a LiveData va sempre una copia.
     */
    private val matchEventLog = mutableListOf<MatchEvent>()

    private val _matchEvents = MutableLiveData<List<MatchEvent>>(emptyList())
    val matchEvents: LiveData<List<MatchEvent>> = _matchEvents

    private val _registroDelFoglio = MutableLiveData<List<MatchEvent>>(emptyList())

    /**
     * Il registro come lo mostra il foglio PARTITA. Nel calcio e' [matchEvents]. Nel padel e nel
     * tennis i punti sono sostituiti da una riga per game, ricavata ogni volta dal registro del
     * motore ([MatchNarrative]) e non tenuta accanto: annullamento, ripristino e arretrato
     * dell'orologio cambiano il motore, e le righe dei game lo seguono da sole.
     *
     * [matchEvents] resta com'e', una riga per punto: la striscia dell'ultima azione e il report
     * leggono da li'.
     */
    val registroDelFoglio: LiveData<List<MatchEvent>> = _registroDelFoglio

    /**
     * Pubblica le due viste del registro. Da chiamare dopo ogni cambio di [matchEventLog] e di
     * [engine], e con il lock di [matchEventLog] preso (si puo' riprendere: e' rientrante).
     */
    private fun pubblicaRegistro() {
        synchronized(matchEventLog) {
            val righe = matchEventLog.toList()
            _matchEvents.postValue(righe)
            tieniIMinuti(righe)
            val aGame = registroAGame(righe, MatchNarrative.of(engine), team1Name.value.orEmpty(), team2Name.value.orEmpty())
            _registroDelFoglio.postValue(
                if (engine.rules.capabilities.attributesScorer) conIlRisultato(aGame, engine.punteggi()) else aGame,
            )
        }
    }

    /**
     * I minuti delle righe del motore, da parte per la riapertura dell'app: il registro del motore tiene il
     * tempo dal primo punto e non quello del cronometro. Una partita sola, con la sua identita' davanti.
     */
    private fun tieniIMinuti(righe: List<MatchEvent>) {
        val uuid = matchUuid ?: return
        val minuti = righe.filter { it.engineIndex != null && it.timestamp.isNotEmpty() }
        if (minuti.isEmpty()) return
        val scritti = minuti.joinToString(",", prefix = "$uuid|") { "${it.engineIndex}:${it.timestamp}" }
        if (scritti != sharedPreferences.getString(PREF_MINUTI, null)) sharedPreferences.edit { putString(PREF_MINUTI, scritti) }
    }

    /** I minuti messi da parte da [tieniIMinuti] per la partita in corso; vuoto se erano di un'altra. */
    private fun minutiTenuti(): Map<Int, String> {
        val (uuid, voci) =
            sharedPreferences
                .getString(PREF_MINUTI, null)
                ?.split("|", limit = 2)
                ?.takeIf { it.size == 2 }
                ?: return emptyMap()
        if (uuid != matchUuid) return emptyMap()
        return voci.split(",").mapNotNull { voce -> voce.substringBefore(":").toIntOrNull()?.to(voce.substringAfter(":")) }.toMap()
    }

    // UI Events

    /** L'orologio ha chiesto un cambio sport a partita gia' cominciata. */
    val sportChangeRejected = SingleLiveEvent<Unit>()

    /**
     * Un game si e' appena chiuso in avanti (un punto, non un annullamento) e la partita continua: la
     * schermata mostra per qualche secondo, accanto al pallino, chi serve adesso (bozza A di chi serve).
     */
    val fineGame = SingleLiveEvent<Unit>()

    /**
     * I game giocati e la lunghezza del registro nell'ultimo stato pubblicato. Un game chiuso in avanti
     * e' un evento in piu' nel registro e un game in piu': un annullamento accorcia il registro, e un
     * motore nuovo (partita nuova, ripristino) non e' un evento in piu' di quello di prima.
     */
    private var gameGiocatiPubblicati = 0
    private var registroPubblicato = 0

    private val _watchNotice = MutableLiveData<WatchNotice?>(null)

    /**
     * Cosa e' successo all'ultimo arretrato dell'orologio: entrato (Applied) o rifiutato perche' c'era
     * gia' una partita sul telefono (Rejected, l'arretrato resta al polso). E' uno stato, non un
     * evento: resta dopo una ricreazione dell'Activity e si azzera solo con una partita nuova.
     */
    val watchNotice: LiveData<WatchNotice?> = _watchNotice

    // Il riepilogo di 3 secondi nella striscia va detto una volta sola: lo stato resta, e una
    // nuova Activity lo rileggerebbe.
    private var riepilogoAnnunciato = false

    /**
     * I punti arrivati dall'orologio, una sola volta per notizia: servono al messaggio di 3 secondi
     * nella striscia. Dopo la prima chiamata, o se la notizia non e' un arretrato entrato, dice null.
     */
    fun takeWatchSummary(): Int? {
        val notizia = _watchNotice.value as? WatchNotice.Applied ?: return null
        if (riepilogoAnnunciato) return null
        riepilogoAnnunciato = true
        return notizia.count
    }

    private fun setWatchNotice(notizia: WatchNotice?) {
        riepilogoAnnunciato = false
        _watchNotice.value = notizia
    }

    val showOnboarding = SingleLiveEvent<Unit>()
    val showPlayerSelectionDialog = SingleLiveEvent<Int>()
    val shareMatchReportData = SingleLiveEvent<MatchReportData>()
    val showOnboardingTutorial = SingleLiveEvent<Unit>()

    // Data Client for Wear OS sync
    private val dataClient: DataClient = Wearable.getDataClient(application)

    private val sharedPreferences: SharedPreferences = application.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    // Current Match ID. Si scrive solo dentro la fila di [rigaViva], tranne nel ripristino.
    private var currentMatchId: Long? = null

    // Le scritture della riga viva, una alla volta e nell'ordine in cui sono chieste. L'insert
    // della riga sospende: senza la fila, un secondo punto, END MATCH o SCARTA arrivati in quel
    // momento leggevano currentMatchId ancora null, e nascevano due righe attive o ne restava una
    // orfana. Il Mutex e' equo, quindi la fila rispetta l'ordine delle richieste.
    private val rigaViva = Mutex()

    // Le pubblicazioni verso l'orologio, UNA alla volta per path e CONFLATE. Prima ogni aggiornamento
    // lanciava la propria coroutine, e sendData scrive su Dispatchers.IO: quattro punti ravvicinati
    // facevano quattro putDataItem in parallelo, e nel Data Layer restava quello che finiva per ULTIMO,
    // non il piu' recente (L5, prova della custodia: telefono 3-1, orologio fermo a 2-0). Con un
    // consumatore solo l'invio dopo parte quando quello prima e' tornato, e uno stato superato prima di
    // partire non si manda: nel canale resta sempre l'ultimo catturato. Sopra init, che li usa.
    private val statoV2Da = pubblicatore(WearConstants.PATH_STATE_V2)
    private val punteggioV1Da = pubblicatore(WearConstants.PATH_SCORE)

    // Le coppie per l'orologio (chi gioca, la prossima della serata): stesso imbuto conflato dello stato
    // v2, e una versione sua, monotona, assegnata alla cattura come [versioneStato].
    private val coppieDa = pubblicatore(WearConstants.PATH_PAIRS)
    private var versioneCoppie = System.currentTimeMillis()

    // La versione dello stato v2 (WearConstants.KEY_STATE_VERSION): assegnata alla cattura, seminata
    // dall'orologio di sistema come la seq dell'orologio cosi' cresce anche fra due vite del processo.
    // Mai azzerata da una partita nuova o da un ripristino: e' la versione del CANALE, non della partita.
    private var versioneStato = System.currentTimeMillis()

    // Una chiusura (endMatch) e' presa e non ancora finita: sincrono, a differenza della fila.
    private var chiusuraInCorso = false

    // Il ripristino e' stato chiesto e non e' finito: lo sport arrivato dalle impostazioni aspetta
    // la sua fine, perche' il registro e' vuoto solo in quanto la partita non e' ancora tornata.
    // Sopra init, che li usa.
    private var ripristinoInAttesa = false

    // Il ripristino e' partito e non e' finito: gli intenti dell'orologio e i tocchi sul telefono
    // che toccano la partita aspettano, in una fila sola che ne tiene l'ordine di arrivo. Si
    // accende dentro la coroutine, non alla richiesta: il finally che lo spegne e applica le
    // azioni rimandate gira solo se la coroutine e' partita. In produzione (Main.immediate)
    // parte subito, e i due momenti coincidono.
    private var ripristinoInCorso = false
    private val azioniRimandate = mutableListOf<() -> Unit>()
    private var sportRimandato: String? = null
    private val azioniSullaPartita =
        setOf(
            // La richiesta di risincronizzazione risponde col motore ripristinato, non con lo 0-0 di prima del ripristino:
            // il servizio dell'orologio sveglia il motore proprio per rispondere a chi la manda.
            SimplifiedDataLayerListenerService.ACTION_REQUEST_SYNC,
            SimplifiedDataLayerListenerService.ACTION_SCORE_UPDATE,
            SimplifiedDataLayerListenerService.ACTION_MATCH_STATE_UPDATE,
            SimplifiedDataLayerListenerService.ACTION_SCORE_INTENT,
            SimplifiedDataLayerListenerService.ACTION_INTENT_BATCH,
            SimplifiedDataLayerListenerService.ACTION_SPORT_INTENT,
            SimplifiedDataLayerListenerService.ACTION_SCORER_SELECTED,
            SimplifiedDataLayerListenerService.ACTION_SERATA_INTENT,
            SimplifiedDataLayerListenerService.ACTION_SETTING_INTENT,
        )

    // L'id del file esportato e l'inizio della partita in corso: nascono con la riga viva, al
    // primo punto, e tornano col ripristino. Sopra init perche' il ripristino, lanciato da init,
    // li scrive.
    private var matchUuid: String? = null

    /** L'identificativo del file della partita in corso (null prima del primo punto): chiave dell'invio a Padel Elite. */
    val currentMatchUuid: String? get() = matchUuid

    private var matchStartedAt: Long? = null

    /**
     * Vero quando il ripristino ha trovato una riga viva senza nessun evento: il suo inizio salvato e'
     * di una partita che non ha avuto un punto, e quello della partita di adesso e' il primo tocco, che
     * [persistLiveMatch] scrive sulla riga.
     */
    private var inizioDaFissare = false

    /**
     * Quando e' stata ripresa la partita dal database; null se non e' stata ripresa. Dopo il ripristino
     * l'orologio della partita e' spostato apposta (il tempo ad app chiusa non e' di gioco): un tocco
     * dato PRIMA di quell'istante, per esempio uno messo da parte dal servizio, non si puo' leggere con
     * lui, e usciva con un tempo negativo schiacciato a zero ([tempoDiPartita]).
     */
    private var ripresaAlle: Long? = null

    // DEVE stare sopra init. Il collettore delle impostazioni, lanciato in init, riceve la
    // prima emissione subito e chiama applySport quando lo sport salvato non e' il calcio:
    // applySport scrive _scoreDisplay, che dichiarato piu' in basso era ancora null. Visto su
    // emulatore: con padel salvato l'app crashava a OGNI apertura. Stesso difetto, gia'
    // pagato una volta, di matchEventLog dichiarato dopo init.
    private val _scoreDisplay = MutableLiveData(sportRules.display(sportRules.initial()))

    /**
     * Il punteggio gia' impaginato dalle regole dello sport.
     *
     * L'interfaccia mostra STRINGHE, non interi. Per il calcio `side1Primary` e' "3" e il
     * dettaglio e' null, quindi il risultato a schermo e' identico a prima; per il padel il
     * primario e' "40" o "AV" e il dettaglio "6-4 - 3-2". Cosi' la schermata non deve sapere che
     * sport si sta giocando, ed e' anche la stessa forma che l'orologio ricevera' gia' pronta.
     */
    val scoreDisplay: LiveData<ScoreDisplay> = _scoreDisplay

    // Sopra init: il collettore delle impostazioni, lanciato in init, lo legge alla prima emissione.
    private var impostazioniLette = false

    // Sopra init, come _scoreDisplay: la rilettura del ruolo, lanciata in init, lo scrive.
    private val _ruoloDirettaAggiornato = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emette quando la rilettura del ruolo (una per avvio) l'ha cambiato: il foglio rivede se mostrare l'interruttore. */
    val ruoloDirettaAggiornato: SharedFlow<Unit> = _ruoloDirettaAggiornato

    init {
        viewModelScope.launch {
            matchSettingsRepository.getSettingsFlow().collect { settings ->
                if (_team1Name.value != settings.team1Name) setTeam1Name(settings.team1Name)
                if (_team2Name.value != settings.team2Name) setTeam2Name(settings.team2Name)
                if (_team1Color.value != settings.team1Color) setTeamColor(1, settings.team1Color)
                if (_team2Color.value != settings.team2Color) setTeamColor(2, settings.team2Color)

                // Alla prima lettura la durata e' una sincronizzazione, non un fatto della partita:
                // arriva prima dello sport (le regole sono ancora quelle del calcio) e scriveva
                // "Portiere a 30 secondi" a ogni apertura, anche nel padel.
                val currentDurationSeconds = keeperTimerDuration / 1000
                if (currentDurationSeconds != settings.keeperTimerDuration) {
                    setKeeperTimer(settings.keeperTimerDuration, registra = impostazioniLette)
                }

                // Lo sport si applica solo a partita ferma: un cambio arrivato dalle impostazioni
                // mentre si sta giocando verrebbe ignorato qui e ripreso alla partita successiva.
                // Durante il ripristino il registro e' vuoto solo perche' la partita non e' ancora
                // tornata: lo sport salvato si decide alla fine, e se torna una riga vince la riga.
                regoleDel40 = settings.regoleDel40
                formatiDeiSet = settings.formatiDeiSet
                if (settings.activeSport != _activeSport.value && engine.log.isEmpty()) {
                    if (ripristinoInAttesa) {
                        sportRimandato = settings.activeSport
                    } else {
                        applySport(settings.activeSport)
                    }
                }
                allineaLeRegole()
                impostazioniLette = true
            }
        }

        loadAllPlayers()
        // L'ordine fra bindService e startNewMatch non conta: onServiceConnected arriva sempre in
        // un messaggio successivo del looper, quindi qui matchTimerService e' null in entrambi i
        // casi e gli azzeramenti di startNewMatch non raggiungono il service (B3 era chiuso su
        // questa premessa, falsa: VALIDAZIONE L8). Ed e' giusto cosi': il service riporta da solo
        // cronometro e portiere salvati, che appartengono alla partita che restoreActiveMatchIfAny
        // sta per ripristinare. Ogni partita chiusa o scartata li ha gia' azzerati passando da
        // endMatch o da startNewMatch col service legato; azzerarli anche alla connessione
        // cancellerebbe il tempo di una partita viva, per esempio uno 0-0 al 20' senza riga viva.
        bindService()
        startNewMatch()
        restoreActiveMatchIfAny()
        checkIfOnboardingIsNeeded()
        // Il ruolo nel gruppo scelto si rilegge una volta per avvio (D-3): niente errori se non riesce.
        viewModelScope.launch { if (padelElite.aggiornaIlRuolo()) _ruoloDirettaAggiornato.tryEmit(Unit) }

        viewModelScope.launch {
            connectionManager.connectionState.collect { state ->
                when (state) {
                    is it.vantaggi.scoreboardessential.shared.communication.ConnectionState.Connected -> {
                        Log.d("App", "✓ Connected to ${state.nodeCount} device(s)")
                        _isWearConnected.value = true
                        syncAllDataToWear()
                    }

                    is it.vantaggi.scoreboardessential.shared.communication.ConnectionState.Disconnected -> {
                        Log.d("App", "✗ Not connected")
                        _isWearConnected.value = false
                    }

                    is it.vantaggi.scoreboardessential.shared.communication.ConnectionState.Error -> {
                        Log.e("App", "✗ Error: ${state.message}")
                        _isWearConnected.value = false
                    }
                }
            }
        }

        val filter =
            android.content.IntentFilter().apply {
                addAction(SimplifiedDataLayerListenerService.ACTION_SCORE_UPDATE)
                addAction(SimplifiedDataLayerListenerService.ACTION_TIMER_UPDATE)
                addAction(SimplifiedDataLayerListenerService.ACTION_KEEPER_TIMER_UPDATE)
                addAction(SimplifiedDataLayerListenerService.ACTION_MATCH_STATE_UPDATE)
                addAction(SimplifiedDataLayerListenerService.ACTION_REQUEST_SYNC)
                addAction(SimplifiedDataLayerListenerService.ACTION_SCORE_INTENT)
                addAction(SimplifiedDataLayerListenerService.ACTION_SPORT_INTENT)
                addAction(SimplifiedDataLayerListenerService.ACTION_INTENT_BATCH)
                addAction(SimplifiedDataLayerListenerService.ACTION_SCORER_SELECTED)
                addAction(SimplifiedDataLayerListenerService.ACTION_SERATA_INTENT)
                addAction(SimplifiedDataLayerListenerService.ACTION_SETTING_INTENT)
            }
        androidx.localbroadcastmanager.content.LocalBroadcastManager
            .getInstance(application)
            .registerReceiver(broadcastReceiver, filter)
        // Dopo il ricevitore, e in coda al ripristino (stessa fila del looper): i tocchi arrivati ad
        // app chiusa aspettano che la partita sia tornata e si applicano a lei (L5).
        viewModelScope.launch { applicaIntentiInAttesa() }
    }

    fun benvenutoFatto(): Boolean = sharedPreferences.getBoolean("onboarding_completed", false)

    private fun checkIfOnboardingIsNeeded() {
        if (!benvenutoFatto()) {
            showOnboarding.postValue(Unit)
        }
    }

    private fun bindService() {
        android.util.Log.d("MainViewModel", "Attempting to bind MatchTimerService")
        Intent(getApplication(), MatchTimerService::class.java).also { intent ->
            getApplication<Application>().bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        }
    }

    private fun loadAllPlayers() {
        viewModelScope.launch {
            playerDao.getAllPlayers().collect { players ->
                _allPlayers.postValue(players)
                rinfrescaLeSquadre(players)
                sendPlayersUpdate(players)
            }
        }
    }

    /** Nome o ruoli cambiati in Giocatori: chi e' in squadra teneva la copia di quando era entrato, fino al riavvio. */
    private fun rinfrescaLeSquadre(giocatori: List<PlayerWithRoles>) {
        val perId = giocatori.associateBy { it.player.playerId }
        listOf(_team1Players, _team2Players).forEach { squadra ->
            val prima = squadra.value.orEmpty()
            val dopo =
                prima.map { vecchio ->
                    perId[vecchio.player.playerId]
                        ?.takeIf { it.player.playerName != vecchio.player.playerName || it.roles.toSet() != vecchio.roles.toSet() }
                        ?: vecchio
                }
            if (dopo != prima) squadra.value = dopo
        }
    }

    /**
     * Pushes the full player roster to the Wear device so the watch can attribute
     * goals to a scorer. Serialized via [PlayerData.encodeList].
     */
    private fun sendPlayersUpdate(players: List<PlayerWithRoles>) {
        viewModelScope.launch {
            val encoded =
                PlayerData.encodeList(
                    players.map { pwr ->
                        PlayerData(
                            id = pwr.player.playerId,
                            name = pwr.player.playerName,
                            roles = pwr.roles.map { it.name },
                            goals = pwr.player.goals,
                            appearances = pwr.player.appearances,
                        )
                    },
                )
            connectionManager.sendData(
                path = WearConstants.PATH_PLAYERS,
                data = mapOf(WearConstants.KEY_PLAYERS to encoded),
            )
        }
    }

    /**
     * Butta via la partita in corso senza salvarla.
     *
     * Mancava, e la sua assenza era il vero attrito dietro "un pulsante, due modelli mentali":
     * chi cominciava a segnare per sbaglio, o si accorgeva che il punteggio era sbagliato oltre
     * ogni correzione, aveva UNA sola uscita -- salvare la partita nello storico, e sporcarlo.
     * "Termina" e "azzera" sono due intenzioni diverse e ora sono due scelte diverse.
     *
     * Ritorna `false` quando non c'e' niente da scartare, cosi' chi chiama puo' dirlo invece di
     * far finta di aver fatto qualcosa.
     */
    fun discardMatch(): Boolean {
        // Scartata: la diretta si chiude senza risultato (anche se la partita non era ancora cominciata).
        chiudiLaDiretta(conRisultato = false)
        // Lo stesso criterio di endMatch: uno 0-0 col solo cronometro avviato e' una partita. Senza il
        // cronometro qui, SCARTA diceva "non iniziata" e lasciava il tempo sul telefono e al polso.
        if (currentMatchId == null && engine.log.isEmpty() && (matchTimerValue.value ?: 0L) == 0L) {
            dimenticaLIdSeLaPartitaNonE()
            return false
        }
        // I gol si contano nel momento in cui si sceglie il marcatore: una partita che non c'e' piu' li
        // restituisce, come fa l'annullamento punto per punto. Si leggono ora, prima che il motore si svuoti.
        val marcatori = engine.log.mapNotNull { (it.event as? ScoringEvent.Point)?.playerId }
        if (marcatori.isNotEmpty()) viewModelScope.launch { marcatori.forEach { playerDao.decrementGoals(it) } }
        scartaRigaViva()
        // Una partita scartata non conta per la serata, e la composizione resta com'era.
        serataStore.load()?.let { if (it.inGioco != null) salvaSerata(it.annullaPartita()) }
        startNewMatch()
        sendResetUpdate()
        return true
    }

    /**
     * Cancella la riga viva e la dimentica, in fila con le altre scritture della riga.
     *
     * L'id si legge DENTRO la fila e non adesso: se l'insert del primo punto e' ancora sospeso,
     * adesso e' null, e la riga nata un attimo dopo restava attiva e orfana.
     */
    private fun scartaRigaViva() {
        inFilaSullaRigaViva {
            // Con le sue formazioni: non ci sono FK in cascata.
            currentMatchId?.let { matchDao.deleteLiveMatch(it.toInt()) }
            currentMatchId = null
        }
    }

    private fun inFilaSullaRigaViva(scrittura: suspend () -> Unit) {
        viewModelScope.launch { rigaViva.withLock { scrittura() } }
    }

    private fun startNewMatch() {
        engine.reset()
        // La regola del 40-40 e i set cambiati a partita in corso valgono da qui.
        allineaLeRegole()
        // L'arretrato dell'orologio riguardava la partita di prima: badge e avviso durano fino a qui.
        setWatchNotice(null)
        matchClock.reset()
        // currentMatchId non si tocca qui: lo azzerano, dentro la fila, chi chiude la riga
        // (endMatch) e chi la cancella (scartaRigaViva). Azzerato da fuori, un insert ancora
        // sospeso lo riscriveva dopo, oppure SCARTA non trovava piu' la riga da cancellare.
        matchUuid = null
        matchStartedAt = null
        inizioDaFissare = false
        ripresaAlle = null
        // Le cifre del telefono leggono scoreDisplay, non i due punteggi di testata: senza questa
        // riga, dopo la chiusura restava il risultato vecchio sopra "nessun gol".
        _scoreDisplay.value = sportRules.display(engine.state)
        updateScore(0, 0)
        synchronized(matchEventLog) {
            matchEventLog.clear()
            pubblicaRegistro()
        }
        matchTimerService?.resetTimer()
        _isKeeperTimerExpired.value = false
        if (isServiceBound) {
            matchTimerService?.resetKeeperTimer()
        }

        aggiornaAnnullamento()

        // Niente "premi START": nel padel e nel tennis START e' nascosto. Scegliere la frase
        // dalle capacita' qui non basterebbe: all'avvio questa riga nasce col calcio di default
        // e resta quando le impostazioni portano un altro sport (applySport non la riscrive).
        addMatchEvent(voce(R.string.match_ready))
        sendMatchStateUpdate(true)
    }

    // --- Team Management ---
    // Il registro e l'orologio li aggiorna l'osservatore dei nomi mostrati, che cambiano anche con le rose.
    fun setTeam1Name(name: String) {
        _team1Name.value = name
    }

    fun setTeam2Name(name: String) {
        _team2Name.value = name
    }

    /**
     * Il nome e il colore scelti dal tabellone. Si scrivono nelle impostazioni e tornano da li' (vedi init), come quelli
     * scelti nelle Impostazioni: tenuto solo qui, il nome si perdeva alla prima impostazione che cambiava. Un nome
     * predefinito, in qualunque lingua, si salva come "nessun nome scelto". Null: non cambia.
     */
    fun salvaSquadra(
        team: Int,
        nome: String?,
        colore: Int?,
    ) {
        viewModelScope.launch {
            if (nome != null) {
                val predefinito = EtichettaSquadra.predefinito(nome)
                if (team == 1) {
                    matchSettingsRepository.setTeam1Name(if (predefinito) MatchSettingsRepository.DEFAULT_TEAM1_NAME else nome)
                } else {
                    matchSettingsRepository.setTeam2Name(if (predefinito) MatchSettingsRepository.DEFAULT_TEAM2_NAME else nome)
                }
            }
            if (colore != null) {
                if (team == 1) matchSettingsRepository.setTeam1Color(colore) else matchSettingsRepository.setTeam2Color(colore)
            }
        }
    }

    fun setTeamColor(
        team: Int,
        color: Int,
    ) {
        if (team == 1) {
            _team1Color.value = color
        } else {
            _team2Color.value = color
        }
        sendTeamColorUpdate(team, color)
    }

    // --- Player Management ---
    fun addPlayerToTeam(
        playerWithRoles: PlayerWithRoles,
        teamId: Int,
    ) {
        // Durante il ripristino aspetta, come i punti: il ripristino riscrive le rose con quelle
        // della riga, e il giocatore aggiunto adesso spariva.
        if (rimandataDalRipristino { addPlayerToTeam(playerWithRoles, teamId) }) return
        if (teamId == 1) {
            _team1Players.value = _team1Players.value?.plus(playerWithRoles)
        } else {
            _team2Players.value = _team2Players.value?.plus(playerWithRoles)
        }
        addMatchEvent(voce(R.string.log_player_added, playerWithRoles.player.playerName, nomeSenzaSigle(teamId)), team = teamId)
        refreshServeOrder()
        salvaLeRose()
    }

    fun removePlayerFromTeam(
        playerWithRoles: PlayerWithRoles,
        teamId: Int,
    ) {
        if (rimandataDalRipristino { removePlayerFromTeam(playerWithRoles, teamId) }) return
        if (postoInPartita(playerWithRoles, teamId)) return
        if (teamId == 1) {
            _team1Players.value = _team1Players.value?.minus(playerWithRoles)
        } else {
            _team2Players.value = _team2Players.value?.minus(playerWithRoles)
        }
        refreshServeOrder()
        salvaLeRose()
    }

    /**
     * [playerWithRoles] occupa un posto della partita a coppie gia' cominciata (dal primo punto fino al
     * salvataggio): non si toglie, si puo' solo correggere con [sostituisciGiocatore].
     *
     * Toglierlo e rimetterne un altro riscriveva le rose ma non l'ordine di servizio: con un giocatore nuovo
     * la dashboard rifiutava il file, e chi preparava le coppie della partita dopo prima di salvare questa le
     * cambiava anche a questa, in silenzio. Chi e' oltre i due posti non gioca e si toglie sempre.
     */
    fun postoInPartita(
        playerWithRoles: PlayerWithRoles,
        teamId: Int,
    ): Boolean {
        if (_activeSport.value !in SPORT_DELLA_SERATA || !puntiSegnati()) return false
        val rosa = (if (teamId == 1) _team1Players else _team2Players).value.orEmpty()
        return rosa.indexOfFirst { it.player.playerId == playerWithRoles.player.playerId } in 0 until POSTI_DELLA_COPPIA
    }

    /** Il registro ha almeno un punto: la sola scelta di chi serve non e' ancora una partita, come in [refreshServeOrder]. */
    fun puntiSegnati(): Boolean = engine.log.any { it.event !is ScoringEvent.ServeChoice }

    /**
     * La partita si puo' ancora preparare: nessun punto, 0-0 a schermo (dall'orologio puo' arrivare un punteggio senza
     * registro) e cronometro mai partito. Una scelta di chi serve e' gia' preparazione, non partita.
     */
    fun inPreparazione(): Boolean {
        val adesso = sportRules.display(engine.state)
        val zero = sportRules.display(sportRules.initial())
        return !puntiSegnati() &&
            adesso.side1Primary == zero.side1Primary &&
            adesso.side2Primary == zero.side2Primary &&
            adesso.side1Secondary == zero.side1Secondary &&
            (matchTimerValue.value ?: 0L) == 0L &&
            isMatchTimerRunning.value != true
    }

    /** La regola del 40-40 della partita che comincia, o null dove il 40-40 non c'e'. */
    fun regolaDel40(): DeuceRule? = (sportRules as? RacketRules)?.config?.deuce

    /** La regola del 40-40 scelta per [sportId], o null se non e' mai stata scelta. */
    fun regolaSceltaPer(sportId: String): DeuceRule? = regoleDel40[sportId]

    /** Quanti set si giocano nella partita in corso o che comincia, o null dove i set non ci sono. */
    fun formatoDeiSet(): SetFormat? = (sportRules as? RacketRules)?.let { SetFormat.di(it.config) }

    /** I set scelti per [sportId], o null se non si e' mai scelto. */
    fun setSceltiPer(sportId: String): SetFormat? = formatiDeiSet[sportId]

    /** I set scelti dal foglio "Nuova partita": come [scegliLaRegolaDel40]. */
    fun scegliISet(formato: SetFormat) {
        if (puntiSegnati()) return
        val sportId = sportRules.id
        viewModelScope.launch { matchSettingsRepository.setSetFormat(sportId, formato) }
    }

    /** Il 40-40 scelto dal foglio "Nuova partita": si salva come dalle Impostazioni e [allineaLeRegole] lo applica. */
    fun scegliLaRegolaDel40(regola: DeuceRule) {
        if (puntiSegnati()) return
        val sportId = sportRules.id
        viewModelScope.launch { matchSettingsRepository.setDeuceRule(sportId, regola) }
    }

    /**
     * Lo sport scelto dal foglio "Nuova partita". Una scelta di chi serve gia' fatta riguardava lo sport di prima e si
     * toglie: per [selectSport] sarebbe una partita cominciata, e il cambio non passerebbe.
     */
    fun scegliLoSportDellaPartita(sportId: String): Boolean {
        if (puntiSegnati()) return false
        while (sportId != _activeSport.value && engine.canUndo()) {
            if (annullaUltimaAzione(rimandabile = false) == null) break
        }
        return selectSport(sportId)
    }

    /** Il cambio portiere a tempo, acceso o spento: riacceso torna all'ultima durata, come nelle Impostazioni. */
    fun accendiIlCambioPortiere(acceso: Boolean) {
        viewModelScope.launch {
            matchSettingsRepository.setKeeperTimerDuration(if (acceso) matchSettingsRepository.getKeeperLastOnDuration() else 0L)
        }
    }

    /**
     * I nomi scritti in "Chi gioca?" diventano le due rose. Chi e' gia' nell'app si riusa ([giocatoriPer]), gli altri
     * nascono adesso, senza ruoli. A punti segnati chi e' in campo resta e i nomi nuovi si aggiungono in coda.
     */
    fun mettiLeSquadre(squadre: List<List<NomeScritto>>): Job =
        viewModelScope.launch {
            val inApp = playerDao.getAllPlayers().first()
            val scelti =
                giocatoriPer(squadre, inApp).map { rosa ->
                    rosa.map { (nome, giocatore) ->
                        giocatore ?: Player(playerName = nome, appearances = 0, goals = 0).let {
                            PlayerWithRoles(it.copy(playerId = playerDao.insert(it).toInt()), emptyList())
                        }
                    }
                }
            applicaLeSquadre(scelti[0], scelti[1])
        }

    private fun applicaLeSquadre(
        uno: List<PlayerWithRoles>,
        due: List<PlayerWithRoles>,
    ) {
        if (rimandataDalRipristino { applicaLeSquadre(uno, due) }) return
        if (puntiSegnati()) {
            val inCampo = (_team1Players.value.orEmpty() + _team2Players.value.orEmpty()).map { it.player.playerId }
            listOf(uno, due).forEachIndexed { indice, rosa ->
                rosa.filter { it.player.playerId !in inCampo }.forEach { addPlayerToTeam(it, indice + 1) }
            }
            return
        }
        _team1Players.value = uno
        _team2Players.value = due
        refreshServeOrder()
        salvaLeRose()
    }

    /**
     * Era il nome sbagliato: [nuovo] prende il posto di [vecchio], anche a partita cominciata. Il posto resta
     * quello, quindi cambia solo l'id nell'ordine di servizio: punti, servizio e punteggio sono gli stessi.
     * Non fa niente se [vecchio] non e' piu' in squadra o [nuovo] e' gia' in campo.
     */
    fun sostituisciGiocatore(
        vecchio: PlayerWithRoles,
        nuovo: PlayerWithRoles,
        teamId: Int,
    ) {
        if (rimandataDalRipristino { sostituisciGiocatore(vecchio, nuovo, teamId) }) return
        val via = vecchio.player.playerId
        val entra = nuovo.player.playerId
        val inCampo = (_team1Players.value.orEmpty() + _team2Players.value.orEmpty()).map { it.player.playerId }
        val rosa = if (teamId == 1) _team1Players else _team2Players
        if (entra in inCampo || rosa.value.orEmpty().none { it.player.playerId == via }) return
        rosa.value = rosa.value.orEmpty().map { if (it.player.playerId == via) nuovo else it }
        if (puntiSegnati()) {
            val ordine = sportRules.config.serveOrder.map { if (it == via) entra else it }
            if (ordine != sportRules.config.serveOrder) cambiaOrdineDiServizio(ordine)
        } else {
            refreshServeOrder()
        }
        salvaLeRose()
    }

    // --- Giocatori dalla dashboard ---

    /** La rosa del gruppo di Padel Elite nella scelta dei giocatori. Pigra: con la funzione spenta non apre niente. */
    private val giocatoriDalGruppo: GiocatoriDalGruppo by lazy {
        GiocatoriDalGruppo(
            padelElite.account,
            RosaGruppo(AppDatabase.getDatabase(getApplication()).padelEliteLinkDao(), playerDao, matchDao),
            viewModelScope,
        )
    }

    /**
     * Il dialogo "Aggiungi un giocatore" offre anche la rosa della dashboard: funzione accesa, sport padel e un
     * gruppo scelto. L'accesso si controlla in [elencoDellaScelta], fuori dal thread principale.
     */
    fun sceltaDalGruppoPossibile(): Boolean =
        padelElite.isEnabled && _activeSport.value == SportRegistry.PADEL && padelElite.account.selectedGroup() != null

    /** Rilegge la rosa in sottofondo (al ritorno sulla schermata): il dialogo la trova pronta. Nessun errore mostrato. */
    fun preparaLaRosaDelGruppo() {
        if (!sceltaDalGruppoPossibile()) return
        viewModelScope.launch { senzaErrori { giocatoriDalGruppo.prepara() } }
    }

    /**
     * L'elenco per aggiungere un giocatore, o null se non c'e' un gruppo da offrire: allora vale il dialogo di sempre.
     * Chi e' gia' in campo (in una delle due squadre) non si offre, e i suoi compagni di girone vengono prima.
     */
    suspend fun elencoDellaScelta(): ElencoDellaScelta? {
        if (!sceltaDalGruppoPossibile()) return null
        val inCampo = (_team1Players.value.orEmpty() + _team2Players.value.orEmpty()).map { it.player.playerId }.toSet()
        return senzaErrori { giocatoriDalGruppo.elenco(inCampo) }
    }

    /** Un giocatore della dashboard scelto: il suo giocatore dell'app, nato adesso se serve, o gli omonimi da far scegliere. Null se la scrittura fallisce. */
    suspend fun scegliDallaDashboard(
        gruppo: String,
        remote: RemotePlayer,
    ): SceltaDallaDashboard? = senzaErrori { giocatoriDalGruppo.scegli(gruppo, remote) }

    /** "E' lui": collega l'omonimo e restituisce il suo id; null se la scrittura fallisce. */
    suspend fun unisciAllOmonimo(
        gruppo: String,
        remote: RemotePlayer,
        localId: Int,
    ): Int? = senzaErrori { giocatoriDalGruppo.unisci(gruppo, remote, localId) }

    /** "E' un'altra persona": un giocatore nuovo, gia' collegato; null se la scrittura fallisce. */
    suspend fun creaDallaDashboard(
        gruppo: String,
        remote: RemotePlayer,
    ): Int? = senzaErrori { giocatoriDalGruppo.creaNuovo(gruppo, remote) }

    /** Il giocatore dell'app con i suoi ruoli, per metterlo in squadra: dalla rosa in memoria o, appena creato, dal database. */
    suspend fun giocatoreDellApp(localId: Int): PlayerWithRoles? =
        _allPlayers.value.orEmpty().firstOrNull { it.player.playerId == localId }
            ?: senzaErrori { playerDao.getPlayersWithRoles(listOf(localId)).firstOrNull() }

    /** Una lettura o scrittura che fallisce (rete, database) diventa null: il dialogo lo dice, l'app non cade. */
    private suspend fun <T> senzaErrori(azione: suspend () -> T): T? =
        try {
            azione()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    /**
     * Scambia i due giocatori di una squadra: chi era primo diventa secondo, e con lui cambia chi
     * serve per primo ([refreshServeOrder]). Solo a registro vuoto: dal primo punto l'ordine e'
     * quello della partita, e riscriverlo falserebbe l'attribuzione dei punti gia' giocati.
     *
     * Come ogni cambio di rosa aspetta la fine del ripristino e riscrive le rose della riga viva:
     * dopo un punto annullato a zero la riga esiste ancora, e deve tornare con l'ordine nuovo.
     */
    fun swapPlayers(teamId: Int) {
        if (rimandataDalRipristino { swapPlayers(teamId) }) return
        if (engine.log.isNotEmpty()) return
        val rosa = if (teamId == 1) _team1Players else _team2Players
        val giocatori = rosa.value.orEmpty()
        if (giocatori.size < 2) return
        rosa.value = listOf(giocatori[1], giocatori[0]) + giocatori.drop(2)
        refreshServeOrder()
        salvaLeRose()
    }

    /** La serata in corso, o null: una sola, ricordata fra due aperture dell'app finche' non si chiude. */
    fun serataInCorso(): Serata? = serataStore.load()

    /**
     * Si sta giocando una partita: il registro del motore non e' vuoto e non si sta chiudendo. Sincrono, a
     * differenza di [canUndo] (postValue) e del motore, che [endMatch] svuota solo dentro la fila: chi
     * chiede subito dopo il salvataggio deve leggere "no".
     */
    fun partitaInCorso(): Boolean = engine.log.isNotEmpty() && !chiusuraInCorso

    /**
     * La serata si gioca solo negli sport a coppie: padel e tennis (il tennis diventa doppio con le rose di due). Dove
     * [FunzioniExtra] e' spenta non c'e': da qui passano il foglio, la fine partita e cio' che si manda all'orologio.
     */
    fun sportDellaSerata(): Boolean = FunzioniExtra.attive && _activeSport.value in SPORT_DELLA_SERATA

    /**
     * "Inizia la partita" della serata: le due coppie composte diventano le rose di questa partita.
     *
     * E' solo un modo di riempire le rose: il resto (ordine di servizio dai posti, riga viva, storico,
     * invio a Padel Elite) e' quello di ogni partita, perche' passa dalle stesse [refreshServeOrder] e
     * [salvaLeRose] di [addPlayerToTeam]. Come lo scambio, si fa solo a registro vuoto: dal
     * primo punto le coppie sono quelle della partita. L'esito dice perche' non si e' avviata (partita in
     * corso, sport non a coppie, niente bozza) o che l'avvio e' rimandato alla fine del ripristino.
     *
     * La serata ricorda che questa partita e' sua ([Serata.inGioco]): [endMatch] la chiude e propone la
     * successiva, [discardMatch] la scarta, un cambio di sport la annulla.
     */
    fun avviaPartitaDellaSerata(): EsitoAvvioSerata {
        if (rimandataDalRipristino { avviaPartitaDellaSerata() }) return EsitoAvvioSerata.RIMANDATA
        if (engine.log.isNotEmpty()) return EsitoAvvioSerata.PARTITA_IN_CORSO
        if (!sportDellaSerata()) return EsitoAvvioSerata.SPORT_NON_AMMESSO
        val serata = serataStore.load() ?: return EsitoAvvioSerata.NESSUNA_BOZZA
        val bozza = serata.bozza ?: return EsitoAvvioSerata.NESSUNA_BOZZA
        salvaSerata(serata.consegna())
        viewModelScope.launch {
            val giocatori = playerDao.getPlayersWithRoles(bozza.posti).associateBy { it.player.playerId }
            // Nel frattempo e' partito un punto: le coppie sono quelle della partita, non si toccano piu'.
            if (engine.log.isNotEmpty()) return@launch
            _team1Players.value = bozza.squadra1.mapNotNull { giocatori[it] }
            _team2Players.value = bozza.squadra2.mapNotNull { giocatori[it] }
            refreshServeOrder()
            salvaLeRose()
        }
        return EsitoAvvioSerata.AVVIATA
    }

    /**
     * La partita salvata chiude quella della serata, se era sua, con le coppie con cui si e' giocato
     * davvero e i game di ciascuna (servono per lo spareggio dei quattro). Se non si e' giocato in coppia (sport cambiato, una rosa scesa a uno) non e' una partita
     * della serata: si annulla invece di registrarla con la composizione consegnata.
     */
    private fun chiudiLaPartitaDellaSerata(
        uno: List<Int>,
        due: List<Int>,
    ) {
        val serata = serataStore.load() ?: return
        if (serata.inGioco == null) return
        val inCoppia = sportDellaSerata() && uno.size == 2 && due.size == 2 && (uno + due).toSet().size == 4
        salvaSerata(
            if (inCoppia) serata.chiudiPartita(Composizione(uno, due), Risultato.da(engine.state)) else serata.annullaPartita(),
        )
    }

    /** La partita consegnata alla serata non e' piu' sua (sport cambiato): la serata la dimentica. */
    private fun annullaLaPartitaDellaSerata() {
        val serata = serataStore.load() ?: return
        if (serata.inGioco != null) salvaSerata(serata.annullaPartita())
    }

    /** Ogni scrittura della serata da qui la dice anche all'orologio, che mostra la prossima partita. */
    private fun salvaSerata(serata: Serata) {
        serataStore.save(serata)
        pubblicaCoppie()
    }

    /**
     * L'orologio chiede di cambiare un'impostazione essenziale. Si scrive nelle impostazioni, come dalla
     * schermata del telefono, e da li' il flusso delle impostazioni la applica: una strada sola, con le
     * sue guardie. La regola del 40-40 e i set cambiano solo a partita ferma e dove ci sono; il portiere solo
     * dove c'e', fra 5 secondi e 10 minuti. In ogni caso riparte lo stato v2: e' la risposta del polso.
     */
    internal fun applicaImpostazioneDalPolso(
        impostazione: String,
        valore: String,
    ) {
        when (impostazione) {
            WearConstants.SETTING_DEUCE -> {
                val regola = DeuceRule.daNome(valore)
                if (regola != null && sportRules is RacketRules && engine.log.isEmpty() && !ripristinoInAttesa) {
                    val sport = sportRules.id
                    viewModelScope.launch { matchSettingsRepository.setDeuceRule(sport, regola) }
                    return
                }
            }

            WearConstants.SETTING_SETS -> {
                val formato = SetFormat.daNome(valore)
                if (formato != null && sportRules is RacketRules && engine.log.isEmpty() && !ripristinoInAttesa) {
                    val sport = sportRules.id
                    viewModelScope.launch { matchSettingsRepository.setSetFormat(sport, formato) }
                    return
                }
            }

            WearConstants.SETTING_KEEPER -> {
                val secondi = valore.toLongOrNull()
                // 0 spegne il portiere: niente conto, niente slot, niente cambio a tempo.
                if (secondi != null && DurataPortiere.chiestaDalPolsoValida(secondi) && sportRules.capabilities.hasAuxCountdown) {
                    viewModelScope.launch { matchSettingsRepository.setKeeperTimerDuration(secondi) }
                    return
                }
            }
        }
        sendStateV2()
    }

    /**
     * L'orologio chiede di cambiare la prossima partita della serata (ruotare, scambiare due posti,
     * cominciarla). La regola resta qui: il polso manda la bozza su cui ha deciso ([base]), e se nel
     * frattempo e' cambiata (un tocco sul telefono, una seconda richiesta) non si applica niente, perche'
     * "scambia i posti 1 e 2" su un'altra bozza scambierebbe altri giocatori. A partita cominciata le
     * coppie sono quelle del motore e non si toccano. In ogni caso si ripubblicano le coppie: la versione
     * nuova e' la risposta che il polso aspetta, anche quando dice "non e' cambiato niente".
     */
    private fun applicaIntentoDellaSerata(
        azione: String,
        base: String,
        da: Int,
        a: Int,
    ) {
        try {
            if (engine.log.isNotEmpty() || chiusuraInCorso || !sportDellaSerata()) return
            val serata = serataStore.load() ?: return
            val bozza = serata.bozza ?: return
            if (CoppieAlPolso.base(bozza) != base) return
            when (azione) {
                WearConstants.SERATA_ROTATE -> salvaSerata(serata.ruota())
                WearConstants.SERATA_SWAP -> if (da in 0..3 && a in 0..3 && da != a) salvaSerata(serata.scambia(da, a))
                WearConstants.SERATA_START -> avviaPartitaDellaSerata()
            }
        } finally {
            pubblicaCoppie()
        }
    }

    /**
     * Le coppie all'orologio ([CoppieAlPolso]): la rosa a tabellone e la prossima partita della serata.
     * Sincrona: i nomi vengono dalla rosa gia' in memoria, cosi' la versione segue l'ordine di cattura e
     * una pubblicazione vecchia non puo' arrivare dopo una nuova. La chiama anche la schermata principale
     * quando torna in primo piano, perche' la Serata scrive la sua bozza senza passare di qui.
     */
    fun pubblicaCoppie() {
        val nomi = _allPlayers.value.orEmpty().associate { it.player.playerId to it.player.playerName }
        val dati =
            CoppieAlPolso.dati(
                rosa1 = _team1Players.value.orEmpty().map { it.player.playerName },
                rosa2 = _team2Players.value.orEmpty().map { it.player.playerName },
                serata = if (sportDellaSerata()) serataStore.load() else null,
                nomeDi = { nomi[it] },
            )
        versioneCoppie = maxOf(versioneCoppie + 1, System.currentTimeMillis())
        coppieDa.trySend(dati + (WearConstants.KEY_PAIRS_VERSION to versioneCoppie))
    }

    /**
     * Salva le rose: nelle preferenze ([ripristinaLeSquadre]) e, se c'e', sulla riga viva, in fila con le altre sue
     * scritture.
     *
     * Le rose vivevano solo in memoria: dopo la morte del processo la partita tornava senza
     * giocatori, END MATCH non salvava presenze ne' formazioni e l'export del padel diceva che
     * ne mancavano quattro. Sulla riga che non c'e' ancora le scrive chi la crea.
     */
    private fun salvaLeRose() {
        // Le rose fanno parte del file della diretta (servono quattro giocatori): chi trasmette lo aggiorna.
        aggiornaLaDiretta()

        fun ids(rosa: List<PlayerWithRoles>?) = rosa.orEmpty().joinToString(",") { it.player.playerId.toString() }
        sharedPreferences
            .edit()
            .putString(CHIAVE_SQUADRA_1, ids(_team1Players.value))
            .putString(CHIAVE_SQUADRA_2, ids(_team2Players.value))
            .putLong(CHIAVE_SQUADRE_ALLE, System.currentTimeMillis())
            .apply()
        inFilaSullaRigaViva {
            currentMatchId?.let { scriviRose(it) }
        }
    }

    /** Le rose di adesso sulla riga [id], nel loro ordine. Solo dentro la fila di [rigaViva]. */
    private suspend fun scriviRose(id: Long) {
        // L'ordine di servizio segue le rose finche' il registro e' vuoto: dopo un punto annullato
        // a zero la riga c'e' gia', e senza questo tornava con le rose nuove e l'ordine vecchio.
        // Una transazione sola: a meta' strada le rose non devono cambiare senza l'ordine.
        matchDao.replaceLineupAndServeOrder(
            id.toInt(),
            _team1Players.value.orEmpty().map { it.player.playerId },
            _team2Players.value.orEmpty().map { it.player.playerId },
            Match.encodeServeOrder(sportRules.config.serveOrder),
        )
    }

    fun createNewPlayer(
        name: String,
        roleIds: List<Int>,
    ) {
        viewModelScope.launch {
            val player =
                Player(
                    playerName = name,
                    appearances = 0,
                    goals = 0,
                )
            val playerRepository = PlayerRepository(playerDao)
            playerRepository.insertPlayerWithRoles(player, roleIds)
            addMatchEvent(voce(R.string.log_player_created, name))
        }
    }

    // --- Score Management ---
    fun updateScore(
        team1: Int,
        team2: Int,
    ) {
        if (!WearDataValidator.isValidScore(team1) || !WearDataValidator.isValidScore(team2)) {
            Log.w("MainViewModel", "Refusing to set out-of-range score: $team1-$team2")
            return
        }
        _team1Score.value = team1
        _team2Score.value = team2

        punteggioV1Da.trySend(
            mapOf(
                WearConstants.KEY_TEAM1_SCORE to team1,
                WearConstants.KEY_TEAM2_SCORE to team2,
            ),
        )

        // Il v2 esce dallo stesso imbuto del v1, cosi' i due non possono mai divergere: ogni
        // chiamante che aggiorna il punteggio (publishEngineState, syncAllDataToWear,
        // startNewMatch, restoreActiveMatchIfAny, sendResetUpdate) passa di qui.
        sendStateV2()
    }

    /**
     * Il punteggio GIA' IMPAGINATO sul path v2. Il telefono e' autoritativo: l'orologio rende
     * stringhe e non esegue mai regole.
     *
     * **Convenzione delle stringhe assenti** (da leggere insieme al lato orologio): le chiavi ci
     * sono SEMPRE, e il valore VUOTO significa "niente da mostrare". Cosi' chi legge ha una regola
     * sola -- `getString(chiave, "")` e poi `isEmpty()` -- invece di dover distinguere una chiave
     * mancante da una chiave vuota. Per la stessa ragione [WearConstants.KEY_SERVING_SIDE] vale 0
     * quando nessuno e' al servizio: i lati sono 1 e 2, quindi 0 non e' ambiguo.
     *
     * `KEY_TIMESTAMP` lo aggiunge gia' `sendData` a ogni invio, ed e' portante: senza, il Data
     * Layer non riconsegna un DataItem identico al precedente e un punteggio che torna al valore
     * di prima non arriverebbe.
     */
    private fun sendStateV2() {
        // Impaginato al momento dallo stato del motore invece che da _scoreDisplay: quella
        // LiveData viene scritta anche con postValue, quindi il suo `value` puo' essere indietro
        // di un giro rispetto al motore.
        val display = sportRules.display(engine.state)
        val capacita = sportRules.capabilities
        val scegliibili = SportRegistry.selectable()
        val regoleDel40AlPolso = if (sportRules is RacketRules) DeuceRule.entries else emptyList()
        val setAlPolso = if (sportRules is RacketRules) SetFormat.entries else emptyList()
        val partitaIniziata = engine.log.isNotEmpty()
        val registro = MatchLogCodec.encode(engine.log)
        // L'identita' nasce QUI, sincrona, col primo evento: persistLiveMatch la scriveva dentro una
        // coroutine accodata, dopo questo stato, e il polso si portava dietro un uuid vuoto (L5): un
        // arretrato calcolato su una partita poteva allora entrare in un'altra che cominciasse allo
        // stesso modo. Un registro vuoto non ha ancora una partita da identificare.
        if (partitaIniziata && matchUuid == null) matchUuid = UUID.randomUUID().toString()
        // Prima del primo punto un id gia' nato per la diretta non e' ancora della partita agli occhi dell'orologio.
        val uuidDellaPartita = if (partitaIniziata) matchUuid.orEmpty() else ""
        // Letto QUI, insieme al registro: dentro la coroutine arrivava dopo registraBatchApplicato, e uno
        // stato col registro di prima (un cambio sport nel batch, uno stato intermedio) portava l'id del
        // blocco appena applicato. Il polso lo prende come base delle voci rimaste e lo salva su disco (L5).
        val ultimoBatch = sharedPreferences.getLong(PREF_BATCH_APPLICATO_ULTIMO, 0L)
        // La versione si prende QUI, insieme al resto, e non quando parte l'invio: e' l'ordine in cui
        // gli stati sono stati catturati, e per l'orologio uno stato con versione minore e' superato.
        versioneStato = maxOf(versioneStato + 1, System.currentTimeMillis())
        statoV2Da.trySend(
            mapOf(
                WearConstants.KEY_PROTO_VERSION to WearConstants.PROTO_VERSION,
                WearConstants.KEY_SPORT_ID to sportRules.id,
                WearConstants.KEY_SIDE1_PRIMARY to display.side1Primary,
                WearConstants.KEY_SIDE1_SECONDARY to (display.side1Secondary ?: ""),
                WearConstants.KEY_SIDE2_PRIMARY to display.side2Primary,
                WearConstants.KEY_SIDE2_SECONDARY to (display.side2Secondary ?: ""),
                WearConstants.KEY_PERIOD_LABEL to (display.periodLabel ?: ""),
                WearConstants.KEY_SERVING_SIDE to (display.servingSide ?: 0),
                WearConstants.KEY_SERVING_SLOT to (display.servingPlayerSlot ?: 0),
                // La regola del 40-40: l'orologio rifa' il calcolo dei tocchi in coda con :core, e
                // con la regola del registro un killer point gli chiudeva il game al primo 40-40.
                WearConstants.KEY_DEUCE_RULE to Match.encodeDeuceRule(sportRules),
                // Le regole fra cui il polso puo' scegliere, gia' tradotte come gli sport; vuote dove il
                // 40-40 non c'e'. E la durata del portiere dove c'e': il menu del polso le mostra.
                WearConstants.KEY_DEUCE_IDS to regoleDel40AlPolso.joinToString(WearConstants.SPORT_SEPARATOR) { it.name },
                WearConstants.KEY_DEUCE_LABELS to
                    regoleDel40AlPolso.joinToString(WearConstants.SPORT_SEPARATOR) { deuceLabel(getApplication(), it) },
                // I set: stessa ragione e stessa forma. Senza, a telefono lontano il polso si fermava al primo set.
                WearConstants.KEY_SET_FORMAT to Match.encodeSetFormat(sportRules),
                WearConstants.KEY_SET_FORMAT_IDS to setAlPolso.joinToString(WearConstants.SPORT_SEPARATOR) { it.name },
                WearConstants.KEY_SET_FORMAT_LABELS to
                    setAlPolso.joinToString(WearConstants.SPORT_SEPARATOR) { setFormatLabel(getApplication(), it) },
                WearConstants.KEY_KEEPER_SECONDS to (if (capacita.hasAuxCountdown) keeperTimerDuration / 1000 else 0L),
                // Il portiere c'e' nello sport anche se e' spento: il menu del polso offre la scelta con Off.
                WearConstants.KEY_KEEPER_OFFERED to capacita.hasAuxCountdown,
                WearConstants.KEY_CAP_HAS_CLOCK to (capacita.clock != ClockMode.NONE),
                // Spento, l'orologio non mostra ne' il conto ne' il suo bersaglio di tocco.
                WearConstants.KEY_CAP_HAS_AUX_TIMER to (capacita.hasAuxCountdown && keeperTimerDuration > 0),
                WearConstants.KEY_CAP_ATTRIBUTES_SCORER to capacita.attributesScorer,
                WearConstants.KEY_CAP_DECREMENT_IS_UNDO to capacita.decrementIsUndo,
                // Lo sport corrente e quelli fra cui si puo' scegliere, gia' tradotti: e'
                // l'unico modo perche' l'orologio offra il cambio sport senza conoscere :core.
                WearConstants.KEY_SPORT_LABEL to sportLabel(getApplication(), sportRules.id),
                WearConstants.KEY_SPORT_IDS to scegliibili.joinToString(WearConstants.SPORT_SEPARATOR) { it.id },
                WearConstants.KEY_SPORT_LABELS to
                    scegliibili.joinToString(WearConstants.SPORT_SEPARATOR) {
                        sportLabel(getApplication(), it.id)
                    },
                // Con una partita gia' cominciata il cambio sport viene rifiutato: l'orologio
                // lo sa PRIMA di chiederlo, e puo' dirlo invece di far partire una richiesta
                // che sa gia' come finisce.
                WearConstants.KEY_MATCH_IN_PROGRESS to partitaIniziata,
                // Il registro, non il punteggio: e' cio' che permette al polso di rifare lo
                // stesso calcolo con lo stesso codice quando resta senza telefono.
                WearConstants.KEY_EVENT_LOG to registro,
                WearConstants.KEY_MATCH_OVER to display.matchOver,
                // L'ultimo arretrato applicato: se l'ack si perde, il polso toglie le voci dalla
                // coda da qui. 0 se non ne e' mai entrato uno.
                WearConstants.KEY_LAST_BATCH_ID to ultimoBatch,
                // L'identita' della partita: il polso la porta nel batch, e il telefono accoda
                // solo se e' la stessa. Vuota finche' la partita non ha il suo uuid (col primo punto).
                WearConstants.KEY_MATCH_UUID to uuidDellaPartita,
                // Additiva: chi non la conosce la ignora, e un telefono che non la manda e' un telefono
                // vecchio, il cui stato l'orologio applica come prima.
                WearConstants.KEY_STATE_VERSION to versioneStato,
            ),
        )
    }

    /**
     * Un canale CONFLATED con un solo consumatore che manda su [path]: un invio alla volta, nell'ordine,
     * e sempre l'ULTIMO valore messo (uno sostituito prima di partire non si manda).
     */
    private fun pubblicatore(path: String): Channel<Map<String, Any>> {
        val canale = Channel<Map<String, Any>>(Channel.CONFLATED)
        viewModelScope.launch {
            for (dati in canale) {
                connectionManager.sendData(path = path, data = dati, urgent = true)
            }
        }
        return canale
    }

    /** Proietta lo stato del motore sulle LiveData e lo propaga all'orologio. */
    private fun publishEngineState() {
        val (uno, due) = engine.state.headline()
        _scoreDisplay.value = sportRules.display(engine.state)
        val racchetta = engine.state as? RacketScore
        val giocati = racchetta?.let { s -> s.closedSets.sumOf { it.games.sum() } + s.gamesInSet.sum() } ?: 0
        val eventi = engine.log.size
        if (eventi == registroPubblicato + 1 && giocati == gameGiocatiPubblicati + 1 && racchetta?.wonBy == null) {
            fineGame.value = Unit
        }
        gameGiocatiPubblicati = giocati
        registroPubblicato = eventi
        updateScore(uno, due)
        persistLiveMatch()
        aggiornaAnnullamento()
        // Ogni cambiamento del registro (un punto, un annullamento, anche dall'orologio) passa di qui.
        aggiornaLaDiretta()
    }

    /** Il pulsante di annullamento segue il motore: c'e' se il suo registro ha qualcosa da togliere. */
    private fun aggiornaAnnullamento() {
        _canUndo.postValue(engine.canUndo())
        // Dove passa ogni cambio del registro passa anche "c'e' una partita": il servizio in primo piano la segue.
        sincronizzaServizioPartita()
    }

    /**
     * Allinea il servizio in primo piano a "c'e' una partita in corso". Tiene vivo il processo col telefono in
     * tasca: senza, Samsung lo congela e il motore smette di rispondere all'orologio. Parte solo con l'app
     * visibile (altrimenti il sistema lo rifiuta senza danni): la schermata lo richiede a ogni onResume.
     */
    fun sincronizzaServizioPartita() {
        PartitaInCorsoServizio.imposta(getApplication(), partitaInCorso())
    }

    /**
     * Scrive la partita in corso, creando la riga alla prima azione utile.
     *
     * La riga NON nasce alla costruzione del ViewModel: altrimenti ogni apertura dell'app
     * lascerebbe in cronologia una partita vuota mai giocata. Nasce al primo punto, che e' il
     * momento in cui esiste davvero qualcosa da non perdere.
     *
     * Una scrittura per punto su Dispatchers.IO. E' il prezzo per cui, oggi, il cronometro
     * sopravvive alla morte del processo (il service lo persiste per conto suo) mentre punteggio
     * e registro no: si torna con il cronometro a 12:34 e il tabellone a 0-0.
     */
    private fun persistLiveMatch() {
        val (uno, due) = engine.state.headline()
        val log = MatchLogCodec.encode(engine.log)
        // In fila: il secondo punto aspetta che l'insert del primo ritorni, e aggiorna la riga
        // invece di crearne un'altra.
        inFilaSullaRigaViva {
            val id = currentMatchId
            if (id == null) {
                if (uno == 0 && due == 0 && engine.log.isEmpty()) return@inFilaSullaRigaViva
                // L'id del file nasce qui, col primo punto, e non all'export: due export della
                // stessa partita devono portare lo stesso id. L'inizio e' quello dell'orologio
                // della partita, cioe' del primo punto, anche per una partita consegnata
                // dall'orologio ore dopo. L'ordine di servizio qui e' gia' definitivo:
                // refreshServeOrder non lo cambia piu' dopo il primo punto. Le rose nascono con
                // la riga, nella stessa transazione, per tornare col ripristino.
                val uuid = matchUuid ?: UUID.randomUUID().toString().also { matchUuid = it }
                val inizio = matchStartedAt ?: (matchClock.startEpoch ?: System.currentTimeMillis()).also { matchStartedAt = it }
                currentMatchId =
                    matchDao.insertLiveMatch(
                        Match(
                            team1Id = 1,
                            team2Id = 2,
                            team1Score = uno,
                            team2Score = due,
                            timestamp = System.currentTimeMillis(),
                            isActive = true,
                            sportId = sportRules.id,
                            eventLog = log,
                            serveOrder = Match.encodeServeOrder(sportRules.config.serveOrder),
                            startedAt = inizio,
                            matchUuid = uuid,
                            deuceRule = Match.encodeDeuceRule(sportRules),
                            setFormat = Match.encodeSetFormat(sportRules),
                        ),
                        _team1Players.value.orEmpty().map { it.player.playerId },
                        _team2Players.value.orEmpty().map { it.player.playerId },
                    )
            } else {
                if (inizioDaFissare && engine.log.isNotEmpty()) {
                    val inizio = matchClock.startEpoch ?: System.currentTimeMillis()
                    matchStartedAt = inizio
                    matchDao.updateLiveStartedAt(id.toInt(), inizio)
                    inizioDaFissare = false
                }
                matchDao.updateLiveMatch(id.toInt(), uno, due, log)
            }
        }
    }

    /**
     * Ripristina una partita rimasta aperta.
     *
     * Volutamente ASINCRONO e successivo a [startNewMatch]: la costruzione del ViewModel continua
     * a lasciare il tabellone a 0-0 esattamente come prima, e il ripristino arriva dopo, se c'e'
     * qualcosa da ripristinare. Cosi' il comportamento predefinito non cambia e nessun test
     * esistente cambia di significato.
     */
    private fun restoreActiveMatchIfAny() {
        ripristinoInAttesa = true
        viewModelScope.launch {
            ripristinoInCorso = true
            try {
                ripristina()
            } finally {
                fineRipristino()
            }
        }
    }

    /**
     * Nessuna partita aperta: tornano le squadre fatte da meno di [DURATA_DELLE_SQUADRE_MS]. La riga viva
     * nasce col primo punto, e prima di quello, o fra due partite, la morte del processo le perdeva.
     */
    private suspend fun ripristinaLeSquadre() {
        val eta = System.currentTimeMillis() - sharedPreferences.getLong(CHIAVE_SQUADRE_ALLE, 0L)
        if (eta !in 0L..DURATA_DELLE_SQUADRE_MS) return
        val (uno, due) =
            listOf(CHIAVE_SQUADRA_1, CHIAVE_SQUADRA_2).map { chiave ->
                sharedPreferences
                    .getString(chiave, null)
                    .orEmpty()
                    .split(",")
                    .mapNotNull { it.toIntOrNull() }
            }
        if (uno.isEmpty() && due.isEmpty()) return
        val giocatori = playerDao.getPlayersWithRoles(uno + due).associateBy { it.player.playerId }
        _team1Players.value = uno.mapNotNull { giocatori[it] }
        _team2Players.value = due.mapNotNull { giocatori[it] }
        refreshServeOrder()
    }

    private suspend fun ripristina() {
        val attiva = matchDao.getActiveMatchOnce() ?: return ripristinaLeSquadre()
        // Le rose della riga, lette prima di toccare lo stato: dopo, il ripristino non sospende
        // piu'. Nell'ordine salvato, che e' quello dell'export e dell'ordine di servizio.
        val schieramento = matchDao.getMatchLineup(attiva.matchId)
        val giocatori =
            if (schieramento.isEmpty()) {
                emptyMap()
            } else {
                playerDao.getPlayersWithRoles(schieramento.map { it.localId }).associateBy { it.player.playerId }
            }
        // Le regole della riga, e prima di restoreLog: lo sport e l'ordine di servizio con cui
        // la partita e' cominciata. Il registro ripiegato con le regole in vigore adesso (un
        // cambio sport dall'orologio, o le impostazioni) dava un altro punteggio, e la
        // partita finiva scritta su una riga con lo sport sbagliato.
        val regole = attiva.regole()
        sportRules = regole
        engine = MatchEngine(regole)
        _activeSport.value = regole.id
        _sportCapabilities.value = regole.capabilities
        // La riga vince sullo sport arrivato dalle impostazioni durante il ripristino, e le
        // impostazioni si allineano alla riga: altrimenti dicono padel mentre si gioca a calcio.
        sportRimandato = null
        viewModelScope.launch { matchSettingsRepository.setActiveSport(regole.id) }
        currentMatchId = attiva.matchId.toLong()
        // Dalla riga e non dall'orologio: dopo il ripristino l'inizio dell'orologio e'
        // spostato apposta, per non contare il tempo in cui l'app e' rimasta chiusa.
        matchUuid = attiva.matchUuid
        matchStartedAt = attiva.startedAt
        // Una riga senza eventi (un gol e ANNULLA) non ha avuto una partita: il suo inizio non e'
        // quello di adesso, e se e' di ieri sera la partita nuova risultava cominciata ieri sera.
        if (MatchLogCodec.decode(attiva.eventLog)?.isEmpty() == true) {
            matchStartedAt = null
            inizioDaFissare = true
        }
        // Direttamente nelle LiveData, senza refreshServeOrder: l'ordine di servizio e' quello
        // della riga, gia' nelle regole qui sopra.
        _team1Players.value = schieramento.filter { it.side == 1 }.mapNotNull { giocatori[it.localId] }
        _team2Players.value = schieramento.filter { it.side == 2 }.mapNotNull { giocatori[it.localId] }
        val eventi = MatchLogCodec.decode(attiva.eventLog)
        if (eventi != null) {
            engine.restoreLog(eventi)
            // Il tempo in cui l'app e' rimasta chiusa non e' tempo di gioco.
            eventi.lastOrNull()?.atMillis?.let {
                val adesso = System.currentTimeMillis()
                matchClock.resume(it, adesso)
                ripresaAlle = adesso
            }
            val (uno, due) = engine.state.headline()
            // Con value e non postValue: il ripristino gira sul main, e un postValue arriva in un
            // messaggio successivo, DOPO le cifre dei tocchi messi da parte applicati qui sotto da
            // fineRipristino. Lo schermo restava al 3-0 del ripristino mentre il motore era a 3-2.
            _scoreDisplay.value = sportRules.display(engine.state)
            updateScore(uno, due)
        } else {
            // Cronologia illeggibile (formato piu' recente, riga corrotta): si recupera
            // comunque il punteggio di testata invece di perdere la partita. Degradare una
            // riga di cronologia e' accettabile; perdere il punteggio no.
            Log.w("MainViewModel", "eventLog illeggibile per la partita ${attiva.matchId}: recupero il solo punteggio")
            seedEngineFromAbsolute(attiva.team1Score, attiva.team2Score)
            updateScore(attiva.team1Score, attiva.team2Score)
        }
        rebuildEventsAndUndo()
        addMatchEvent(voce(R.string.match_resumed))
    }

    /**
     * Chiude la finestra del ripristino: lo sport arrivato dalle impostazioni vale solo se non e'
     * tornata una partita, e gli intenti dell'orologio e i tocchi tenuti da parte si applicano
     * adesso, nel loro ordine, come se arrivassero ora.
     */
    private fun fineRipristino() {
        ripristinoInAttesa = false
        ripristinoInCorso = false
        sportRimandato?.let { if (it != _activeSport.value && engine.log.isEmpty()) applySport(it) }
        sportRimandato = null
        allineaLeRegole()
        val rimandate = azioniRimandate.toList()
        azioniRimandate.clear()
        rimandate.forEach { it() }
        // La diretta accesa prima della morte del processo riprende con la partita tornata (o si chiude se la partita non c'e' piu').
        if (padelElite.isEnabled) padelElite.diretta.riprendi(fotoDellaDiretta())
    }

    /**
     * Tiene da parte un tocco sul telefono arrivato durante il ripristino; true se l'ha tenuto.
     *
     * Come per gli intenti dell'orologio: sul motore ancora vuoto il tocco apriva una seconda riga
     * attiva, il cui insert tornava dopo il ripristino e gli rubava currentMatchId. La partita
     * ripresa restava attiva ma non piu' seguita, e END MATCH chiudeva quella sbagliata.
     */
    private fun rimandataDalRipristino(azione: () -> Unit): Boolean {
        if (!ripristinoInCorso) return false
        azioniRimandate.add(azione)
        return true
    }

    /**
     * Ricostruisce dal registro del motore le righe del registro a schermo e lo stato
     * dell'annullamento, come li avrebbero lasciati [addPointRow], [attributeScorer] e
     * [subtractScore] se la partita non fosse mai stata interrotta. Serve al ripristino e alla
     * partita consegnata dall'orologio, che arrivano entrambi con un registro gia' scritto.
     *
     * Senza, dopo "Partita ripresa" il tabellone diceva 15-0 ma il registro non aveva nessuna
     * riga di punto e il pulsante di annullamento non c'era: i punti recuperati erano definitivi.
     *
     * Si ripercorre il fold e si salta l'evento che non cambia lo stato, con la stessa guardia
     * dei percorsi dal vivo: i registri scritti dalle versioni precedenti contengono ancora
     * tocchi inerti, che dal vivo non avevano prodotto righe.
     *
     * I gol dei giocatori NON si toccano: erano gia' stati contati quando il punto e' stato
     * attribuito. Li decrementera' [undoLastGoal], come per un punto segnato adesso.
     *
     * [da] e' il primo evento da riscrivere: quelli prima hanno gia' la loro riga, col loro minuto, e
     * resta. Il ripristino riscrive tutto (0); l'arretrato dell'orologio si accoda a una partita che
     * puo' essere gia' cominciata, e rifare tutte le righe le metteva due volte nel registro e nel PDF.
     *
     * Alla riapertura le righe riprendono il minuto messo da parte ([minutiTenuti]). I tocchi arrivati in
     * blocco dall'orologio non l'hanno mai avuto e restano senza: col tempo di adesso risulterebbero tutti
     * segnati allo stesso minuto.
     */
    private suspend fun rebuildEventsAndUndo(da: Int = 0) {
        val minuti = if (da == 0) minutiTenuti() else emptyMap()
        val rosa =
            if (engine.log.drop(da).any { (it.event as? ScoringEvent.Point)?.playerId != null }) {
                playerDao.getAllPlayers().first()
            } else {
                emptyList()
            }
        val log = engine.log
        synchronized(matchEventLog) { matchEventLog.removeAll { (it.engineIndex ?: -1) >= da } }
        var stato = engine.rules.initial()
        log.forEachIndexed { indice, voce ->
            val dopo = engine.rules.apply(stato, voce.event)
            if (dopo == stato) return@forEachIndexed
            stato = dopo
            if (indice < da) return@forEachIndexed
            val squadra = voce.event.side
            val nomeSquadra = if (squadra == 1) team1Name.value else team2Name.value
            when (val evento = voce.event) {
                is ScoringEvent.Point -> {
                    val giocatore = evento.playerId?.let { id -> rosa.find { it.player.playerId == id } }
                    addMatchEvent(
                        voce = null,
                        team = squadra,
                        // Giocatore non piu' in rosa: resta attribuito (e annullabile con il suo
                        // decremento), ma si mostra il nome della squadra invece di niente.
                        player = giocatore?.player?.playerName ?: nomeSquadra,
                        ruoli = giocatore?.roles?.map { it.name },
                        type = MatchEventType.SCORE,
                        engineIndex = indice,
                        playerId = evento.playerId,
                        pubblica = false,
                        minuto = minuti[indice].orEmpty(),
                    )
                }

                is ScoringEvent.Correction -> {
                    addMatchEvent(
                        voce(R.string.log_score_correction, nomeNelRegistro(squadra)),
                        team = squadra,
                        engineIndex = indice,
                        pubblica = false,
                        minuto = minuti[indice].orEmpty(),
                    )
                }

                is ScoringEvent.ServeChoice -> {
                    addMatchEvent(
                        voce(R.string.log_serve_choice, nomeDiChiServe(stato)),
                        team = squadra,
                        type = MatchEventType.SERVE,
                        engineIndex = indice,
                        pubblica = false,
                        minuto = minuti[indice].orEmpty(),
                    )
                }
            }
        }
        // Una sola pubblicazione a righe finite: una per riga rifaceva ogni volta registroAGame e
        // MatchNarrative.of sull'intero registro, O(n^2) sul main thread in una partita lunga.
        pubblicaRegistro()
        aggiornaAnnullamento()
    }

    /**
     * Riallinea il motore a un punteggio ASSOLUTO arrivato dall'orologio.
     *
     * Finche' il protocollo non e' versionato, l'orologio manda la coppia di interi e non gli
     * eventi che l'hanno prodotta. Per uno sport a contatore semplice la ricostruzione e' esatta:
     * un punteggio N-M *e'* N punti a un lato e M all'altro. Senza questo, motore e schermo
     * divergerebbero e il primo tocco locale farebbe saltare il punteggio all'indietro.
     */
    private fun seedEngineFromAbsolute(
        team1: Int,
        team2: Int,
    ) {
        val eventi =
            List(team1.coerceAtLeast(0)) { ScoringEvent.Point(side = 1) } +
                List(team2.coerceAtLeast(0)) { ScoringEvent.Point(side = 2) }
        engine.restore(eventi)
        // Dal main (ricevitore e ripristino): value, perche' un postValue in ritardo scavalcherebbe
        // le cifre scritte subito dopo con value.
        _scoreDisplay.value = sportRules.display(engine.state)
        aggiornaAnnullamento()
    }

    fun addScore(teamId: Int) {
        if (rimandataDalRipristino { addScore(teamId) }) return
        val prima = engine.state
        engine.apply(ScoringEvent.Point(side = teamId), matchClock.relative(System.currentTimeMillis()))

        // Stessa guardia che subtractScore aveva gia': gli effetti collaterali scattano solo se
        // e' successo qualcosa. A partita finita il tocco non cambia il punteggio, e senza questa
        // riga apriva comunque il dialogo del marcatore e scriveva un gol nel registro a schermo:
        // il tabellone diceva una cosa e la cronaca un'altra. Il confronto e' sullo stato intero
        // e non sul punteggio di testata, perche' negli sport a set cambiano anche game e servizio.
        if (engine.state == prima) return

        publishEngineState()

        triggerHapticFeedback()

        // Il gol si registra e basta. Il dialogo del marcatore si apriva QUI, subito, nel
        // momento di massima attenzione: hai appena visto segnare e stai guardando il campo, e
        // l'app ti chiede di scegliere un nome da un elenco. Chi non sceglieva in fretta perdeva
        // l'azione successiva. Ora si attribuisce quando si vuole, toccando la riga nel registro.
        addPointRow(teamId, engine.log.lastIndex)
    }

    /**
     * Una partita segnata dal solo orologio, consegnata quando il telefono e' tornato.
     *
     * Le voci portano l'orario in cui il tocco E' STATO DATO, e vengono ripiegate nel motore a
     * quegli orari: una partita giocata alle 18 e consegnata alle 20 resta una partita delle 18,
     * quindi durata, serie e tempi esportati restano quelli veri.
     *
     * SI APPLICA SOLO SULLA PARTITA SU CUI L'OROLOGIO HA CALCOLATO: la stessa partita ([uuidPartita]) e
     * un registro che INIZIA con quello che il polso vedeva ([base]: l'impronta dei primi n eventi).
     * Prima era "solo a registro vuoto", e una partita cominciata col telefono -- il caso per cui il
     * calcolo offline esiste -- veniva sempre rifiutata (L5); poi "registro identico", e i tocchi dal
     * vivo arrivati prima dell'arretrato lo facevano rifiutare. Con il prefisso l'arretrato va in
     * coda DOPO di loro; un'altra partita, o un registro riscritto, e' un'altra cosa, e fondere due
     * registri sarebbe una scelta arbitraria fatta al posto dell'utente: non si applica e lo si dice
     * all'orologio con un NACK definitivo, che l'arretrato non lo rimandi in silenzio alla partita dopo.
     *
     * Si risponde SEMPRE: ack se applicato, o gia' applicato (stesso [batchId] per nodo: l'ack si era
     * perso e il polso ha rinviato), NACK altrimenti. [batchId] vale 0 da un orologio non aggiornato,
     * e allora niente idempotenza ne' id nello stato.
     */
    private fun applyWatchBatch(
        batch: String,
        seq: Long,
        batchId: Long = 0L,
        base: String? = null,
        nodo: String? = null,
        uuidPartita: String? = null,
        sportId: String? = null,
    ) {
        if (batch.isBlank() || seq <= 0L) return
        // Gia' dentro: l'ack si e' perso e il polso ha rinviato lo stesso blocco. Riapplicarlo
        // raddoppierebbe i punti, rifiutarlo lo lascerebbe fermo con le voci gia' contate.
        if (batchId > 0L && batchId == ultimoBatchApplicato(nodo)) {
            rispondiAlBatch(WearConstants.MSG_BATCH_ACK, seq, batchId)
            return
        }
        // La base e' (a) l'identita' della partita e (b) il prefisso del registro su cui il polso ha
        // calcolato: se la partita e' la stessa e il mio registro INIZIA con quel prefisso, l'arretrato
        // si accoda, anche dopo tocchi dal vivo arrivati prima di lui. Un'altra partita, o un registro
        // riscritto (un annulla sul telefono), e' un rifiuto definitivo con un NACK, perche' il polso
        // non la rimandi in silenzio alla partita dopo (L5). Senza base (orologio non aggiornato)
        // vale la regola di prima: solo a registro vuoto. Senza uuid nel batch (partita non ancora
        // cominciata, o orologio che non lo manda) l'identita' non si controlla.
        val baseCoincide =
            if (base != null) {
                stessaPartita(uuidPartita, base) && MatchLogCodec.iniziaCon(engine.log, base)
            } else {
                engine.log.isEmpty()
            }
        if (!baseCoincide) {
            setWatchNotice(WatchNotice.Rejected)
            rispondiAlBatch(WearConstants.MSG_BATCH_NACK, seq, batchId, WearConstants.NACK_REJECTED)
            return
        }

        // Le voci applicabili si leggono PRIMA di cambiare qualunque cosa: un cambio sport fatto per
        // un blocco che poi non applica niente lasciava il telefono sullo sport nuovo (L5).
        val voci =
            batch.split(WearConstants.BATCH_SEPARATOR).mapNotNull { voce ->
                val campi = voce.split(WearConstants.BATCH_FIELD_SEPARATOR)
                val side = campi.getOrNull(1)?.toIntOrNull()
                val quando = campi.getOrNull(2)?.toLongOrNull()
                val tipo = campi[0]
                val noto = tipo in setOf(WearConstants.INTENT_UNDO, WearConstants.INTENT_CORRECTION, WearConstants.INTENT_POINT)
                if (!noto || side == null || quando == null || (side != 1 && side != 2)) null else Triple(tipo, side, quando)
            }
        if (voci.isEmpty()) {
            // Niente di applicabile: una risposta anche cosi', o l'orologio resterebbe ad aspettare
            // per sempre (L5). Definitivo: lo stesso blocco non diventera' applicabile da solo.
            rispondiAlBatch(WearConstants.MSG_BATCH_NACK, seq, batchId, WearConstants.NACK_REJECTED)
            return
        }

        // Lo sport su cui il polso ha calcolato: i punti di un padel letti col regolamento del calcio sono
        // gol, e il polso ricalcola la coda con le regole dello sport che vede. A registro vuoto il telefono
        // passa a quello sport prima di applicare (lo stesso percorso del cambio sport dall'orologio); con una
        // partita in corso di un altro sport rifiuta. Assente da un orologio non aggiornato: regola di prima.
        if (!sportId.isNullOrBlank()) {
            val sport = SportRegistry.byId(sportId).id
            if (sport != _activeSport.value && !selectSport(sport)) {
                setWatchNotice(WatchNotice.Rejected)
                rispondiAlBatch(WearConstants.MSG_BATCH_NACK, seq, batchId, WearConstants.NACK_REJECTED)
                return
            }
        }

        // Il riepilogo dice quanti PUNTI sono entrati: annullamenti e correzioni nell'arretrato
        // cambiano il motore, ma non sono punti. E contano solo le voci che hanno cambiato il motore:
        // a partita finita i punti sono inerti, e dire «2 punti entrati» con l'ack sarebbe falso (L7).
        var punti = 0
        var cambiate = 0
        // Gli istanti come per i tocchi messi da parte: dopo una ripresa dal DB sono relativi all'inizio VERO
        // della partita, e un tempo non scende mai sotto l'ultimo evento del registro (L5).
        val registroDiPrima = engine.log
        voci.forEach { (tipo, side, quando) ->
            val prima = engine.log.size
            when (tipo) {
                WearConstants.INTENT_UNDO -> engine.undo()
                WearConstants.INTENT_CORRECTION -> engine.apply(ScoringEvent.Correction(side = side), tempoDiPartita(quando))
                else -> engine.apply(ScoringEvent.Point(side = side), tempoDiPartita(quando))
            }
            if (engine.log.size != prima) {
                cambiate++
                if (tipo == WearConstants.INTENT_POINT) punti++
            }
        }
        // Rifiutato solo se portava punti e non ne e' entrato nessuno: quei punti sono persi e il polso
        // deve dirlo. Annullamenti o correzioni senza effetto non perdono niente, e l'ack li chiude.
        if (cambiate == 0 && voci.any { it.first == WearConstants.INTENT_POINT }) {
            setWatchNotice(WatchNotice.Rejected)
            rispondiAlBatch(WearConstants.MSG_BATCH_NACK, seq, batchId, WearConstants.NACK_REJECTED)
            return
        }

        // L'id si registra PRIMA di pubblicare: lo stato v2 lo porta, e un ack perso non lascia
        // l'orologio senza modo di sapere che le voci sono entrate.
        registraBatchApplicato(nodo, batchId)
        // publishEngineState scrive gia' la riga viva: una seconda persistLiveMatch qui creava a
        // ogni consegna una seconda riga attiva.
        publishEngineState()
        // Righe e annullamento come dopo un ripristino: e' lo stesso caso, un registro arrivato
        // gia' scritto. Senza, il punteggio era giusto ma il registro vuoto, e il '-' dell'orologio
        // (che qui arriva come annullamento) non trovava niente da togliere.
        val uguali =
            registroDiPrima.zip(engine.log).takeWhile { (vecchio, nuovo) -> vecchio == nuovo }.size
        // Un annullamento dato al polso puo' togliere un gol che sul telefono aveva gia' il marcatore.
        val golTolti = registroDiPrima.drop(uguali).mapNotNull { (it.event as? ScoringEvent.Point)?.playerId }
        viewModelScope.launch {
            golTolti.forEach { playerDao.decrementGoals(it) }
            rebuildEventsAndUndo(da = uguali)
        }
        // Senza punti (solo annullamenti o correzioni) non c'e' niente da riassumere, ma l'arretrato
        // e' entrato: un Rejected di prima non descrive piu' la partita, quindi si esce dallo stato.
        if (punti > 0) {
            setWatchNotice(WatchNotice.Applied(punti))
        } else if (_watchNotice.value is WatchNotice.Rejected) {
            setWatchNotice(null)
        }

        // La conferma parte SOLO ora: e' il ViewModel ad averlo applicato, e solo lui puo' dirlo.
        rispondiAlBatch(WearConstants.MSG_BATCH_ACK, seq, batchId)
    }

    /**
     * Il batch riguarda la partita che il telefono ha adesso? Tre casi:
     * - [uuidPartita] assente (null): orologio che non manda l'identita', non si controlla;
     * - presente e non vuoto: deve essere quello del telefono;
     * - presente ma VUOTO: il polso non ha mai visto l'uuid della partita. Con una [base] vuota ("0",
     *   partita avviata dal polso) e' il caso normale, e il prefisso vuoto vale per qualunque registro.
     *   Con una base di n > 0 eventi, invece, l'impronta ignora orario e marcatore e una base corta
     *   ("1:h") coincide con qualunque partita che cominci con gli stessi lati: se il telefono ha una
     *   partita identificata non si puo' dire che sia quella del polso, e si rifiuta.
     */
    private fun stessaPartita(
        uuidPartita: String?,
        base: String,
    ): Boolean =
        when {
            uuidPartita == null -> true
            uuidPartita.isNotEmpty() -> uuidPartita == matchUuid
            else -> base == "0" || matchUuid == null
        }

    /**
     * Ack o NACK a un arretrato. Il NACK sta su un path a parte (vedi [WearConstants.MSG_BATCH_NACK]);
     * l'id viaggia solo se c'e', e un orologio non aggiornato legge la sola sequenza.
     */
    private fun rispondiAlBatch(
        path: String,
        seq: Long,
        batchId: Long,
        motivo: String? = null,
    ) {
        viewModelScope.launch {
            connectionManager.sendMessage(
                path,
                DataMap()
                    .apply {
                        putLong(WearConstants.KEY_SEQ, seq)
                        if (batchId > 0L) putLong(WearConstants.KEY_BATCH_ID, batchId)
                        if (motivo != null) putString(WearConstants.KEY_BATCH_NACK_REASON, motivo)
                    }.toByteArray(),
            )
        }
    }

    // L'ultimo arretrato applicato, per nodo, su disco: sopravvive alla morte del processo, e un ack
    // perso non riapplica niente nemmeno dopo un riavvio dell'app. In piu' l'ultimo di tutti, che
    // viaggia nello stato v2.
    private fun ultimoBatchApplicato(nodo: String?): Long =
        if (nodo == null) 0L else sharedPreferences.getLong("$PREF_BATCH_APPLICATO$nodo", 0L)

    private fun registraBatchApplicato(
        nodo: String?,
        batchId: Long,
    ) {
        if (batchId <= 0L) return
        sharedPreferences.edit {
            if (nodo != null) putLong("$PREF_BATCH_APPLICATO$nodo", batchId)
            putLong(PREF_BATCH_APPLICATO_ULTIMO, batchId)
        }
    }

    /**
     * I tocchi dell'orologio che il servizio ha messo da parte perche' qui non c'era nessuno (L5).
     * Passano dal ricevitore, come se fossero arrivati ora: durante un ripristino aspettano la fine,
     * nell'ordine in cui sono arrivati. Dopo la registrazione del ricevitore: quelli che arrivano da
     * qui in poi li prende lui, e il servizio non ne mette piu' da parte.
     */
    private fun applicaIntentiInAttesa() {
        IntentiInAttesa(getApplication()).prendiTutte().forEach { voce ->
            broadcastReceiver.onReceive(
                getApplication(),
                Intent(SimplifiedDataLayerListenerService.ACTION_SCORE_INTENT)
                    .putExtra(WearConstants.KEY_SIDE, voce.side)
                    .putExtra(WearConstants.KEY_INTENT_KIND, voce.kind)
                    .putExtra(WearConstants.KEY_AT_MILLIS, voce.atMillis),
            )
        }
    }

    /**
     * Applica un punto arrivato come INTENZIONE dall'orologio.
     *
     * Non riusa [addScore] di proposito. [addScore] apre il dialogo del marcatore, che e' una
     * domanda rivolta a chi ha il TELEFONO in mano; l'intenzione invece la genera chi guarda
     * l'orologio, spesso con il telefono in tasca o su una panchina. Quel dialogo resterebbe
     * aperto a bloccare la schermata e finirebbe per attribuire il punto a una scelta fatta minuti
     * dopo, o alla persona sbagliata. Il punto viene quindi registrato senza marcatore, come fa
     * [addScore]: l'attribuzione ha il suo canale, MSG_SCORER_SELECTED, che l'orologio manda
     * quando l'utente sceglie li', e che AGGIORNA questa riga invece di crearne un'altra.
     *
     * Nemmeno la vibrazione viene riprodotta: e' la conferma tattile di un tocco locale, e chi ha
     * toccato sta guardando l'orologio.
     */
    private fun addRemotePoint(
        side: Int,
        atMillis: Long? = null,
    ) {
        val prima = engine.state
        engine.apply(ScoringEvent.Point(side = side), tempoDiPartita(atMillis))
        publishEngineState()

        // La riga nasce SEMPRE, qualunque sia la rosa. Prima la si saltava quando si aspettava
        // la scelta del marcatore, ma telefono e orologio decidevano con rose diverse se la
        // scelta sarebbe arrivata: con le squadre vuote e l'archivio pieno nascevano due righe
        // per un punto, e con NESSUNO scelto al polso il punto restava senza riga. Una riga
        // sola, legata al punto dal suo indice, non dipende da cosa decide l'orologio.
        // A partita finita il tocco non entra nel motore: senza la guardia la riga puntava
        // all'evento precedente.
        if (engine.state == prima) return
        addPointRow(side, engine.log.lastIndex)
    }

    /** L'epoch di chi ha generato l'evento; in sua assenza, adesso. */
    private fun tempoDiPartita(atEpoch: Long?): Long {
        val ripresa = ripresaAlle
        val inizio = matchStartedAt
        if (atEpoch != null && ripresa != null && inizio != null && atEpoch < ripresa) {
            // Un tocco dato mentre l'app era chiusa (messo da parte dal servizio): il suo istante e'
            // relativo all'inizio VERO della partita, non all'orologio spostato dal ripristino. Mai prima
            // dell'ultimo evento del registro, che e' gia' dentro. Poi l'orologio riparte da qui, o un
            // tocco dal vivo subito dopo tornerebbe indietro rispetto a questi.
            val tempo = (atEpoch - inizio).coerceAtLeast(engine.log.lastOrNull()?.atMillis ?: 0L)
            matchClock.resume(tempo, System.currentTimeMillis())
            return tempo
        }
        return matchClock.relative(atEpoch ?: System.currentTimeMillis())
    }

    fun subtractScore(
        teamId: Int,
        atMillis: Long? = null,
    ) {
        if (rimandataDalRipristino { subtractScore(teamId, atMillis) }) return
        val prima = engine.state.headline()
        engine.apply(ScoringEvent.Correction(side = teamId), tempoDiPartita(atMillis))
        val dopo = engine.state.headline()

        // Come prima: gli effetti collaterali scattano solo se il punteggio e' davvero cambiato.
        // A zero la correzione e' un'operazione nulla, e resta tale.
        if (dopo != prima) {
            publishEngineState()
            triggerHapticFeedback()
            // Anche la correzione porta il suo indice: e' un evento del motore come un punto, e
            // annullarla deve togliere questa riga e non quella di un gol.
            addMatchEvent(voce(R.string.log_score_correction, nomeNelRegistro(teamId)), team = teamId, engineIndex = engine.log.lastIndex)
        }
    }

    /**
     * Chi serve, scelto a inizio set o arrivato dal polso: il lato che serve adesso e, per ciascuna
     * coppia, chi serve al suo prossimo turno (1 il primo giocatore, 2 il secondo).
     *
     * Entra nel registro come un punto, quindi ANNULLA la toglie e il ripristino la rifa'. Una scelta
     * che dice cio' che la rotazione dice gia', o valori fuori range, non cambiano niente e non
     * lasciano righe: e' il motore a deciderlo.
     */
    fun scegliChiServe(
        lato: Int,
        slot1: Int,
        slot2: Int,
        atMillis: Long? = null,
    ) {
        if (rimandataDalRipristino { scegliChiServe(lato, slot1, slot2, atMillis) }) return
        val prima = engine.state
        engine.apply(ScoringEvent.ServeChoice(side = lato, slot1 = slot1, slot2 = slot2), tempoDiPartita(atMillis))
        if (engine.state == prima) return
        publishEngineState()
        addMatchEvent(
            voce(R.string.log_serve_choice, nomeDiChiServe(engine.state)),
            team = lato,
            type = MatchEventType.SERVE,
            engineIndex = engine.log.lastIndex,
        )
    }

    /**
     * La correzione a partita in corso: "adesso serve il giocatore [slot] del lato [lato]". La
     * rotazione riparte da li', i punti gia' giocati restano a chi li aveva serviti. Chi serve per
     * l'altra coppia lo decide il motore ([RacketScore.serveCorrection]).
     */
    fun correggiChiServe(
        lato: Int,
        slot: Int,
    ) {
        val stato = engine.state as? RacketScore ?: return
        val scelta = stato.serveCorrection(side = lato, slot = slot)
        scegliChiServe(scelta.side, scelta.slot1, scelta.slot2)
    }

    /**
     * Chi serve per la coppia [lato] al suo prossimo turno, 1 o 2: per la coppia che serve e' il
     * turno in corso. Null fuori dagli sport a racchetta. E' la spunta delle scelte di chi serve.
     */
    fun prossimoAServire(lato: Int): Int? {
        val stato = engine.state as? RacketScore ?: return null
        return stato.nextSlot(lato)
    }

    /**
     * Il nome di chi serve nello stato [stato], per il registro: il giocatore quando l'ordine di
     * servizio lo dice, altrimenti la squadra.
     */
    private fun nomeDiChiServe(stato: ScoreState): String {
        val racchetta = stato as? RacketScore ?: return ""
        val id = sportRules.config.serveOrder.getOrNull(racchetta.servingOrderIndex)
        val giocatore =
            id?.let { cercato ->
                (_team1Players.value.orEmpty() + _team2Players.value.orEmpty()).find { it.player.playerId == cercato }
            }
        return giocatore?.player?.playerName ?: nomeNelRegistro(racchetta.servingTeam + 1)
    }

    /**
     * La riga del registro a schermo per un punto appena entrato nel motore, senza marcatore.
     *
     * Sincrona, e senza pila accanto: l'annullamento la ritrova dal suo [engineIndex], e il
     * marcatore la aggiorna con [attributeScorer]. Prima la creava addScorer dentro una coroutine,
     * che per un marcatore scelto al polso creava una SECONDA riga invece di aggiornare questa.
     */
    private fun addPointRow(
        team: Int,
        engineIndex: Int,
    ) {
        val teamName = if (team == 1) team1Name.value else team2Name.value
        addMatchEvent(
            voce = null,
            team = team,
            player = teamName,
            type = MatchEventType.SCORE,
            engineIndex = engineIndex,
        )
    }

    /**
     * Attribuisce il marcatore scelto sull'orologio.
     *
     * Il punto a cui va e' l'ULTIMO del lato indicato ancora senza marcatore, cercato all'indietro
     * nel registro del motore. Prima era l'ultimo evento del motore al momento dell'arrivo: se nel
     * frattempo sul telefono si era segnato per l'altra squadra, il marcatore finiva su quel
     * punto, e il suo restava senza. La riga non si crea: esiste gia', l'ha creata
     * [addRemotePoint], e la si aggiorna come fa l'attribuzione dal registro.
     *
     * Un giocatore che il telefono non conosce non si puo' attribuire: il punto resta com'e',
     * attribuibile dal registro. Prima nasceva una seconda riga col solo nome, e con lei un
     * secondo annullamento per lo stesso punto.
     */
    fun attributeRemoteScorer(
        team: Int,
        playerName: String,
        playerId: Int? = null,
    ) {
        val roster = _allPlayers.value
        // L'id vince sul nome: due omonimi erano indistinguibili e il nome e' modificabile.
        // La ricerca per nome resta come ripiego, perche' un orologio non aggiornato manda
        // ancora soltanto quello.
        val match =
            playerId?.let { id -> roster?.find { it.player.playerId == id } }
                ?: roster?.find { it.player.playerName == playerName }
        if (match == null) {
            Log.w("MainViewModel", "Marcatore dall'orologio sconosciuto al telefono")
            return
        }
        val indice =
            engine.log.indexOfLast { voce ->
                val punto = voce.event as? ScoringEvent.Point
                punto != null && punto.side == team && punto.playerId == null
            }
        if (indice < 0) return
        attributeScorer(indice, match)
    }

    /**
     * Attribuisce un marcatore a un gol gia' registrato, scelto dal registro della partita.
     *
     * E' il sostituto del dialogo che si apriva da solo dopo ogni gol. La differenza non e' dove
     * si tocca: e' QUANDO. Prima l'app interrompeva nel momento in cui si stava guardando il
     * campo; ora la domanda aspetta, e a farla e' l'utente quando gli va.
     *
     * Il gol si conta solo se il motore ha davvero attribuito: il dialogo resta aperto quanto si
     * vuole, e nel frattempo un annullamento dall'orologio puo' aver tolto quel punto. Prima il
     * giocatore prendeva +1 anche per un punto che non c'era piu'.
     *
     * Restituisce se l'attribuzione e' avvenuta: chi la annuncia a schermo lo fa solo con true.
     */
    fun attributeScorer(
        engineIndex: Int,
        playerWithRoles: PlayerWithRoles,
    ): Boolean {
        if (!engine.attribute(engineIndex, playerWithRoles.player.playerId)) return false
        persistLiveMatch()
        viewModelScope.launch { playerDao.incrementGoals(playerWithRoles.player.playerId) }

        val ruoli = playerWithRoles.roles.map { it.name }
        synchronized(matchEventLog) {
            val i = matchEventLog.indexOfFirst { it.engineIndex == engineIndex }
            if (i >= 0) {
                matchEventLog[i] =
                    matchEventLog[i].copy(
                        player = playerWithRoles.player.playerName,
                        playerRole = scriviIRuoli(ruoli),
                        ruoli = ruoli,
                        playerId = playerWithRoles.player.playerId,
                    )
                pubblicaRegistro()
            }
        }
        return true
    }

    /**
     * Annulla l'ultimo evento EFFICACE del motore, e ricava tutto il resto da quello.
     *
     * Il marcatore da decrementare e' quello scritto nel punto che si toglie, e la riga da
     * togliere e' quella con il suo indice. Nel calcio l'ultimo evento puo' essere una correzione
     * '-': allora si toglie la sua riga, e nessun giocatore perde un gol. Prima la pila parallela
     * non conteneva le correzioni, e l'annullamento toglieva dal motore la correzione ma dal
     * registro e dalle statistiche un gol vero.
     *
     * Gli eventi senza effetto in coda si saltano: i registri scritti dalle versioni precedenti li
     * contengono ancora, non hanno una riga, e toglierli non si vede.
     *
     * Restituisce l'evento tolto, cosi' la striscia puo' dire COSA e' stato annullato («ANNULLATO:
     * PUNTO ROSSI»). Null se non ha tolto niente: non c'era niente da annullare, ha trovato solo
     * eventi inerti o il tocco e' stato rimandato dal ripristino.
     *
     * Durante il ripristino il tocco si rimanda, a meno che [rimandabile] sia falso: allora si scarta.
     * Il telefono scarta, perche' rifarlo dopo toglierebbe un punto che chi tocca non ha visto, senza
     * poterlo dire nella striscia; l'orologio e il "-" rimandano come sempre.
     */
    fun annullaUltimaAzione(rimandabile: Boolean = true): ScoringEvent? {
        if (ripristinoInCorso && !rimandabile) return null
        // Rimandato non vuol dire tolto: il tocco verra' rifatto a fine ripristino.
        if (rimandataDalRipristino { annullaUltimaAzione() }) return null
        if (!engine.canUndo()) return null
        var tolto: Pair<Int, ScoringEvent>? = null
        while (tolto == null && engine.canUndo()) {
            val indice = engine.log.lastIndex
            val evento = engine.log[indice].event
            val prima = engine.state
            // Rifacendo il fold, non sottraendo a mano. Per il calcio il risultato e' identico;
            // per uno sport a set e' l'unico modo corretto di riattraversare all'indietro un
            // confine di game.
            engine.undo()
            if (engine.state != prima) tolto = indice to evento
        }
        publishEngineState()
        val (indice, evento) = tolto ?: return null

        // Decremento atomico: non dipende dal fatto che _allPlayers contenga gia' il giocatore
        // ne' che la sua copia sia aggiornata.
        (evento as? ScoringEvent.Point)?.playerId?.let { id ->
            viewModelScope.launch { playerDao.decrementGoals(id) }
        }

        synchronized(matchEventLog) {
            val riga = matchEventLog.indexOfFirst { it.engineIndex == indice }
            if (riga != -1) {
                matchEventLog.removeAt(riga)
                pubblicaRegistro()
            }
        }

        val cosa =
            when {
                evento is ScoringEvent.Correction -> R.string.log_undo_correction
                evento is ScoringEvent.ServeChoice -> R.string.log_undo_serve
                sportRules.capabilities.attributesScorer -> R.string.log_undo_goal
                else -> R.string.log_undo_point
            }
        addMatchEvent(voce(cosa), team = evento.side)
        return evento
    }

    /** Che cosa toglierebbe adesso [annullaUltimaAzione], per dirlo prima di chiedere conferma. */
    fun prossimaDaAnnullare(): ScoringEvent? = engine.lastEffective()

    /** Vero solo se ha tolto davvero un evento (vedi [annullaUltimaAzione]). */
    fun undoLastGoal(): Boolean = annullaUltimaAzione() != null

    // --- Match Timer Management ---
    fun startStopMatchTimer() {
        android.util.Log.d("MainViewModel", "startStopMatchTimer called, service bound: $isServiceBound")
        if (!isServiceBound) {
            android.util.Log.e("MainViewModel", "Timer service NOT bound! Cannot start timer.")
            return
        }
        matchTimerService?.let {
            if (it.isMatchTimerRunning.value) {
                it.pauseTimer()
            } else {
                it.startTimer()
            }
        }
    }

    fun resetMatchTimer(fromRemote: Boolean = false) {
        if (fromRemote && isServiceBound) {
            matchTimerService?.resetTimer(fromRemote = true)
        } else {
            matchTimerService?.resetTimer()
        }
    }

    // --- Keeper Timer Management ---
    fun setKeeperTimer(
        seconds: Long,
        registra: Boolean = true,
    ) {
        keeperTimerDuration = seconds * 1000
        matchTimerService?.cambiaLaDurataDelPortiere(keeperTimerDuration)
        val inCorso = seconds > 0 && matchTimerService?.isKeeperTimerRunning?.value == true
        // Il conto in corso finisce com'era partito, sui due schermi: la durata nuova vale dal prossimo.
        if (!inCorso) _keeperTimerValue.value = keeperTimerDuration
        _keeperAttivo.value = seconds > 0
        // Scaduto resta scaduto, qui e al polso: cambiare la durata non vuol dire aver cambiato il portiere.
        // Spento: il conto in corso si ferma, non resta a girare dietro a uno slot nascosto.
        if (seconds <= 0 && isServiceBound) {
            _isKeeperTimerExpired.value = false
            matchTimerService?.resetKeeperTimer()
        }
        // Solo dove il portiere c'e': nel padel il registro diceva "Keeper timer set to 30 seconds".
        if (registra && sportRules.capabilities.hasAuxCountdown) {
            addMatchEvent(
                if (seconds >
                    0
                ) {
                    voce(R.string.log_keeper_set, TimeUtils.formatTime(seconds * 1000L))
                } else {
                    voce(R.string.log_keeper_off)
                },
            )
        }
        // Sync default duration to Wear
        sendKeeperTimerUpdate(inCorso, if (inCorso) matchTimerService?.keeperTimerValue?.value else keeperTimerDuration)
        // La durata e' anche nello stato v2, per il menu del polso.
        sendStateV2()
    }

    fun startKeeperTimer(fromRemote: Boolean = false) {
        if (!isServiceBound || keeperTimerDuration <= 0) return
        _isKeeperTimerExpired.value = false
        matchTimerService?.startKeeperTimer(keeperTimerDuration, fromRemote)
        addMatchEvent(voce(R.string.log_keeper_started, TimeUtils.formatTime(keeperTimerDuration)))
    }

    /**
     * Il tocco sullo slot del portiere sul telefono. Parte sempre dalla durata piena, qualunque
     * cosa dica la copia del conto qui: da fermo, scaduto, in corso (il cambio e' avvenuto) o fermo
     * a meta' (pausa dall'orologio) il service azzera e riavvia in un'operazione sola
     * ([MatchTimerService.restartKeeperTimer]). La copia nel ViewModel la possono sovrascrivere
     * [setKeeperTimer] e l'orologio, e dedurre da lei se azzerare lasciava il residuo nel service.
     * Nel registro resta solo «Keeper timer started», senza una riga di azzeramento che nessuno
     * ha chiesto.
     */
    fun toccaIlPortiere() {
        if (!isServiceBound || keeperTimerDuration <= 0) return
        _isKeeperTimerExpired.value = false
        matchTimerService?.restartKeeperTimer(keeperTimerDuration)
        addMatchEvent(voce(R.string.log_keeper_started, TimeUtils.formatTime(keeperTimerDuration)))
    }

    fun pauseKeeperTimer(fromRemote: Boolean = false) {
        if (!isServiceBound) return
        matchTimerService?.pauseKeeperTimer(fromRemote)
    }

    fun resetKeeperTimer(fromRemote: Boolean = false) {
        if (!isServiceBound) return
        _isKeeperTimerExpired.value = false
        matchTimerService?.resetKeeperTimer(fromRemote)
        addMatchEvent(voce(R.string.log_keeper_reset))
    }

    // --- Match Events ---

    /** Le righe informative del registro, nella lingua in uso come le altre (prima erano in inglese). */
    private fun testo(
        @StringRes id: Int,
        vararg argomenti: Any,
    ): String = LocaleHelper.wrapForService(getApplication()).getString(id, *argomenti)

    private fun voce(
        @StringRes id: Int,
        vararg argomenti: Any,
    ) = VoceDelRegistro(id, argomenti.toList())

    private fun scrivi(voce: VoceDelRegistro): String = testo(voce.testo, *voce.argomenti.toTypedArray())

    private fun scriviIRuoli(ruoli: List<String>): String {
        val contesto = LocaleHelper.wrapForService(getApplication())
        return ruoli.joinToString(", ") { RoleUtils.nome(contesto, it) }
    }

    /** Un nome predefinito gia' scritto ("Team 1") nella lingua in uso; un nome scelto resta com'e'. */
    private fun nellaLinguaInUso(nome: String): String =
        when (nome.takeIf(EtichettaSquadra::predefinito)?.filter(Char::isDigit)) {
            "1" -> testo(R.string.label_team_1)
            "2" -> testo(R.string.label_team_2)
            else -> nome
        }

    /**
     * Un punto senza marcatore e una correzione dicono la squadra col nome di adesso, come la striscia e come le righe
     * rifatte dal ripristino ([rebuildEventsAndUndo]): se no lo stesso gol cambiava nome alla riapertura.
     */
    private fun colNomeDiAdesso(riga: MatchEvent): MatchEvent {
        val squadra = riga.team ?: return riga
        return when {
            riga.type == MatchEventType.SCORE && riga.playerId == null -> {
                riga.copy(player = nomeNelRegistro(squadra))
            }

            riga.voce?.testo == R.string.log_score_correction -> {
                val voce = voce(R.string.log_score_correction, nomeNelRegistro(squadra))
                riga.copy(voce = voce, event = scrivi(voce))
            }

            else -> {
                riga
            }
        }
    }

    /** La riga [riga] riscritta nella lingua in uso, coi nomi di allora. */
    private fun nellaLinguaInUso(riga: MatchEvent): MatchEvent {
        val voce = riga.voce?.let { v -> v.copy(argomenti = v.argomenti.map { if (it is String) nellaLinguaInUso(it) else it }) }
        return riga.copy(
            event = voce?.let(::scrivi) ?: riga.event,
            voce = voce,
            player = riga.player?.let { if (riga.playerId == null) nellaLinguaInUso(it) else it },
            playerRole = riga.ruoli?.let(::scriviIRuoli),
        )
    }

    /** Il nome della squadra nel registro: il predefinito ("Team 1") nella lingua in uso. */
    private fun nomeNelRegistro(squadra: Int): String =
        (if (squadra == 1) team1Name.value else team2Name.value)
            ?: testo(if (squadra == 1) R.string.label_team_1 else R.string.label_team_2)

    /**
     * La squadra in cui entra un giocatore: il nome scelto o "Squadra 1", mai le sigle. Il nome mostrato e' gia'
     * fatto con chi e' appena entrato, e la riga diceva «Marco entra in MAR».
     */
    private fun nomeSenzaSigle(squadra: Int): String =
        if (squadra == 1) {
            EtichettaSquadra.mostrato(_team1Name.value, testo(R.string.label_team_1))
        } else {
            EtichettaSquadra.mostrato(_team2Name.value, testo(R.string.label_team_2))
        }

    /** [voce] null e' un punto: la frase la scrive la schermata, da marcatore e squadra. */
    private fun addMatchEvent(
        voce: VoceDelRegistro?,
        team: Int? = null,
        player: String? = null,
        ruoli: List<String>? = null,
        type: MatchEventType = MatchEventType.INFO,
        engineIndex: Int? = null,
        playerId: Int? = null,
        pubblica: Boolean = true,
        minuto: String? = null,
    ) {
        // Il minuto viene dai millisecondi, non da una Date: vedi TimeUtils.matchMinute. Senza
        // cronometro (padel, tennis), o col cronometro mai partito, un minuto sarebbe sempre 1' e non direbbe niente.
        val tempo = matchTimerValue.value ?: 0L
        val partito = tempo > 0L || isMatchTimerRunning.value == true
        val timestamp =
            minuto ?: if (partito && sportRules.capabilities.clock != ClockMode.NONE) {
                TimeUtils.matchMinute(tempo)
            } else {
                ""
            }

        synchronized(matchEventLog) {
            // in testa: ordine cronologico inverso
            matchEventLog.add(
                0,
                MatchEvent(
                    timestamp = timestamp,
                    event = voce?.let(::scrivi) ?: "Goal",
                    team = team,
                    player = player,
                    playerRole = ruoli?.let(::scriviIRuoli),
                    type = type,
                    engineIndex = engineIndex,
                    playerId = playerId,
                    voce = voce,
                    ruoli = ruoli,
                ),
            )
            if (pubblica) pubblicaRegistro()
        }
    }

    // --- Diretta (D-2) ---

    /** Lo stato della diretta per il foglio. Con la funzione spenta e' sempre "spenta", senza aprire niente. */
    val direttaStato: StateFlow<DirettaStato> by lazy {
        if (padelElite.isEnabled) padelElite.diretta.stato else MutableStateFlow(DirettaStato())
    }

    /** "Trasmetti in diretta" c'e': funzione accesa, accesso, gruppo scelto con ruolo owner o admin, sport padel. */
    fun direttaDisponibile(): Boolean = padelElite.puoTrasmettere(_activeSport.value.orEmpty())

    /** Come sta la chiusura finale della diretta appena chiusa (lavoro in coda): per la riga del foglio. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val direttaChiusura: StateFlow<ChiusuraFase> by lazy {
        if (!padelElite.isEnabled) {
            MutableStateFlow(ChiusuraFase.NESSUNA)
        } else {
            direttaStato
                .map { if (it.fase == DirettaFase.CHIUSA) it.matchId else null }
                .distinctUntilChanged()
                .flatMapLatest { id ->
                    if (id == null) {
                        flowOf(ChiusuraFase.NESSUNA)
                    } else {
                        // Finche' la chiusura aspetta la richiesta in volo il lavoro non c'e' ancora, ma "chiusa" sarebbe una bugia.
                        combine(padelElite.diretta.chiusureInVolo, padelElite.chiusuraDellaDiretta(id)) { inVolo, fase ->
                            if (id in inVolo && fase == ChiusuraFase.NESSUNA) ChiusuraFase.IN_CORSO else fase
                        }
                    }
                }.stateIn(viewModelScope, SharingStarted.Eagerly, ChiusuraFase.NESSUNA)
        }
    }

    /** Il servizio in primo piano della diretta: la riga del foglio dice quando manca (avvio negato, tetto delle 6 ore). */
    val direttaServizio: StateFlow<DirettaServizioFase> by lazy {
        if (padelElite.isEnabled) padelElite.direttaServizio.fase else MutableStateFlow(DirettaServizioFase.SPENTO)
    }

    /** C'e' una diretta accesa (anche in attesa): serve a «Interrompi diretta» della notifica, che senza non ha niente da chiedere. */
    fun direttaAccesa(): Boolean = padelElite.isEnabled && padelElite.diretta.acceso

    /** Una riga viva senza identificativo (partita cominciata con una versione vecchia) non si puo' trasmettere: non e' "chiusa". */
    fun partitaSenzaIdentificativo(): Boolean = matchUuid == null && currentMatchId != null

    /**
     * Accende la diretta, prima o durante la partita. L'identificativo della partita nasce QUI se manca
     * (di norma nasce col primo punto): e' lo stesso che la riga viva, l'invio e la chiusura useranno.
     * False se non si puo' (non disponibile, gia' accesa, gia' chiusa per questa partita).
     */
    fun accendiLaDiretta(): Boolean {
        if (!direttaDisponibile()) return false
        val gruppo = padelElite.account.selectedGroup() ?: return false
        if (matchUuid == null) {
            // Una riga viva senza identificativo (di una versione vecchia) non si puo' trasmettere: l'id nuovo non
            // finirebbe sulla riga e la chiusura non troverebbe la partita.
            if (currentMatchId != null) return false
            matchUuid = UUID.randomUUID().toString()
        }
        val foto = fotoDellaDiretta() ?: return false
        return padelElite.diretta.accendi(gruppo.first, gruppo.second, foto)
    }

    /** Spegne la diretta a mano: si chiude senza risultato e per questa partita non si riapre. */
    fun spegniLaDiretta() {
        if (!padelElite.isEnabled) return
        padelElite.diretta.spegni()
        dimenticaLIdSeLaPartitaNonE()
    }

    /**
     * Accesa e spenta prima del primo punto: la diretta con quell'id e' chiusa sul server per sempre, e la partita
     * (che non ha riga ne' punti) non ha motivo di tenerlo. Si azzera, cosi' la prossima accensione ha un id nuovo.
     */
    private fun dimenticaLIdSeLaPartitaNonE() {
        if (engine.log.isEmpty() && currentMatchId == null) {
            matchUuid = null
            matchStartedAt = null
        }
    }

    /** Il file parziale si rifa' da qui: una foto immutabile del registro, delle rose e dell'origine. Null senza identificativo. */
    private fun fotoDellaDiretta(): DirettaFoto? {
        val id = matchUuid ?: return null
        val rosa =
            _team1Players.value.orEmpty().map { MatchPlayer(it.player.playerId, it.player.playerName, 1) } +
                _team2Players.value.orEmpty().map { MatchPlayer(it.player.playerId, it.player.playerName, 2) }
        // L'inizio e' quello gia' fissato, o quello dell'orologio della partita (il primo punto); prima, ignoto.
        val inizio = matchStartedAt ?: matchClock.startEpoch
        return DirettaFoto(id, sportRules, engine.log, rosa, ExportOrigin(id, inizio, ZoneId.systemDefault(), BuildConfig.VERSION_NAME))
    }

    /** Il registro o le rose sono cambiati: la diretta accesa pubblica l'ultimo stato (conflazione e ritmo sono suoi). */
    private fun aggiornaLaDiretta() {
        if (!padelElite.isEnabled) return
        val diretta = padelElite.diretta
        if (engine.log.isNotEmpty()) diretta.dimenticaLaChiusa()
        if (!diretta.acceso) return
        fotoDellaDiretta()?.let(diretta::cambiata)
    }

    /** La partita finisce (con risultato) o viene scartata/cambia sport (senza): la diretta si chiude. */
    private fun chiudiLaDiretta(conRisultato: Boolean) {
        if (padelElite.isEnabled) padelElite.diretta.chiudi(conRisultato)
    }

    // --- End Match ---
    fun endMatch(): Boolean {
        // Partita non iniziata: registro del motore vuoto e cronometro a zero, lo stesso criterio
        // di selectSport e discardMatch. NON i punteggi di testata: nel padel e nel tennis sono i
        // set vinti, 0-0 fino alla fine del primo set (nel padel a set unico, fino alla fine
        // della partita), e senza orologio il cronometro resta a zero. Con quella guardia una
        // partita interrotta sul 5-3 non si poteva salvare, e l'END MATCH dall'orologio spariva.
        if (engine.log.isEmpty() && matchTimerValue.value == 0L) {
            return false // Match not started, do not save
        }
        // La guardia sopra si legge subito, ma il motore si svuota solo dentro la fila: due
        // chiusure nello stesso tick (END MATCH sul telefono e end_match dal polso, o end_match e
        // MATCH_STATE=false) la passavano entrambe, e la seconda inseriva una partita 0-0 con le
        // presenze contate due volte. Il flag e' sincrono: la seconda trova la chiusura gia' presa
        // e dice si', perche' la partita si sta salvando davvero (lo snackbar del telefono).
        if (chiusuraInCorso) return true
        tornaASetUnicoSeNonSiEContinuato()
        chiusuraInCorso = true

        // I nomi e i colori del tabellone di adesso, prima che la serata proponga la coppia successiva:
        // sono quelli che lo storico e la Cronaca devono dire per questa partita.
        val squadre = squadreDaSalvare()

        // Finita e salvata: la diretta si chiude COL FILE FINALE, che il lavoro in coda rifa' dal database (con il
        // vincitore) appena la riga e' scritta. Da qui in poi nessuna pubblicazione per questa partita.
        chiudiLaDiretta(conRisultato = true)

        // Letto adesso: la partita nuova azzera il cronometro.
        val cronometro =
            matchTimerValue.value?.takeIf { it > 0L && sportRules.capabilities.clock != ClockMode.NONE }

        // La serata si chiude subito e non dentro la fila: chi salva puo' aprire la Serata un attimo dopo, e
        // deve trovarci gia' la partita giocata e la successiva proposta.
        chiudiLaPartitaDellaSerata(
            _team1Players.value.orEmpty().map { it.player.playerId },
            _team2Players.value.orEmpty().map { it.player.playerId },
        )

        // In fila con le scritture della riga viva: END MATCH subito dopo il primo punto trovava
        // l'insert ancora sospeso e currentMatchId null, e closeMatch inseriva una seconda riga.
        inFilaSullaRigaViva {
            try {
                if (isServiceBound) {
                    matchTimerService?.stopTimer()
                }

                val uno = team1Score.value ?: 0
                val due = team2Score.value ?: 0
                val log = MatchLogCodec.encode(engine.log)
                val adesso = System.currentTimeMillis()

                // Se una riga viva esiste gia' la si CHIUDE, invece di inserirne una seconda: la
                // partita e' la stessa, e duplicarla falserebbe presenze e statistiche. Chiusura,
                // presenze e formazioni vanno in una sola transazione: se il processo muore a meta',
                // non resta una partita nello storico senza giocatori.
                val team1Roster = team1Players.value ?: emptyList()
                val team2Roster = team2Players.value ?: emptyList()
                matchDao.closeMatch(
                    Match(
                        matchId = currentMatchId?.toInt() ?: 0,
                        team1Id = 1, // Default team 1 ID
                        team2Id = 2, // Default team 2 ID
                        team1Score = uno,
                        team2Score = due,
                        timestamp = adesso,
                        sportId = sportRules.id,
                        eventLog = log,
                        // Contano solo se la riga viva non c'era e si inserisce: chiudendo una riga
                        // viva, finalizeMatch non tocca i valori scritti al primo punto.
                        serveOrder = Match.encodeServeOrder(sportRules.config.serveOrder),
                        startedAt = matchStartedAt,
                        matchUuid = matchUuid,
                        deuceRule = Match.encodeDeuceRule(sportRules),
                        setFormat = Match.encodeSetFormat(sportRules),
                        elapsedMillis = cronometro,
                    ),
                    // Solo gli id: le presenze si incrementano nel database. Le copie dei giocatori
                    // tenute nelle rose sono ferme a quando sono state aggiunte, e riscriverle con
                    // un @Update di riga intera riportava indietro i gol segnati in questa partita.
                    team1PlayerIds = team1Roster.map { it.player.playerId },
                    team2PlayerIds = team2Roster.map { it.player.playerId },
                    squadre = squadre,
                )
                currentMatchId = null

                addMatchEvent(voce(R.string.log_match_ended, team1Score.value ?: 0, team2Score.value ?: 0))

                sendMatchStateUpdate(false)
                startNewMatch()
                sendResetUpdate()
            } finally {
                chiusuraInCorso = false
            }
        }
        return true
    }

    /**
     * Le due squadre come le scrive lo storico: il nome segnale ("TEAM 1" senza un nome scelto, che a
     * schermo diventa il predefinito della lingua) e il colore del tabellone.
     */
    private fun squadreDaSalvare(): Pair<Team, Team> =
        Team(
            name = nomeSegnale(_team1Name, _team1Players, _team2Players),
            color = _team1Color.value ?: ContextCompat.getColor(getApplication(), R.color.team_side_1),
            logoUri = null,
        ) to
            Team(
                name = nomeSegnale(_team2Name, _team2Players, _team1Players),
                color = _team2Color.value ?: ContextCompat.getColor(getApplication(), R.color.team_side_2),
                logoUri = null,
            )

    // --- Haptic Feedback ---
    private fun triggerHapticFeedback() {
        val effect = VibrationEffect.createWaveform(HapticFeedbackManager.PATTERN_TICK, -1)
        vibrator?.vibrate(effect)
    }

// --- Data Synchronization with Wear OS ---
    private fun sendTeamNamesUpdate() {
        viewModelScope.launch {
            val data =
                mapOf(
                    WearConstants.KEY_TEAM1_NAME to nomeSegnale(_team1Name, _team1Players, _team2Players),
                    WearConstants.KEY_TEAM2_NAME to nomeSegnale(_team2Name, _team2Players, _team1Players),
                )
            connectionManager.sendData(
                path = WearConstants.PATH_TEAM_NAMES,
                data = data,
            )
        }
    }

    private fun sendKeeperTimerUpdate(
        isRunning: Boolean,
        millis: Long? = null,
    ) {
        viewModelScope.launch {
            val data =
                mapOf(
                    WearConstants.KEY_KEEPER_MILLIS to
                        (millis ?: (_keeperTimerValue.value ?: 0L)),
                    WearConstants.KEY_KEEPER_RUNNING to isRunning,
                    // A parte dal valore, che in pausa e' il residuo: l'orologio non lo scambia
                    // piu' per la durata.
                    WearConstants.KEY_KEEPER_DURATION to keeperTimerDuration,
                )
            connectionManager.sendData(
                path = WearConstants.PATH_KEEPER_TIMER,
                data = data,
            )
        }
    }

    private fun sendMatchStateUpdate(isActive: Boolean) {
        viewModelScope.launch {
            val data =
                mapOf(
                    WearConstants.KEY_MATCH_ACTIVE to isActive,
                )
            connectionManager.sendData(
                path = WearConstants.PATH_MATCH_STATE,
                data = data,
                // La chiusura e' urgente: per uno 0-0 giocato a tempo e' l'unica conferma che il polso
                // aspetta, e un DataItem non urgente puo' arrivare dopo i suoi 10 secondi di CHIUSURA...
                urgent = !isActive,
            )
        }
    }

    private fun sendTeamColorUpdate(
        team: Int,
        color: Int,
    ) {
        viewModelScope.launch {
            val path =
                if (team ==
                    1
                ) {
                    WearConstants.PATH_TEAM1_COLOR
                } else {
                    WearConstants.PATH_TEAM2_COLOR
                }
            val data = mapOf(WearConstants.KEY_TEAM_COLOR to color)
            connectionManager.sendData(path = path, data = data)
        }
    }

    private fun sendResetUpdate() {
        updateScore(0, 0)
        sendTeamNamesUpdate()
        viewModelScope.launch {
            val data =
                mapOf(
                    WearConstants.KEY_TIMER_MILLIS to 0L,
                    WearConstants.KEY_TIMER_RUNNING to false,
                )
            connectionManager.sendData(
                path = WearConstants.PATH_TIMER_STATE,
                data = data,
            )
        }
    }

    private fun syncAllDataToWear() {
        viewModelScope.launch {
            Log.d("MainViewModel", "Syncing all data to Wear OS")
            // 1. Scores -- updateScore spedisce sia il v1 sia il v2: non aggiungere un secondo
            // invio qui, sarebbe un duplicato.
            updateScore(_team1Score.value ?: 0, _team2Score.value ?: 0)

            // 2. Names
            sendTeamNamesUpdate()

            // 3. Colors
            _team1Color.value?.let { sendTeamColorUpdate(1, it) }
            _team2Color.value?.let { sendTeamColorUpdate(2, it) }

            // 4. Match State
            sendMatchStateUpdate(true)

            // 5. Timer State (Manual construction to ensure current VM state is sent)
            val timerData =
                mapOf(
                    WearConstants.KEY_TIMER_MILLIS to (_matchTimerValue.value ?: 0L),
                    WearConstants.KEY_TIMER_RUNNING to (_isMatchTimerRunning.value ?: false),
                )
            connectionManager.sendData(
                path = WearConstants.PATH_TIMER_STATE,
                data = timerData,
            )

            // 6. Keeper Timer State
            sendKeeperTimerUpdate(_isKeeperTimerRunning.value ?: false, _keeperTimerValue.value)

            // 7. Player roster (so the watch can attribute scorers)
            _allPlayers.value?.let { sendPlayersUpdate(it) }

            // 8. Le coppie e la prossima partita della serata
            pubblicaCoppie()
        }
    }

    /**
     * Prepara l'export della partita corrente.
     *
     * La validazione la fa :core e ritorna un risultato TIPIZZATO invece di lanciare: cosi'
     * l'interfaccia puo' dire all'utente che cosa manca invece di limitarsi a rifiutare.
     */
    fun buildExport(): ExportResult {
        val uno = _team1Players.value.orEmpty()
        val due = _team2Players.value.orEmpty()
        val roster =
            uno.map { MatchPlayer(it.player.playerId, it.player.playerName, 1) } +
                due.map { MatchPlayer(it.player.playerId, it.player.playerName, 2) }
        // La versione la conosce solo :mobile; il fuso e' quello del telefono che ha giocato.
        val origine = ExportOrigin(matchUuid, matchStartedAt, ZoneId.systemDefault(), BuildConfig.VERSION_NAME)
        return MatchExporter.build(engine, roster, origine)
    }

    /**
     * I dati del riassunto. Il TESTO lo compone l'Activity, che e' l'unica a vedere le risorse:
     * cosi' il report e' traducibile senza duplicare il calcolo.
     */
    fun summarizeMatch(): MatchSummary =
        MatchSummarizer.summarize(
            engine = engine,
            players =
                _team1Players.value.orEmpty().map { MatchPlayer(it.player.playerId, it.player.playerName, 1) } +
                    _team2Players.value.orEmpty().map { MatchPlayer(it.player.playerId, it.player.playerName, 2) },
            // Il calcio non scrive i tempi nel log: la durata la sa solo il cronometro.
            elapsedMillis = _matchTimerValue.value?.takeIf { it > 0L },
        )

    /** Etichetta della partita per il nome del file. Il timestamp lo aggiunge chi scrive. */
    fun exportFileLabel(): String {
        val squadre = "${team1Name.value.orEmpty()}-vs-${team2Name.value.orEmpty()}"
        return "${sportRules.id}-$squadre"
    }

    fun shareMatchResults() {
        val data =
            MatchReportData(
                team1Name = nomeSegnale(_team1Name, _team1Players, _team2Players),
                team1Score = _team1Score.value ?: 0,
                team1Color = _team1Color.value,
                team1Players = _team1Players.value ?: emptyList(),
                team2Name = nomeSegnale(_team2Name, _team2Players, _team1Players),
                team2Score = _team2Score.value ?: 0,
                team2Color = _team2Color.value,
                team2Players = _team2Players.value ?: emptyList(),
                matchEvents = _matchEvents.value ?: emptyList(),
                sportId = sportRules.id,
                startedAt = matchStartedAt ?: matchClock.startEpoch,
                elapsedMillis = _matchTimerValue.value?.takeIf { it > 0L },
            )
        shareMatchReportData.postValue(data)
    }

    // In fondo alla classe: l'osservatore tocca il registro e l'orologio, che devono esistere gia'.
    // Tiene vivi i due nomi mostrati anche senza schermata, e a ogni cambio (un nome scelto, una
    // coppia composta) riscrive il registro del foglio e li manda all'orologio.
    private val alCambioDelNome =
        Observer<String> {
            synchronized(matchEventLog) { matchEventLog.replaceAll(::colNomeDiAdesso) }
            pubblicaRegistro()
            sendTeamNamesUpdate()
        }

    // Una rosa cambiata (una coppia composta, la serata a tabellone) o i nomi appena caricati: l'orologio
    // rivede chi gioca e la prossima partita.
    private val alCambioDelleCoppie = Observer<List<PlayerWithRoles>> { pubblicaCoppie() }

    init {
        team1Name.observeForever(alCambioDelNome)
        team2Name.observeForever(alCambioDelNome)
        _team1Players.observeForever(alCambioDelleCoppie)
        _team2Players.observeForever(alCambioDelleCoppie)
        _allPlayers.observeForever(alCambioDelleCoppie)
    }

    override fun onCleared() {
        team1Name.removeObserver(alCambioDelNome)
        team2Name.removeObserver(alCambioDelNome)
        _team1Players.removeObserver(alCambioDelleCoppie)
        _team2Players.removeObserver(alCambioDelleCoppie)
        _allPlayers.removeObserver(alCambioDelleCoppie)
        vibrator?.cancel()
        try {
            if (isServiceBound) {
                getApplication<Application>().unbindService(serviceConnection)
                isServiceBound = false
            }
            androidx.localbroadcastmanager.content.LocalBroadcastManager
                .getInstance(getApplication())
                .unregisterReceiver(broadcastReceiver)
            connectionManager.cleanup()
        } catch (e: Exception) {
            Log.e("MainViewModel", "Error during ViewModel cleanup", e)
        }
        super.onCleared()
    }
}
