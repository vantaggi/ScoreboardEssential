package it.vantaggi.scoreboardessential.wear

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.ambient.AmbientLifecycleObserver
import androidx.wear.widget.SwipeDismissFrameLayout
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import it.vantaggi.scoreboardessential.core.TabelloneInParole
import it.vantaggi.scoreboardessential.core.VersoDelFoglio
import it.vantaggi.scoreboardessential.core.siglaDiChiServe
import it.vantaggi.scoreboardessential.core.sigleDelleCoppie
import it.vantaggi.scoreboardessential.core.versoDelFoglio
import it.vantaggi.scoreboardessential.shared.cartelli.FoglioCheGira
import it.vantaggi.scoreboardessential.shared.communication.ConnectionState
import it.vantaggi.scoreboardessential.shared.communication.NodoLocale
import it.vantaggi.scoreboardessential.shared.communication.PresenzaAppTelefono
import it.vantaggi.scoreboardessential.shared.communication.WearConstants
import it.vantaggi.scoreboardessential.wear.databinding.ActivityMainBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import it.vantaggi.scoreboardessential.shared.R as SharedR

class MainActivity : ComponentActivity() {
    companion object {
        private const val TAG = "MainActivity"

        /** Ogni quanto si richiede il collegamento a partita in corso e schermo acceso. */
        internal const val INTERVALLO_VERIFICA_MS = 15_000L

        /** Lo stesso controllo quando ci sono punti da consegnare. */
        internal const val INTERVALLO_CON_LA_CODA_MS = 3_000L

        /**
         * Dopo il risveglio (onResume e uscita dall'ambient) i tocchi sui lati non contano: il primo
         * tocco serve quasi sempre a svegliare lo schermo, non a segnare.
         */
        internal const val GUARDIA_RISVEGLIO_MS = 500L

        /** Quanto si sposta il quadrante in ambient se lo schermo chiede la protezione anti burn-in. */
        private const val SPOSTAMENTO_BURN_IN_DP = 4

        /**
         * Di quanto puo' tremare l'ora di fine del portiere fra due tick (i secondi rimasti sono
         * interi): entro questo scarto resta quella gia' scritta, oltre (ripresa dopo una pausa,
         * conto ripartito) si ricalcola.
         */
        internal const val TOLLERANZA_FINE_PORTIERE_MS = 2_000L

        /**
         * Prima il v2: da li' in poi il ViewModel scarta da solo il punteggio v1. Poi la chiusura della
         * partita, che azzera i tempi: dopo il cronometro lo riporterebbe a 00:00. Il resto non ha ordine.
         */
        private val ORDINE_RILETTURA = listOf(WearConstants.PATH_STATE_V2, WearConstants.PATH_MATCH_STATE)

        /** I tempi li comandano tutti e due i lati: qui vale l'ultimo comando, chiunque l'abbia dato. */
        private val TEMPI = setOf(WearConstants.PATH_TIMER_STATE, WearConstants.PATH_KEEPER_TIMER)

        /**
         * I DataItem da rigiocare alla riapertura, in ordine. Quelli scritti dall'orologio stesso
         * (match_state) non sono notizie, e rigiocarli puo' azzerare il cronometro (L6). Fanno eccezione
         * i tempi: una pausa data dal polso e' piu' nuova dell'avvio scritto dal telefono, e rigiocare
         * solo quello faceva ripartire un conto fermo.
         */
        internal fun daRigiocare(
            items: List<DataItem>,
            eLocale: (String?) -> Boolean,
        ): List<DataItem> {
            val (tempi, altri) = items.partition { it.uri.path in TEMPI }
            val ultimi =
                tempi.groupBy { it.uri.path }.values.mapNotNull { stessi ->
                    stessi.maxByOrNull { DataMapItem.fromDataItem(it).dataMap.getLong(WearConstants.KEY_TIMESTAMP, 0L) }
                }
            return altri
                .filter { !eLocale(it.uri.host) }
                .sortedBy { ORDINE_RILETTURA.indexOf(it.uri.path).let { i -> if (i < 0) ORDINE_RILETTURA.size else i } } + ultimi
        }

        /**
         * Gli stati scritti dal telefono che il polso non ha mai visto: il Data Layer li ha portati fin qui, ma la
         * consegna al servizio e' andata persa (per esempio mentre l'app si aggiornava). Di norma nessuno.
         */
        internal fun statiMaiVisti(
            items: List<DataItem>,
            versioneVista: Long,
            eLocale: (String?) -> Boolean,
        ): List<DataItem> =
            daRigiocare(items.filter { it.uri.path == WearConstants.PATH_STATE_V2 }, eLocale)
                .filter { WearScoreState.versioneDelloStato(DataMapItem.fromDataItem(it).dataMap) > versioneVista }

        private const val PREFS_PARTITA_IN_CORSO = "wear_partita_in_corso"
        private const val CHIAVE_PERMESSO_CHIESTO = "permesso_notifiche_chiesto"
    }

    /**
     * L'orologio della guardia al risveglio, iniettabile come quello del ViewModel: il test sposta
     * il tempo invece di aspettarlo. Di default e' il tempo di sistema che non torna indietro.
     */
    internal var orologio: () -> Long = SystemClock::elapsedRealtime

    /** L'ora del muro, per l'ora di fine del portiere in ambient; i test la fissano. */
    internal var adesso: () -> Long = System::currentTimeMillis

    /** Quando finisce il conto del portiere che corre, fissato in ambient; null fuori. */
    private var finePortiere: Long? = null

    /** Fino a quando i tocchi sui lati sono ignorati in silenzio; 0 se nessuna guardia e' aperta. */
    private var guardiaFinoA = 0L

    /**
     * Fino a quando il punteggio cambia senza girare (0 se il giro e' ammesso). Si apre con la guardia e
     * anche in onStart, prima dei collector: i tocchi invece non c'entrano, e restano ammessi.
     */
    private var giroVietatoFinoA = 0L

    /** Il quadrante e' in ambient: polso abbassato, solo bianco e grigio su nero. */
    private var ambient = false
    private var ambientBurnIn = false
    private var ambientBitBassi = false
    private var passoBurnIn = 0

    /** Cronometro e portiere: in ambient il peso leggero di Inter, fuori quello del tema. */
    private val carattereLeggero: Typeface? by lazy { ResourcesCompat.getFont(this, SharedR.font.inter_regular) }
    private val carattereForte: Typeface? by lazy { ResourcesCompat.getFont(this, SharedR.font.inter_semibold) }

    private lateinit var binding: ActivityMainBinding

    /** Quello che le due cifre mostrano adesso e di quale sport: da qui si decide il verso del giro. */
    private var tabellone: TabelloneInParole? = null
    private var sportDelTabellone: String? = null

    /** Quanti fogli sono girati sulle due cifre dall'apertura: serve ai test. */
    internal val giriAvviati: Int get() = binding.team1Foglio.giriPartiti + binding.team2Foglio.giriPartiti

    /**
     * La scelta dello sport torna qui, e da qui parte la richiesta al telefono: il numero di
     * sequenza e' uno solo per nodo e vive nel ViewModel di questa schermata.
     */
    private val sceltaSport =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { esito ->
            val sportId = esito.data?.getStringExtra(SportSelectionActivity.EXTRA_CHOSEN)
            if (esito.resultCode == android.app.Activity.RESULT_OK && !sportId.isNullOrBlank()) {
                viewModel.requestSport(sportId)
            }
        }

    /**
     * Il menu partita torna qui con la scelta: lo sport apre la sua lista, la fine chiude la
     * partita. Con un risultato annullato (indietro o chiusura automatica) non si fa niente.
     */
    private val menu =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { esito ->
            if (esito.resultCode != android.app.Activity.RESULT_OK) return@registerForActivityResult
            when (esito.data?.getStringExtra(MenuActivity.EXTRA_AZIONE)) {
                MenuActivity.AZIONE_SPORT -> apriSceltaSport()
                MenuActivity.AZIONE_FINE -> chiudiSeAncoraPossibile()
                MenuActivity.AZIONE_SCARTA -> viewModel.scartaCoda()
                MenuActivity.AZIONE_PROSSIMA -> apriProssimaPartita()
                MenuActivity.AZIONE_REGOLA_40 -> apriSceltaRegola40()
                MenuActivity.AZIONE_SET -> apriSceltaDeiSet()
                MenuActivity.AZIONE_PORTIERE -> apriSceltaPortiere()
                MenuActivity.AZIONE_SERVIZIO -> apriSceltaDelServizio(correzione = true)
            }
        }

    /** La scelta di chi serve torna qui: la manda il ViewModel, che ha la sequenza. */
    private val sceltaDelServizio =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { esito ->
            if (esito.resultCode != android.app.Activity.RESULT_OK) return@registerForActivityResult
            when (val scelta = SceltaDelServizioActivity.esito(esito.data)) {
                is EsitoDelServizio.Scelta -> viewModel.scegliChiServe(scelta.lato, scelta.slot1, scelta.slot2)
                is EsitoDelServizio.Correzione -> viewModel.correggiChiServe(scelta.lato, scelta.slot)
                null -> Unit
            }
        }

    /** Gli sport con la racchetta: solo li' le sigle delle coppie stanno sopra le cifre ([disegnaLeCoppie]). */
    private var racchetta = false

    // Serve solo alla descrizione dei lati per TalkBack: cosa dice la riga in basso lo decide
    // StatoFiducia nel ViewModel, non questa schermata.
    private var annullamentoGlobale = false

    /** Chi serve, come l'ultimo stato l'ha detto: serve alla descrizione dei lati (0 = nessuno). */
    private var serveLato = 0
    private var serveGiocatore = 0
    private val viewModel: WearViewModel by viewModels()

    private var stateRestored = false

    private val broadcastReceiver =
        object : android.content.BroadcastReceiver() {
            override fun onReceive(
                context: android.content.Context,
                intent: android.content.Intent,
            ) {
                when (intent.action) {
                    WearDataLayerService.ACTION_STATE_V2_UPDATE -> {
                        val payload = intent.getByteArrayExtra(WearDataLayerService.EXTRA_V2_PAYLOAD) ?: return
                        viewModel.applyStateV2(
                            WearScoreState.fromDataMap(DataMap.fromByteArray(payload)),
                            dalVivo = intent.getBooleanExtra(WearDataLayerService.EXTRA_V2_DAL_VIVO, true),
                        )
                    }

                    WearDataLayerService.ACTION_BATCH_ACK -> {
                        viewModel.onBatchAck(
                            intent.getLongExtra(WearConstants.KEY_SEQ, 0L),
                            intent.getLongExtra(WearConstants.KEY_BATCH_ID, 0L),
                        )
                    }

                    WearDataLayerService.ACTION_BATCH_NACK -> {
                        viewModel.onBatchNack(
                            intent.getLongExtra(WearConstants.KEY_BATCH_ID, 0L),
                            intent.getStringExtra(WearConstants.KEY_BATCH_NACK_REASON) ?: WearConstants.NACK_RETRY,
                        )
                    }

                    WearDataLayerService.ACTION_INTENT_CUSTODIA -> {
                        viewModel.onCustodia(intent.getLongExtra(WearConstants.KEY_SEQ, 0L))
                    }

                    WearDataLayerService.ACTION_PAIRS_UPDATE -> {
                        val payload = intent.getByteArrayExtra(WearDataLayerService.EXTRA_PAIRS_PAYLOAD) ?: return
                        viewModel.applicaCoppie(CoppieDalTelefono.fromDataMap(DataMap.fromByteArray(payload)))
                    }

                    WearDataLayerService.ACTION_SCORE_UPDATE -> {
                        val team1 = intent.getIntExtra(WearDataLayerService.EXTRA_TEAM1_SCORE, 0)
                        val team2 = intent.getIntExtra(WearDataLayerService.EXTRA_TEAM2_SCORE, 0)
                        viewModel.updateScoresFromMobile(team1, team2)
                    }

                    WearDataLayerService.ACTION_TEAM_NAMES_UPDATE -> {
                        val team1Name =
                            intent.getStringExtra(WearDataLayerService.EXTRA_TEAM1_NAME) ?: getString(R.string.cd_team_fallback, 1)
                        val team2Name =
                            intent.getStringExtra(WearDataLayerService.EXTRA_TEAM2_NAME) ?: getString(R.string.cd_team_fallback, 2)
                        viewModel.setTeamNames(team1Name, team2Name)
                    }

                    WearDataLayerService.ACTION_TEAM_COLOR_UPDATE -> {
                        val teamId = intent.getIntExtra(WearDataLayerService.EXTRA_TEAM_ID, 0)
                        val color = intent.getIntExtra(WearDataLayerService.EXTRA_COLOR, 0)
                        if (teamId > 0) {
                            viewModel.setTeamColor(teamId, color)
                        }
                    }

                    WearDataLayerService.ACTION_TIMER_UPDATE -> {
                        val millis = intent.getLongExtra(WearDataLayerService.EXTRA_TIMER_MILLIS, 0L)
                        val isRunning = intent.getBooleanExtra(WearDataLayerService.EXTRA_TIMER_RUNNING, false)
                        viewModel.syncMatchTimer(millis, isRunning)
                    }

                    WearDataLayerService.ACTION_KEEPER_TIMER_UPDATE -> {
                        val millis = intent.getLongExtra(WearDataLayerService.EXTRA_KEEPER_MILLIS, 0L)
                        val isRunning = intent.getBooleanExtra(WearDataLayerService.EXTRA_KEEPER_RUNNING, false)
                        val durata = intent.getLongExtra(WearDataLayerService.EXTRA_KEEPER_DURATION, 0L)
                        viewModel.applyKeeperFromPhone(millis, isRunning, durata)
                    }

                    WearDataLayerService.ACTION_MATCH_STATE_UPDATE -> {
                        val isActive = intent.getBooleanExtra(WearDataLayerService.EXTRA_MATCH_ACTIVE, true)
                        if (!isActive) {
                            viewModel.partitaChiusaDalTelefono()
                        }
                    }

                    WearDataLayerService.ACTION_PLAYERS_UPDATE -> {
                        val raw = intent.getStringExtra(WearDataLayerService.EXTRA_PLAYERS)
                        viewModel.setAllPlayers(
                            it.vantaggi.scoreboardessential.shared.PlayerData
                                .decodeList(raw),
                        )
                    }
                }
            }
        }

    /**
     * Il permesso di mostrare notifiche (da Wear OS 4 e' a runtime): senza, la partita in corso non
     * mette nessuna icona sul quadrante. Il sistema non ripete la domanda dopo due rifiuti, e noi la
     * facciamo una volta sola in ogni caso ([chiediPermessoNotificheUnaVolta]).
     */
    private val permessoNotifiche =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Falso nei test che non vogliono la finestra del permesso fra le attivita' avviate. */
    internal var chiediPermessoNotifiche = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MovimentoRidotto.applica(this, theme)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.addCallback(
            object : SwipeDismissFrameLayout.Callback() {
                override fun onDismissed(layout: SwipeDismissFrameLayout) = finish()
            },
        )
        binding.team1Stripe.mostraLaBarra(1, coloreDelLato(1))
        binding.team2Stripe.mostraLaBarra(2, coloreDelLato(2))
        // Sul quadrato l'anello del portiere segue la cornice invece di restare un cerchio (W3b).
        if (!resources.configuration.isScreenRound) {
            binding.keeperProgressBar.progressDrawable = AnelloQuadrato(this)
        }

        setupClickListeners()
        describeSides()
        viewModel.refreshPendingCount()
        observeViewModel()
        osservaPartitaInCorso()

        osservaAmbient()

        val filter =
            android.content.IntentFilter().apply {
                addAction(WearDataLayerService.ACTION_STATE_V2_UPDATE)
                addAction(WearDataLayerService.ACTION_BATCH_ACK)
                addAction(WearDataLayerService.ACTION_BATCH_NACK)
                addAction(WearDataLayerService.ACTION_INTENT_CUSTODIA)
                addAction(WearDataLayerService.ACTION_SCORE_UPDATE)
                addAction(WearDataLayerService.ACTION_TEAM_NAMES_UPDATE)
                addAction(WearDataLayerService.ACTION_TEAM_COLOR_UPDATE)
                addAction(WearDataLayerService.ACTION_TIMER_UPDATE)
                addAction(WearDataLayerService.ACTION_KEEPER_TIMER_UPDATE)
                addAction(WearDataLayerService.ACTION_MATCH_STATE_UPDATE)
                addAction(WearDataLayerService.ACTION_PLAYERS_UPDATE)
                addAction(WearDataLayerService.ACTION_PAIRS_UPDATE)
            }
        androidx.localbroadcastmanager.content.LocalBroadcastManager
            .getInstance(this)
            .registerReceiver(broadcastReceiver, filter)
    }

    /**
     * Abbassando il polso il quadrante resta in ambient invece di cedere il posto a quello di
     * sistema: il punteggio c'e' quando si rialza il braccio. Lo schermo sempre acceso no (DESIGN.md,
     * Decisioni prese, Orologio 2): con l'always-on spento nel sistema l'ambient non costa niente.
     *
     * L'observer parla con la libreria condivisa com.google.android.wearable, che l'orologio ha e
     * che il manifest richiede (uses-library required): sull'orologio la creazione non fallisce.
     * Sulla JVM dei test quella classe non esiste e l'observer lancia NoClassDefFoundError subito:
     * li' l'ambient resta spento e i test lo pilotano da applyAmbient, che e' la stessa funzione
     * che i callback chiamano.
     */
    private fun osservaAmbient() {
        try {
            lifecycle.addObserver(
                AmbientLifecycleObserver(
                    this,
                    object : AmbientLifecycleObserver.AmbientLifecycleCallback {
                        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) =
                            applyAmbient(true, ambientDetails.burnInProtectionRequired, ambientDetails.deviceHasLowBitAmbient)

                        override fun onUpdateAmbient() = aggiornaAmbient()

                        override fun onExitAmbient() = applyAmbient(false)
                    },
                ),
            )
        } catch (e: NoClassDefFoundError) {
            Log.w(TAG, "Libreria wearable assente: niente ambient", e)
        }
    }

    /**
     * La guardia del risveglio si apre PRIMA che i collector, che ripartono con lo schermo, ridisegnino
     * lo stato: un punteggio arrivato mentre l'orologio dormiva compare di colpo e non gira.
     */
    override fun onStart() {
        giroVietatoFinoA = orologio() + GUARDIA_RISVEGLIO_MS
        super.onStart()
    }

    /** A schermo spento niente si muove: il foglio in volo si chiude sulla cifra nuova, che c'e' gia'. */
    override fun onStop() {
        fermaIFogli()
        super.onStop()
    }

    private fun fermaIFogli() {
        binding.team1Foglio.ferma()
        binding.team2Foglio.ferma()
    }

    override fun onResume() {
        super.onResume()
        apriGuardia()
        restoreStateFromDataItems()
        // Al risveglio la riga di stato deve dire com'e' il collegamento ADESSO, non com'era
        // all'avvio.
        viewModel.refreshConnection()
        aggiornaAppTelefono()
        sincronizzaPartitaInCorso()
    }

    /**
     * Mentre la partita e' in corso il quadrante di sistema mostra l'icona che riporta qui
     * ([PartitaInCorsoServizio]). Si osserva fuori da repeatOnLifecycle: la fine della partita deve
     * togliere l'icona anche se lo schermo e' spento; l'inizio la mette solo a schermo acceso, e se
     * arriva a schermo spento la rimette onResume.
     */
    private fun osservaPartitaInCorso() {
        lifecycleScope.launch {
            combine(
                viewModel.scoreState,
                viewModel.pendingCount,
                viewModel.cronometroPartito,
                viewModel.keeperTimer,
            ) { _, _, _, _ -> viewModel.partitaInCorso }
                .distinctUntilChanged()
                .collect { sincronizzaPartitaInCorso() }
        }
    }

    internal fun sincronizzaPartitaInCorso() {
        val attiva = viewModel.partitaInCorso
        val visibile = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        // A partita ferma, di solito alla prima apertura: chiesto al primo punto copriva il tabellone.
        if (!attiva && visibile) chiediPermessoNotificheUnaVolta()
        PartitaInCorsoServizio.imposta(this, attiva, visibile)
        // In partita uno strisciare per sbaglio non deve chiudere il tabellone (scelta di Cioti): si esce
        // col tasto. Fuori partita lo swipe chiude, come in ogni app dell'orologio.
        binding.root.isSwipeable = !attiva
        tieniLoSchermoAcceso(attiva && PreferenzeDelPolso(this).schermoAcceso)
    }

    /**
     * "Schermo acceso" del menu: finche' la partita e' in corso lo schermo non si spegne e non
     * entra in ambient, quindi il tabellone resta dov'e' anche oltre il massimo di "Mostra ultima
     * app" del sistema (2 minuti sul Galaxy Watch). Costa batteria, per questo e' spento di default.
     * Si toglie con la fine della partita e con l'interruttore spento; non vale in ambient, dove
     * il flag non e' mai arrivato.
     */
    internal fun tieniLoSchermoAcceso(acceso: Boolean) {
        if (acceso) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun chiediPermessoNotificheUnaVolta() {
        if (!chiediPermessoNotifiche || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences(PREFS_PARTITA_IN_CORSO, Context.MODE_PRIVATE)
        if (prefs.getBoolean(CHIAVE_PERMESSO_CHIESTO, false)) return
        prefs.edit().putBoolean(CHIAVE_PERMESSO_CHIESTO, true).apply()
        permessoNotifiche.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /**
     * Il Data Layer consegna un DataItem solo quando CAMBIA: tutto cio' che e' arrivato mentre
     * questa schermata non esisteva e' stato trasmesso a nessuno, perche' il service lo ha
     * ritrasmesso in broadcast senza che ci fosse un ricevitore. E' il difetto per cui aprendo
     * l'orologio a meta' partita si vedeva 0-0.
     *
     * Sta qui e non nel ViewModel perche' e' un fatto del ciclo di vita della schermata: il
     * ViewModel sopravvive e non viene ricreato al risveglio, quindi un blocco init non basterebbe.
     *
     * Una volta sola per istanza: da quel momento il service consegna gli aggiornamenti vivi, e
     * rigiocare un DataItem vecchio riporterebbe il cronometro indietro all'ultimo valore scritto
     * dal telefono invece di lasciarlo correre.
     *
     * Quali e in che ordine lo dice [daRigiocare].
     */
    private fun restoreStateFromDataItems() {
        if (stateRestored) {
            recuperaLoStatoPerso()
            return
        }
        stateRestored = true
        // Prima l'id del nodo locale, poi i DataItem: se il Data Layer non lo da', si rigioca tutto
        // come prima.
        NodoLocale.leggi(this) { rilettura() }
    }

    /**
     * Una consegna persa non si ripete da sola: il punteggio restava fermo finche' il telefono non segnava ancora.
     * Lo stato pero' e' gia' sull'orologio, e rileggerlo non accende la radio. Solo il punteggio, e solo se piu'
     * nuovo dell'ultimo visto: i tempi rigiocati tornerebbero indietro.
     */
    private fun recuperaLoStatoPerso() {
        Wearable
            .getDataClient(this)
            .dataItems
            .addOnSuccessListener { buffer ->
                try {
                    statiMaiVisti(buffer.toList(), LastKnownMatch(this).versioneStato, NodoLocale::eLocale)
                        .forEach { WearDataLayerService.dispatchDataItem(this, it, dalVivo = false) }
                } finally {
                    buffer.release()
                }
            }.addOnFailureListener { e ->
                Log.w(TAG, "Rilettura dello stato fallita", e)
            }
    }

    private fun rilettura() {
        Wearable
            .getDataClient(this)
            .dataItems
            .addOnSuccessListener { buffer ->
                try {
                    daRigiocare(buffer.toList(), NodoLocale::eLocale)
                        // Rilettura, non un momento in cui il telefono ha parlato: l'ora dell'ultimo
                        // dato vivo non si tocca.
                        .forEach { WearDataLayerService.dispatchDataItem(this, it, dalVivo = false) }
                } finally {
                    buffer.release()
                }
            }.addOnFailureListener { e ->
                Log.w(TAG, "Rilettura dei DataItem al risveglio fallita", e)
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Chiusa da chi gioca: l'icona sul quadrante non ha piu' niente da riaprire. Distrutta dal
        // sistema invece (isFinishing falso) l'icona resta, ed e' proprio lei che la riporta.
        if (isFinishing) PartitaInCorsoServizio.imposta(this, attiva = false, visibile = false)
        androidx.localbroadcastmanager.content.LocalBroadcastManager
            .getInstance(this)
            .unregisterReceiver(broadcastReceiver)
    }

    private fun setupClickListeners() {
        // Un tocco aggiunge, un tocco lungo toglie -- su TUTTO il lato.
        //
        // Prima la meta' alta del lato aggiungeva e la meta' bassa toglieva, senza che niente sullo
        // schermo mostrasse quella divisione: due FrameLayout vuoti, nessuna linea, nessuna
        // etichetta. Un gesto che toglie punti non puo' stare nascosto meta' schermo: chi teneva
        // premuto per sbaglio un po' piu' in basso vedeva sparire un punto e non sapeva perche'.
        // Ora la divisione non esiste piu', e cosa fa il tocco lungo lo dice gestureHint.
        // Il tick lo suona il ViewModel (WearHaptics), non performHapticFeedback.
        //
        // Nei 500ms dopo il risveglio i due lati non rispondono, ne' al tocco ne' al tocco lungo:
        // un punto segnato per svegliare lo schermo sarebbe un punto falso (vedi guardiaAttiva).
        binding.team1Container.setOnClickListener { if (!guardiaAttiva()) viewModel.incrementScore(1) }
        binding.team2Container.setOnClickListener { if (!guardiaAttiva()) viewModel.incrementScore(2) }

        binding.team1Container.setOnLongClickListener {
            if (!guardiaAttiva()) viewModel.decrementScore(1)
            true
        }

        binding.team2Container.setOnLongClickListener {
            if (!guardiaAttiva()) viewModel.decrementScore(2)
            true
        }

        // Timer controls: i bersagli sono viste a parte, separate dai testi della fascia A.
        binding.touchTimer.setOnClickListener {
            // Senza cronometro quella fascia mostra i game del set: non e' un comando.
            if (viewModel.scoreState.value?.hasClock != false) {
                viewModel.toggleTimer()
            }
        }
        // Il tempo nella descrizione si legge quando TalkBack la chiede, non a ogni tick: un
        // cronometro che cambia la descrizione ogni secondo verrebbe riletto di continuo.
        binding.touchTimer.accessibilityDelegate =
            object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfo,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    descrizioneContesto()?.let { info.contentDescription = it }
                }
            }

        binding.touchKeeper.setOnClickListener {
            viewModel.toggleKeeperTimer()
        }

        // Lo stesso bersaglio vale tre cose: CHI? per 8s dopo un gol confermato, SERVE? per 8s a
        // inizio set, altrimenti il menu. Nessuno sport ha tutte e due le offerte.
        binding.btnMenu.chiSiVede = listOf(binding.menuGlyph, binding.chiCapsule)
        binding.btnMenu.setOnClickListener {
            when {
                viewModel.finestraChi.value != null -> apriMarcatore()
                viewModel.offertaServizio.value -> apriSceltaDelServizio(correzione = false)
                else -> apriMenu()
            }
        }
    }

    /**
     * Mentre CHI? o SERVE? e' offerto la capsula prende il posto della riga di stato (bozza W2a di
     * Cioti) e il bersaglio cambia descrizione, cosi' TalkBack dice che cosa fa il tocco; il glifo del
     * menu resta. Quando l'offerta finisce torna la riga. In ambient la capsula non c'e' e la riga
     * parla delle anomalie, quindi resta in vista.
     */
    private fun renderCapsula() {
        val chi = viewModel.finestraChi.value != null
        val servizio = !chi && viewModel.offertaServizio.value
        val offerta = chi || servizio
        binding.chiCapsule.text = getString(if (servizio) R.string.wear_serve_short else R.string.wear_who_short)
        binding.chiCapsule.visibility = if (offerta) View.VISIBLE else View.GONE
        binding.gestureHint.visibility = if (offerta && !ambient) View.INVISIBLE else View.VISIBLE
        binding.menuGlyph.visibility = View.VISIBLE
        binding.btnMenu.contentDescription =
            getString(
                when {
                    chi -> R.string.wear_who_scored
                    servizio -> R.string.wear_serve_choose
                    else -> R.string.cd_menu
                },
            )
        sovrapponiAmbient()
    }

    /**
     * La scelta di chi serve a tutto schermo: da SERVE? (la scelta di inizio set) o dal menu (la
     * correzione). Le proposte sono quelle del registro del telefono; i nomi delle coppie quelli del
     * quadrante, le rose quelle che il telefono manda per il menu.
     */
    private fun apriSceltaDelServizio(correzione: Boolean) {
        val stato = viewModel.scoreState.value ?: return
        if (!correzione) viewModel.chiudiOffertaServizio()
        if (stato.servingSide != 1 && stato.servingSide != 2) return
        val coppie = viewModel.coppie.value
        val input =
            InputDelServizio(
                nomi = listOf(teamName(viewModel.team1Name.value, 1), teamName(viewModel.team2Name.value, 2)),
                rose = listOf(coppie?.rosa1.orEmpty(), coppie?.rosa2.orEmpty()),
                lato = stato.servingSide,
                prossimi = listOf(viewModel.prossimoAServire(1) ?: 1, viewModel.prossimoAServire(2) ?: 1),
                slotAttuale = stato.servingSlot,
                correzione = correzione,
            )
        sceltaDelServizio.launch(SceltaDelServizioActivity.intent(this, input, listOf(coloreDelLato(1), coloreDelLato(2))))
    }

    /** Chi serve adesso, per il menu: la sigla del giocatore se le rose ci sono, se no la coppia. */
    private fun chiServeAdesso(stato: WearScoreState?): String {
        if (stato == null || stato.matchOver || (stato.servingSide != 1 && stato.servingSide != 2)) return ""
        val coppie = viewModel.coppie.value
        val chi =
            siglaDiChiServe(stato.servingSide, stato.servingSlot.takeIf { it != 0 }, coppie?.rosa1.orEmpty(), coppie?.rosa2.orEmpty())
                ?: teamName(if (stato.servingSide == 1) viewModel.team1Name.value else viewModel.team2Name.value, stato.servingSide)
        return getString(R.string.wear_serve_now, chi)
    }

    /**
     * Apre la lista del marcatore e consuma l'offerta: tornati dalla lista, il bersaglio e' di nuovo
     * il menu. Il colore e' quello della squadra che ha segnato, il punteggio quello del gol offerto.
     */
    private fun apriMarcatore() {
        val finestra = viewModel.finestraChi.value ?: return
        val colore = coloreDelLato(finestra.lato)
        viewModel.chiudiFinestraChi()
        startActivity(
            PlayerSelectionActivity.intent(this, finestra.lato, viewModel.marcatoriPer(finestra.lato), colore, finestra.risultato),
        )
    }

    /**
     * Sport e fine partita stanno nel menu: qui si raccolgono i fatti su cui MenuVoci decide quali
     * voci accendere, e il menu restituisce solo che cosa si e' scelto.
     */
    private fun apriMenu() {
        if (BuildConfig.DEBUG) {
            val c = viewModel.coppie.value
            Log.d(TAG, "Menu: coppie ${if (c == null) "assenti" else "rose ${c.rosa1.size}+${c.rosa2.size}, versione ${c.versione}"}")
        }
        menu.launch(MenuActivity.intent(this, inputMenu(), squadreInCampo()))
    }

    /** Le due squadre a tabellone col nome che ha il quadrante e il colore della loro striscia. */
    private fun squadreInCampo(): List<SquadraInCampo> {
        val coppie = viewModel.coppie.value ?: return emptyList()
        return listOf(
            SquadraInCampo(teamName(viewModel.team1Name.value, 1), coppie.rosa1, coloreDelLato(1)),
            SquadraInCampo(teamName(viewModel.team2Name.value, 2), coppie.rosa2, coloreDelLato(2)),
        )
    }

    private fun coloreDelLato(lato: Int): Int =
        (if (lato == 1) viewModel.team1Color.value else viewModel.team2Color.value)
            ?: ContextCompat.getColor(this, if (lato == 1) R.color.team_side_1 else R.color.team_side_2)

    /**
     * La prossima partita della serata: le coppie le propone il telefono, e la schermata gli chiede di
     * ruotarle, scambiarle o cominciarle. Il menu l'ha offerta sui fatti di quando si e' aperto: se nel
     * frattempo la proposta non c'e' piu' (o la partita e' cominciata) si riapre il menu, che lo dice.
     */
    private fun apriProssimaPartita() {
        val coppie = viewModel.coppie.value
        val voce = MenuVoci.calcola(inputMenu()).firstOrNull { it.id == IdVoce.PROSSIMA_PARTITA }
        if (coppie == null || voce?.attiva != true) {
            apriMenu()
            return
        }
        startActivity(ProssimaPartitaActivity.intent(this, coppie, coloreDelLato(1), coloreDelLato(2)))
    }

    /**
     * Il menu ha fotografato i fatti all'apertura, ma fra i due tocchi della conferma possono
     * passare secondi: arrivare una coda, un v2 di calcio, una chiusura gia' fatta. I blocchi si
     * ricalcolano sui fatti di adesso, e se FINE PARTITA non e' piu' accesa si riapre il menu, che
     * dice a parole perche' (il sottotitolo della voce spenta).
     */
    private fun chiudiSeAncoraPossibile() {
        val fine = MenuVoci.calcola(inputMenu()).first { it.id == IdVoce.FINE_PARTITA }
        if (!fine.attiva || !viewModel.chiudiPartita()) apriMenu()
    }

    /**
     * Se il telefono collegato non ha l'app. Si chiede a ogni ritorno in primo piano e a ogni cambio del
     * collegamento, prima che il menu si apra: chiederlo all'apertura farebbe comparire la voce sotto il dito.
     */
    private var appTelefonoManca = false

    /** Iniettabile: i test non hanno un Data Layer che risponda. */
    internal var cercaAppTelefono: suspend () -> Boolean = {
        AppDelTelefono.eSulNegozio(packageName) && PresenzaAppTelefono.manca(this)
    }

    private fun aggiornaAppTelefono() {
        lifecycleScope.launch { appTelefonoManca = cercaAppTelefono() }
    }

    /** I fatti su cui [MenuVoci] decide, letti adesso. */
    internal fun inputMenu(): InputMenu {
        val stato = viewModel.scoreState.value
        // Senza v2 il punteggio e' quello che il polso ha contato da solo.
        val risultato =
            if (stato != null) {
                "${stato.side1Primary}–${stato.side2Primary}"
            } else {
                "${viewModel.team1Score.value}–${viewModel.team2Score.value}"
            }
        return InputMenu(
            inCoda = viewModel.pendingCount.value,
            rifiutati = viewModel.rifiutati.value,
            collegato = viewModel.connectionState.value is ConnectionState.Connected,
            // Senza v2, un tocco in coda o un punto a schermo sono gli unici segni che si sta giocando.
            partitaIniziata =
                stato?.matchInProgress
                    ?: (viewModel.pendingCount.value > 0 || viewModel.team1Score.value + viewModel.team2Score.value > 0),
            haElencoSport = stato != null && stato.sportIds.size > 1,
            sport = stato?.sportLabel.orEmpty(),
            risultato = risultato,
            prossima =
                viewModel.coppie.value
                    ?.takeIf { it.haProssima && it.sigle.size == 2 }
                    ?.let { getString(R.string.wear_next_pairs, it.sigle[0], it.sigle[1]) }
                    .orEmpty(),
            regola40 = stato?.deuceLabel.orEmpty(),
            setDaGiocare = stato?.setFormatLabel.orEmpty(),
            portiere = portiereDi(stato),
            vibrazionePunti = PreferenzeDelPolso(this).vibrazionePunti,
            schermoAcceso = PreferenzeDelPolso(this).schermoAcceso,
            tempoAvviato = viewModel.tempoAvviato,
            chiServe = chiServeAdesso(stato),
            appTelefonoManca = appTelefonoManca,
        )
    }

    /**
     * La regola del 40-40 e il portiere si scelgono con la lista dello sport: id e etichette, e la
     * scelta torna qui, che ha la sequenza. La regola si ricontrolla sui fatti di adesso come lo sport.
     */
    private val sceltaImpostazione =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { esito ->
            val scelta = esito.data?.getStringExtra(SportSelectionActivity.EXTRA_CHOSEN)
            val impostazione = impostazioneInScelta
            impostazioneInScelta = null
            if (esito.resultCode == android.app.Activity.RESULT_OK && !scelta.isNullOrBlank() && impostazione != null) {
                viewModel.requestSetting(impostazione, scelta)
            }
        }

    /** Quale impostazione sta scegliendo la lista aperta: una alla volta. */
    private var impostazioneInScelta: String? = null

    /** La durata del portiere a parole ("Off" se spento), vuota dove lo sport non ha il portiere. */
    private fun portiereDi(stato: WearScoreState?): String =
        if (stato != null && stato.portiereOfferto) etichettaPortiere(this, stato.keeperSeconds) else ""

    private fun apriSceltaRegola40() {
        val stato = viewModel.scoreState.value ?: return
        if (stato.matchInProgress || stato.deuceLabel.isEmpty()) return
        apriScelta(
            WearConstants.SETTING_DEUCE,
            getString(R.string.wear_setting_deuce),
            stato.deuceIds,
            stato.deuceLabels,
            stato.deuceLabel,
        )
    }

    private fun apriSceltaDeiSet() {
        val stato = viewModel.scoreState.value ?: return
        if (stato.matchInProgress || stato.setFormatLabel.isEmpty()) return
        apriScelta(
            WearConstants.SETTING_SETS,
            getString(R.string.wear_setting_sets),
            stato.setFormatIds,
            stato.setFormatLabels,
            stato.setFormatLabel,
        )
    }

    private fun apriSceltaPortiere() {
        val stato = viewModel.scoreState.value ?: return
        if (!stato.portiereOfferto) return
        val attuale = stato.keeperSeconds
        val scelte = DurataPortiere.scelte(attuale)
        apriScelta(
            WearConstants.SETTING_KEEPER,
            getString(R.string.wear_setting_keeper),
            scelte.map { it.toString() },
            scelte.map { etichettaPortiere(this, it) },
            etichettaPortiere(this, attuale),
        )
    }

    private fun apriScelta(
        impostazione: String,
        titolo: String,
        ids: List<String>,
        etichette: List<String>,
        corrente: String,
    ) {
        impostazioneInScelta = impostazione
        sceltaImpostazione.launch(
            Intent(this, SportSelectionActivity::class.java).apply {
                putExtra(SportSelectionActivity.EXTRA_TITLE, titolo)
                putExtra(SportSelectionActivity.EXTRA_IDS, ArrayList(ids))
                putExtra(SportSelectionActivity.EXTRA_LABELS, ArrayList(etichette))
                putExtra(SportSelectionActivity.EXTRA_CURRENT, corrente)
            },
        )
    }

    private fun apriSceltaSport() {
        val stato = viewModel.scoreState.value ?: return
        // Il menu l'ha gia' deciso, ma fra il tocco e qui puo' essere arrivato un nuovo stato: il
        // telefono rifiuterebbe comunque, e far partire una richiesta persa non cambia niente.
        if (stato.matchInProgress) return
        sceltaSport.launch(
            Intent(this, SportSelectionActivity::class.java).apply {
                putExtra(SportSelectionActivity.EXTRA_IDS, ArrayList(stato.sportIds))
                putExtra(SportSelectionActivity.EXTRA_LABELS, ArrayList(stato.sportLabels))
                putExtra(SportSelectionActivity.EXTRA_CURRENT, stato.sportLabel)
            },
        )
    }

    /**
     * L'orologio non calcola: mette a schermo le stringhe che il telefono ha gia' impaginato, e
     * toglie i comandi che questo sport non ha. Con le capacita' del calcio non cambia nulla.
     */
    private fun renderScoreState(state: WearScoreState) {
        posizionaLeCifre(conCronometro = state.hasClock)
        // Nel calcio la riga sotto (parziali) non e' sul foglio: solo i game lo fanno girare.
        val game = if (state.hasClock) null else state.side1Secondary
        mostraLeCifre(TabelloneInParole(state.side1Primary, state.side2Primary, game), state.sportId)
        binding.faceDetail.text = FaceText.split(state).second
        applyGestureLabels(state.decrementIsUndo)
        applyMatchOver(state)
        applyServing(state)

        renderContesto()

        applyAuxTimerRole(state)
        sovrapponiAmbient()
    }

    /**
     * Chi serve. Con le rose delle due coppie (padel e tennis) le loro sigle stanno sempre sopra le
     * cifre, con chi batte in bianco ([disegnaLeCoppie]); senza rose il pallino bianco sul lato esterno
     * della colonna di chi serve (in ambient solo il contorno bianco, vedi [disegnaPallini]); con 0
     * (calcio, finita) nessuno. Un pallino se batte il primo giocatore o si gioca in singolare, due
     * se batte il secondo: il secondo sta accanto al primo, verso le cifre, e il primo non si muove.
     */
    private fun applyServing(state: WearScoreState) {
        serveLato = state.servingSide
        serveGiocatore = state.servingSlot
        racchetta = !state.hasClock
        if (!disegnaLeCoppie()) {
            binding.team1ServeDot.visibility = if (state.servingSide == 1) View.VISIBLE else View.GONE
            binding.team2ServeDot.visibility = if (state.servingSide == 2) View.VISIBLE else View.GONE
            val secondo = state.servingSlot == 2
            binding.team1ServeDotSecond.visibility = if (state.servingSide == 1 && secondo) View.VISIBLE else View.GONE
            binding.team2ServeDotSecond.visibility = if (state.servingSide == 2 && secondo) View.VISIBLE else View.GONE
        }
        disegnaPallini()
        describeSides()
    }

    /**
     * Le sigle delle due coppie sopra le cifre, chi batte in bianco (bozza A di chi batte, 3 novembre
     * 2026): si legge sempre chi batte e quale coppia e' la propria. Solo negli sport con la racchetta
     * e con le rose arrivate dal telefono; allora i pallini si spengono ([mostraLeCoppie]). Si ridisegna quando cambiano lo stato, le rose o l'ambient.
     *
     * @return true se le sigle sono in vista.
     */
    private fun disegnaLeCoppie(): Boolean {
        val rose = viewModel.coppie.value
        val coppie = if (racchetta && rose != null) sigleDelleCoppie(rose.rosa1, rose.rosa2) else null
        return mostraLeCoppie(binding.root, coppie, serveLato, serveGiocatore, ambient)
    }

    /**
     * Il pallino e' bianco pieno e, in ambient, solo il contorno sottile, senza riempimento
     * (wearable.md). Stessa misura nei due casi.
     */
    private fun disegnaPallini() {
        val disegno = if (ambient) R.drawable.bg_serving_dot_ambient else R.drawable.bg_serving_dot
        listOf(
            binding.team1ServeDot,
            binding.team1ServeDotSecond,
            binding.team2ServeDot,
            binding.team2ServeDotSecond,
        ).forEach { it.setBackgroundResource(disegno) }
    }

    /**
     * Porta le due cifre al tabellone [nuovo], ciascuna sul suo foglio. I fogli girano solo se lo schermo e'
     * acceso e guardato: MAI in ambient e MAI nei 500ms dopo il risveglio, quando il nuovo valore e' solo
     * cio' che e' successo mentre non si guardava; e mai cambiando sport, che non e' un punto. Il verso lo
     * danno i due tabelloni ([versoDelFoglio]), come sul telefono: a fine game girano avanti tutti e due.
     * La cifra nuova e' scritta subito, dal primo istante: il giro e' solo un disegno sopra.
     */
    private fun mostraLeCifre(
        nuovo: TabelloneInParole,
        sport: String?,
    ) {
        val prima = tabellone
        val vivo = !ambient && orologio() >= maxOf(guardiaFinoA, giroVietatoFinoA) && sport == sportDelTabellone
        tabellone = nuovo
        sportDelTabellone = sport

        fun verso(lato: Int): Int =
            if (prima == null || !vivo) {
                FoglioCheGira.FERMO
            } else {
                when (versoDelFoglio(lato, prima, nuovo)) {
                    VersoDelFoglio.AVANTI -> FoglioCheGira.AVANTI
                    VersoDelFoglio.INDIETRO -> FoglioCheGira.INDIETRO
                    VersoDelFoglio.FERMO -> FoglioCheGira.FERMO
                }
            }
        // La faccia e' la cifra piu' i game: a fine game gira anche chi resta a 0.
        binding.team1Foglio.cambia(nuovo.punti1 to nuovo.game, verso(1)) { scrivi(binding.team1Score, nuovo.punti1) }
        binding.team2Foglio.cambia(nuovo.punti2 to nuovo.game, verso(2)) { scrivi(binding.team2Score, nuovo.punti2) }
    }

    /** Il telefono che non parla ancora il v2: due numeri e nessun game. */
    private fun mostraLeCifreV1() =
        mostraLeCifre(TabelloneInParole(viewModel.team1Score.value.toString(), viewModel.team2Score.value.toString()), sport = null)

    /** Solo se cambia: riscrivere lo stesso testo la farebbe rileggere a TalkBack. */
    private fun scrivi(
        cifra: TextView,
        testo: String,
    ) {
        if (cifra.text.toString() != testo) cifra.text = testo
    }

    /**
     * Quanto sono grandi le cifre e dove comincia il loro foglio. Nella racchetta sopra ci sono le sigle; col
     * cronometro no, e il numero prende anche quello spazio. Lo decide lo sport: durante una partita non cambia.
     */
    private fun posizionaLeCifre(conCronometro: Boolean) {
        val corpo = resources.getDimension(if (conCronometro) R.dimen.face_score_text_size_cronometro else R.dimen.face_score_text_size)
        if (binding.team1Score.textSize == corpo) return
        val alto = resources.getDimensionPixelSize(if (conCronometro) R.dimen.face_foglio_alto_cronometro else R.dimen.face_foglio_alto)
        listOf(binding.team1Score, binding.team2Score).forEach { it.setTextSize(TypedValue.COMPLEX_UNIT_PX, corpo) }
        listOf(binding.team1Foglio, binding.team2Foglio).forEach { foglio ->
            foglio.updateLayoutParams<ConstraintLayout.LayoutParams> { topMargin = alto }
        }
    }

    /**
     * Dice a parole che cosa fa il tocco lungo, e lo dice in modo diverso nei due casi.
     *
     * decrementIsUndo viveva solo dentro il ViewModel: sullo schermo dell'orologio non c'era una
     * riga, un'icona o una descrizione che distinguesse "togli un punto a questa squadra" da
     * "annulla l'ultima azione". Sono due cose diverse e ora si leggono: la descrizione dei lati
     * qui, e il suggerimento in riga di stato quando non c'e' altro da dire.
     */
    private fun applyGestureLabels(decrementIsUndo: Boolean) {
        annullamentoGlobale = decrementIsUndo
        describeSides()
    }

    /**
     * Il lato e' un bersaglio unico, quindi TalkBack legge la SUA descrizione al posto delle cifre
     * che contiene. Quando era fissa, sul 30-15 il focus diceva "Squadra 1. Tocca per segnare..."
     * senza nessun numero: chi non guarda riceveva tutto tranne il punteggio.
     *
     * Le cifre si leggono dalla vista, non dallo stato: cosi' vale uguale per il v2 e per il v1, e
     * la descrizione non puo' dire un numero diverso da quello a schermo. Va richiamata a ogni
     * cambio di punteggio, di nome e di gesto.
     */
    private fun describeSides() {
        val descrizione = if (annullamentoGlobale) R.string.cd_score_side_undo else R.string.cd_score_side_minus
        binding.team1Container.contentDescription =
            getString(descrizione, teamName(viewModel.team1Name.value, 1), binding.team1Score.text.toString()) +
            chiServe(1, teamName(viewModel.team1Name.value, 1))
        binding.team2Container.contentDescription =
            getString(descrizione, teamName(viewModel.team2Name.value, 2), binding.team2Score.text.toString()) +
            chiServe(2, teamName(viewModel.team2Name.value, 2))
    }

    /**
     * La frase di chi serve, in coda alla descrizione del lato: i pallini non hanno una
     * descrizione propria, perche' il lato e' un bersaglio solo e TalkBack legge la sua. Vuota
     * per la squadra che non serve.
     */
    private fun chiServe(
        lato: Int,
        nome: String,
    ): String {
        if (serveLato != lato) return ""
        val frase =
            when (serveGiocatore) {
                1 -> R.string.cd_serving_first_player
                2 -> R.string.cd_serving_second_player
                else -> R.string.cd_serving
            }
        return " " + getString(frase, nome)
    }

    /** Il nome scelto sul telefono, lo stesso che legge TalkBack la'; "Squadra 1" finche' non arriva. */
    private fun teamName(
        nome: String,
        lato: Int,
    ): String = nome.ifBlank { getString(R.string.cd_team_fallback, lato) }

    /**
     * Il comando del portiere c'e' o non c'e', e deve poter TORNARE.
     *
     * Prima questo era un `if (!state.hasAuxTimer)` senza ramo contrario: passando a padel il "K"
     * spariva, e tornando al calcio non ricompariva piu' -- restava nascosto fino al primo
     * cambiamento del timer del portiere o alla prima riaccensione dello schermo, perche' l'unico
     * altro posto che ne decide la visibilita' e' il collector di keeperTimer. Ogni capacita' che
     * nasconde qualcosa deve avere il ramo che lo rimostra: e' la stessa regola per cui il
     * cronometro, i dettagli dei set e l'etichetta del gesto sono tutti scritti con un ternario.
     *
     * L'anello invece si spegne e basta: riaccenderlo NON spetta a questa funzione, perche'
     * dipende da se il conto alla rovescia stia girando, e quello lo sa solo il suo collector.
     */
    private fun applyAuxTimerRole(state: WearScoreState) {
        mostraPortiere(state.hasAuxTimer)
        if (!state.hasAuxTimer) {
            binding.keeperProgressBar.visibility = View.INVISIBLE
        }
    }

    /** Il testo e il bersaglio del portiere vanno e vengono insieme. */
    private fun mostraPortiere(visibile: Boolean) {
        val visibilita = if (visibile) View.VISIBLE else View.GONE
        binding.keeperTimer.visibility = visibilita
        binding.touchKeeper.visibility = visibilita
    }

    /**
     * A partita finita i due lati smettono di essere bersagli.
     *
     * Sull'orologio il "+" e' tutto il lato: restava premibile e non faceva niente, perche' il
     * motore ignora un punto dopo la fine. Qui e' anche piu' facile che sul telefono continuare a
     * toccare senza guardare, quindi il tocco lungo -- che annulla -- resta acceso: e' l'unica
     * cosa sensata da fare a quel punto, e riportando indietro l'ultimo punto riaccende tutto.
     * Il tocco breve lo ferma davvero la guardia in WearViewModel.incrementScore.
     *
     * Niente piu' opacita': ad alpha 0.4 il giallo scendeva a 3.02:1 sul fondo, e il risultato
     * finale, cioe' la cosa che tutti chiedono a fine partita, era la meno leggibile dello
     * schermo. Lo sconfitto passa invece a text-secondary (8,4:1 su nero), come sul telefono: si legge
     * chi ha perso senza spegnere la cifra. Il vincitore, e chi non ha un vincitore (un pari),
     * restano bianchi. Che i lati siano spenti lo dice anche la riga in basso.
     */
    private fun applyMatchOver(state: WearScoreState) {
        listOf(binding.team1Container, binding.team2Container).forEach { lato ->
            lato.isClickable = !state.matchOver
        }
        val vincitore = FaceText.vincitore(state)
        val bianco = ContextCompat.getColor(this, R.color.text_on_watch)
        // In ambient il grigio senza tinta, perche' li' non c'e' colore.
        val grigio = ContextCompat.getColor(this, if (ambient) R.color.text_ambient else R.color.text_secondary)
        binding.team1Score.setTextColor(if (vincitore == 2) grigio else bianco)
        binding.team2Score.setTextColor(if (vincitore == 1) grigio else bianco)
    }

    /** I due lati ignorano i tocchi finche' la guardia al risveglio e' aperta. */
    private fun guardiaAttiva(): Boolean = orologio() < guardiaFinoA

    private fun apriGuardia() {
        guardiaFinoA = orologio() + GUARDIA_RISVEGLIO_MS
        giroVietatoFinoA = guardiaFinoA
    }

    /**
     * Polso abbassato (on) o rialzato (off).
     *
     * In ambient il quadrante e' solo bianco e grigio su nero, con le cifre a contorno: via le strisce, il
     * portiere con il suo anello, il dettaglio, il glifo del menu e CHI?; la riga in basso parla
     * solo se c'e' qualcosa che non va o la partita e' finita, in grigio chiaro. Nel calcio il
     * tempo e' in minuti, "34'". Le cifre restano dove sono e della stessa misura: l'unica cosa che
     * si muove e' lo spostamento anti burn-in, se lo schermo lo chiede ([burnIn]).
     *
     * All'uscita si ridisegna tutto dallo stato di adesso e si apre la guardia: il tocco che sveglia
     * lo schermo non deve segnare un punto.
     */
    internal fun applyAmbient(
        on: Boolean,
        burnIn: Boolean = false,
        bitBassi: Boolean = false,
    ) {
        val eraAmbient = ambient
        ambient = on
        ambientBurnIn = on && burnIn
        ambientBitBassi = on && bitBassi
        if (on) {
            passoBurnIn = 0
            spostaBurnIn()
            renderContesto()
            // Toglie CHI? e rimette in vista la riga di stato, poi sovrappone l'ambient.
            renderCapsula()
        } else if (eraAmbient) {
            // La guardia prima del ridisegno: uscendo dall'ambient niente giro.
            apriGuardia()
            viewModel.aggiornaTempi()
            ripristinaDaAmbient()
            // Il ciclo dei 15s taceva in ambient: il collegamento si rilegge subito.
            viewModel.refreshConnection()
        }
    }

    /** Il sistema aggiorna il quadrante ogni minuto: il tempo e lo spostamento anti burn-in. */
    internal fun aggiornaAmbient() {
        if (!ambient) return
        // Fra un aggiornamento e l'altro il processore dorme: senza, i minuti restavano quelli di prima e
        // l'ora di fine del portiere slittava in avanti a ogni giro.
        viewModel.aggiornaTempi()
        renderContesto()
        ambientPortiere(viewModel.keeperTimer.value)
        spostaBurnIn()
        // Il giro del collegamento in ambient tace per la batteria, ma con dei punti da consegnare una
        // richiesta al minuto serve: senza, restavano fermi finche' non si rialzava il polso.
        if (viewModel.pendingCount.value > 0) viewModel.refreshConnection()
    }

    /**
     * Con la protezione anti burn-in la radice si sposta di 4dp a ogni aggiornamento, su un
     * giro di quattro angoli: gli stessi pixel non restano accesi uguali per ore.
     */
    private fun spostaBurnIn() {
        if (!ambientBurnIn) {
            binding.root.translationX = 0f
            binding.root.translationY = 0f
            return
        }
        val passo = SPOSTAMENTO_BURN_IN_DP * resources.displayMetrics.density
        val (segnoX, segnoY) =
            when (passoBurnIn++ % 4) {
                0 -> 1 to 1
                1 -> -1 to 1
                2 -> -1 to -1
                else -> 1 to -1
            }
        binding.root.translationX = segnoX * passo
        binding.root.translationY = segnoY * passo
    }

    /**
     * Cio' che l'ambient toglie o cambia SOPRA al disegno normale. Dopo ogni render che potrebbe
     * rimettere in vista un elemento colorato si richiama: non fa niente fuori dall'ambient.
     */
    private fun sovrapponiAmbient() {
        if (!ambient) return
        listOf(binding.matchTimer, binding.keeperTimer).forEach { vista ->
            if (vista.typeface !== carattereLeggero) vista.typeface = carattereLeggero
            vista.paint.isAntiAlias = !ambientBitBassi
        }
        // Un giro in corso si ferma: in ambient non si muove niente.
        fermaIFogli()
        // Le cifre diventano il loro contorno: stesso posto e stessa misura, molti meno pixel accesi.
        listOf(binding.team1Score, binding.team2Score).forEach { cifra ->
            cifra.paint.style = Paint.Style.STROKE
            cifra.paint.strokeWidth = resources.getDimension(R.dimen.face_contorno_ambient)
            cifra.paint.strokeJoin = Paint.Join.ROUND
            cifra.paint.isAntiAlias = !ambientBitBassi
            cifra.invalidate()
        }
        viewModel.scoreState.value?.let(::applyMatchOver)
        binding.gestureHint.paint.isAntiAlias = !ambientBitBassi
        disegnaPallini()
        listOf(
            binding.team1Stripe,
            binding.team2Stripe,
            binding.keeperProgressBar,
            binding.faceDetail,
            binding.menuGlyph,
        ).forEach { it.visibility = View.INVISIBLE }
        ambientPortiere(viewModel.keeperTimer.value)
        binding.chiCapsule.visibility = View.GONE
        // Le sigle delle coppie restano, col grigio senza tinta.
        disegnaLeCoppie()
        // A polso abbassato la riga parla solo di anomalie (rosso e ambra) e della partita finita:
        // il suggerimento (TIENI: -1) e i transitori positivi (n CONSEGNATI, INVIO n..., CAMBIO
        // SPORT...) si tacciono.
        val frase = viewModel.statoFiducia.value
        if (frase.tono != Tono.ROSSO && frase.tono != Tono.AMBRA && frase != Frase.PartitaFinita) {
            binding.gestureHint.text = ""
        }
        binding.gestureHint.setTextColor(ContextCompat.getColor(this, R.color.text_ambient))
    }

    /** Fuori dall'ambient: caratteri, strisce e dettaglio tornano, il resto lo ridisegna lo stato. */
    private fun ripristinaDaAmbient() {
        finePortiere = null
        centraIlTempo(null)
        binding.root.translationX = 0f
        binding.root.translationY = 0f
        listOf(binding.matchTimer, binding.keeperTimer).forEach { vista ->
            vista.typeface = carattereForte
            vista.paint.isAntiAlias = true
        }
        listOf(binding.team1Score, binding.team2Score).forEach { cifra ->
            cifra.paint.style = Paint.Style.FILL
            cifra.paint.isAntiAlias = true
            cifra.invalidate()
        }
        binding.gestureHint.paint.isAntiAlias = true
        disegnaPallini()
        listOf(binding.team1Stripe, binding.team2Stripe, binding.faceDetail).forEach { it.visibility = View.VISIBLE }
        val stato = viewModel.scoreState.value
        if (stato != null) {
            renderScoreState(stato)
        } else {
            mostraLeCifreV1()
            describeSides()
            renderContesto()
        }
        renderPortiere(viewModel.keeperTimer.value)
        renderCapsula()
        renderStatus(viewModel.statoFiducia.value)
    }

    /**
     * La riga in basso ha una cosa sola da dire, e quale sia l'ha gia' deciso StatoFiducia.
     *
     * Sul polso la norma e' che vada tutto bene, quindi niente pallino che dica "ok": la riga
     * parla quando qualcosa non va, a parole, cosi' vale anche per chi non distingue l'ambra dal
     * rosso e al sole. Col telefono scollegato, a differenza di prima, dice anche QUANTI punti
     * aspettano; col telefono raggiungibile dice se la coda non parte.
     */
    private fun renderStatus(frase: Frase) {
        binding.gestureHint.text = frase.testo(this)
        binding.gestureHint.setTextColor(ContextCompat.getColor(this, frase.tono.colore()))
        sovrapponiAmbient()
    }

    /**
     * La fascia A mostra due cose diverse e va detto quale.
     *
     * Col cronometro (calcio) e' "12:34": bianco se corre, grigio se e' fermo, e si tocca per
     * avviarlo o fermarlo. Senza (padel, tennis) sono i game del set in corso, "4 – 3", bianchi, e
     * non e' un comando: il bersaglio non risponde. I set chiusi e il periodo stanno in fascia D.
     *
     * Senza v2 si comporta come il calcio, perche' e' quello che il polso sa fare da solo.
     * Si ridisegna a ogni cambio dello stato, del tempo e del correre: il tempo si scrive SUBITO e
     * non al prossimo tick, perche' passando da padel a calcio col cronometro fermo non arriva
     * nessun tick, e restavano scritti i game del set.
     */
    private fun renderContesto() {
        val stato = viewModel.scoreState.value
        if (stato != null && !stato.hasClock) {
            posizionaContesto(centrato = true)
            posizionaRigaDiStato(conCronometro = false)
            binding.matchTimer.text = FaceText.split(stato).first
            binding.matchTimer.setTextColor(ContextCompat.getColor(this, R.color.text_on_watch))
            binding.touchTimer.isClickable = false
            return
        }
        posizionaContesto(centrato = false)
        posizionaRigaDiStato(conCronometro = true)
        // In ambient solo i minuti ("34'"): i secondi non si aggiornano a polso abbassato. Il testo si
        // riscrive solo se cambia, perche' il cronometro del ViewModel batte ogni secondo.
        val tempo = viewModel.matchTimer.value.let { if (ambient) FaceText.minuti(it) else it }
        if (binding.matchTimer.text.toString() != tempo) binding.matchTimer.text = tempo
        val corre = viewModel.matchTimerRunning.value
        // Fermo e' text-secondary; in ambient il grigio senza tinta, perche' li' non c'e' colore.
        val fermo = if (ambient) R.color.text_ambient else R.color.text_secondary
        binding.matchTimer.setTextColor(ContextCompat.getColor(this, if (corre) R.color.text_on_watch else fermo))
        binding.touchTimer.isClickable = true
    }

    /**
     * Dove sta il testo della fascia A.
     *
     * Col cronometro (calcio) e' allineato a destra e finisce 5dp prima del centro, dove comincia
     * il K: le due posizioni non cambiano col testo. Senza (racchetta) il K non c'e' e i game stanno
     * al centro dello schermo: restando fermi su x=91 col K nascosto sarebbero fuori centro.
     */
    private fun posizionaContesto(centrato: Boolean) {
        val vista = binding.matchTimer
        val gravita = if (centrato) Gravity.CENTER else Gravity.END or Gravity.CENTER_VERTICAL
        if (vista.gravity == gravita) return
        vista.gravity = gravita
        val parametri = vista.layoutParams as ConstraintLayout.LayoutParams
        if (centrato) {
            parametri.endToStart = ConstraintLayout.LayoutParams.UNSET
            parametri.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            parametri.marginEnd = 0
        } else {
            parametri.endToEnd = ConstraintLayout.LayoutParams.UNSET
            parametri.endToStart = R.id.guide_center
            parametri.marginEnd = resources.getDimensionPixelSize(R.dimen.face_context_gap)
        }
        vista.layoutParams = parametri
    }

    /**
     * Dove sta la riga di stato. Nella racchetta in E (150-166), sotto il dettaglio dei set. Negli
     * sport col cronometro, che hanno l'anello del portiere, sale in D (132-148): D li' e' sempre
     * vuota, e in E la corda dentro l'anello e' troppo stretta per la frase piu' lunga. Si decide
     * dallo sport e non dall'anello, cosi' la riga non salta quando il portiere parte.
     */
    private fun posizionaRigaDiStato(conCronometro: Boolean) {
        val vista = binding.gestureHint
        val parametri = vista.layoutParams as ConstraintLayout.LayoutParams
        val sopra = if (conCronometro) R.id.guide_132 else R.id.guide_150
        if (parametri.topToBottom == sopra) return
        parametri.topToBottom = sopra
        val margine =
            resources.getDimensionPixelSize(if (conCronometro) R.dimen.face_margin_e_cronometro else R.dimen.face_margin_e)
        parametri.marginStart = margine
        parametri.marginEnd = margine
        vista.layoutParams = parametri
    }

    /** Cosa legge TalkBack sul bersaglio della fascia A, calcolato adesso; niente se non c'e' niente. */
    private fun descrizioneContesto(): String? {
        val stato = viewModel.scoreState.value
        if (stato != null && !stato.hasClock) {
            val giochi = FaceText.split(stato).first
            return if (giochi.isEmpty()) null else getString(R.string.cd_current_game, giochi)
        }
        val tempo = binding.matchTimer.text.toString()
        val corre = viewModel.matchTimerRunning.value
        return getString(if (corre) R.string.cd_match_clock_running else R.string.cd_match_clock_stopped, tempo)
    }

    /**
     * Il portiere (solo calcio): testo e anello. Sta qui e non nel collector perche' all'uscita
     * dall'ambient va ridisegnato con lo stato di adesso.
     */
    private fun renderPortiere(state: KeeperTimerState) {
        // In ambient il portiere e' solo il testo in minuti e il collector gira ogni secondo: ambientPortiere
        // riscrive solo se il testo cambia, e l'anello resta spento (K e anello non passano VISIBLE e
        // poi INVISIBLE a ogni giro). L'uscita dall'ambient lo ridisegna con lo stato di adesso.
        if (ambient) {
            ambientPortiere(state)
            return
        }
        // SEMPRE VISIBILE, finche' lo sport ha davvero un timer ausiliario.
        val auxAvailable = viewModel.scoreState.value?.hasAuxTimer != false
        mostraPortiere(auxAvailable)
        when (state) {
            is KeeperTimerState.Hidden -> {
                // Fermo dice la durata che parte al tocco, "K 5:00" (scelta di Cioti, 23 dicembre 2026):
                // la sola K lasciava vuoto il posto del conto e la fascia pendeva a sinistra.
                val durata = viewModel.keeperDurationSeconds.value
                binding.keeperTimer.text = getString(R.string.wear_keeper_running, durata / 60, durata % 60)
                binding.keeperTimer.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                binding.keeperProgressBar.visibility = View.INVISIBLE
            }

            is KeeperTimerState.Running -> {
                // Il tempo in cifre: dall'anello si poteva solo stimarlo, e
                // l'anello ha un massimo fisso che con durate diverse mente (L8).
                binding.keeperTimer.text =
                    getString(
                        R.string.wear_keeper_running,
                        state.secondsRemaining / 60,
                        state.secondsRemaining % 60,
                    )
                // Il conto che corre e' testo primario, come il cronometro.
                binding.keeperTimer.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
                binding.keeperProgressBar.visibility =
                    if (auxAvailable) View.VISIBLE else View.INVISIBLE
            }

            is KeeperTimerState.Paused -> {
                // Il residuo resta leggibile, in grigio: fermo, non scaduto.
                binding.keeperTimer.text =
                    getString(
                        R.string.wear_keeper_running,
                        state.secondsRemaining / 60,
                        state.secondsRemaining % 60,
                    )
                binding.keeperTimer.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                binding.keeperProgressBar.visibility =
                    if (auxAvailable) View.VISIBLE else View.INVISIBLE
            }

            is KeeperTimerState.Finished -> {
                // Scaduto: "K 0:00" in rosso, come "K 4:12" mentre corre.
                binding.keeperTimer.text = getString(R.string.wear_keeper_running, 0, 0)
                binding.keeperTimer.setTextColor(ContextCompat.getColor(this, R.color.status_error))
                binding.keeperProgressBar.visibility =
                    if (auxAvailable) View.VISIBLE else View.INVISIBLE
            }
        }
        sovrapponiAmbient()
    }

    /**
     * Il conto del portiere a polso abbassato, nel posto di "K 4:12", senza anello e senza colore.
     * Se corre scrive quando finisce, "K alle 21:47" (PR 9 della UI Constitution, bozza A): l'ambient
     * ridisegna circa una volta al minuto in un momento che non si sa, e un conto in minuti
     * invecchierebbe fra due aggiornamenti, l'ora di fine no. Fermo resta in minuti e grigio
     * ([FaceText.portiereAmbient]), finito "CAMBIO" come sul telefono (scelte di Cioti, 23 dicembre 2026:
     * con l'ora a 12 "K 5:31" si leggeva come il tempo che manca); la vibrazione della fine resta puntuale. Se il
     * portiere e' spento, non e' partito o lo sport non lo ha, non c'e' niente da dire.
     */
    private fun ambientPortiere(state: KeeperTimerState) {
        if (!ambient) return
        val vista = binding.keeperTimer
        val auxAvailable = viewModel.scoreState.value?.hasAuxTimer != false
        val secondi =
            when (state) {
                is KeeperTimerState.Running -> state.secondsRemaining
                is KeeperTimerState.Paused -> state.secondsRemaining
                is KeeperTimerState.Finished -> 0
                is KeeperTimerState.Hidden -> null
            }
        if (secondi == null || !auxAvailable) {
            finePortiere = null
            vista.visibility = View.INVISIBLE
            centraIlTempo(null)
            return
        }
        if (state !is KeeperTimerState.Running) finePortiere = null
        val testo =
            when (state) {
                is KeeperTimerState.Running -> getString(R.string.wear_keeper_ends, oraDiFinePortiere(state.secondsRemaining))
                is KeeperTimerState.Finished -> getString(R.string.wear_keeper_change)
                else -> FaceText.portiereAmbient(secondi)
            }
        if (vista.text.toString() != testo) vista.text = testo
        val fermo = state is KeeperTimerState.Paused
        vista.setTextColor(ContextCompat.getColor(this, if (fermo) R.color.text_ambient else R.color.text_on_watch))
        vista.visibility = View.VISIBLE
        centraIlTempo(testo)
    }

    /**
     * A polso abbassato minuti e portiere sono un gruppo solo al centro della fascia: "K alle 21:47" e'
     * piu' lungo di "34'" e, fermo a destra del centro, sul tondo arrivava troppo vicino alla cornice.
     * Con [portiere] nullo ognuno torna al suo posto.
     */
    private fun centraIlTempo(portiere: String?) {
        val tempo = binding.matchTimer
        val conto = binding.keeperTimer
        val sposta =
            if (portiere == null) {
                0f
            } else {
                (tempo.paint.measureText(tempo.text.toString()) - conto.paint.measureText(portiere)) / 2f
            }
        tempo.translationX = sposta
        conto.translationX = sposta
    }

    /**
     * L'ora in cui finisce il conto che corre, "21:47" (o "9:47" con l'orologio a 12 ore). Si fissa
     * la prima volta e si tiene finche' la stima nuova non se ne allontana piu' di
     * [TOLLERANZA_FINE_PORTIERE_MS]: un secondo di scarto fra il tick e l'ora non deve far saltare il
     * minuto avanti e indietro.
     */
    private fun oraDiFinePortiere(secondiRimasti: Int): String {
        val stima = adesso() + secondiRimasti * 1000L
        val fine = finePortiere?.takeIf { kotlin.math.abs(it - stima) <= TOLLERANZA_FINE_PORTIERE_MS } ?: stima
        finePortiere = fine
        val formato =
            if (android.text.format.DateFormat
                    .is24HourFormat(this)
            ) {
                "HH:mm"
            } else {
                "h:mm"
            }
        return android.text.format.DateFormat
            .format(formato, fine)
            .toString()
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Observe the pre-formatted v2 state (null until the phone speaks v2)
                launch {
                    // collect su uno StateFlow riemette subito il valore corrente, quindi questo
                    // ridisegna lo stato v2 a ogni ritorno in STARTED: e' il rimedio al risveglio.
                    viewModel.scoreState.collect { state ->
                        state?.let {
                            renderScoreState(it)
                        }
                    }
                }

                launch { viewModel.statoFiducia.collect { renderStatus(it) } }

                // I collector v1 scrivono solo finche' il v2 non e' mai arrivato.
                //
                // Sono StateFlow: riemettono l'ultimo valore ogni volta che si ricomincia a
                // raccogliere, e repeatOnLifecycle(STARTED) ricomincia a OGNI riaccensione dello
                // schermo. Senza questa guardia, in padel il punteggio a schermo tornava a 0-0 ogni
                // volta che si alzava il polso -- perche' nel v2 team1Score resta fermo a zero per
                // costruzione -- fino al punto successivo. Cioe' proprio nel momento per cui
                // l'orologio esiste.
                launch {
                    viewModel.team1Score.collect { score ->
                        if (viewModel.scoreState.value == null) {
                            mostraLeCifreV1()
                            describeSides()
                        }
                    }
                }

                launch {
                    viewModel.team2Score.collect { score ->
                        if (viewModel.scoreState.value == null) {
                            mostraLeCifreV1()
                            describeSides()
                        }
                    }
                }

                // Le rose arrivano quando vogliono: con loro compaiono le sigle delle coppie.
                launch {
                    viewModel.coppie.collect {
                        viewModel.scoreState.value?.let(::applyServing)
                    }
                }

                // I nomi arrivano quando vogliono, e sono la prima parola che TalkBack legge.
                launch { viewModel.team1Name.collect { describeSides() } }
                launch { viewModel.team2Name.collect { describeSides() } }

                // Observe Team Colors
                launch {
                    viewModel.team1Color.collect { color ->
                        color?.let { binding.team1Stripe.mostraLaBarra(1, it) }
                    }
                }

                launch {
                    viewModel.team2Color.collect { color ->
                        color?.let { binding.team2Stripe.mostraLaBarra(2, it) }
                    }
                }

                // Stessa ragione: senza cronometro il v2 non manda un tempo, e il valore iniziale
                // "00:00" del flow v1 tornerebbe a schermo al posto del periodo ("Set 2").
                //
                // Ma solo senza cronometro. Con la sola condizione "v2 mai arrivato", nel calcio
                // il quadrante restava fermo sul primo valore per tutta la partita: il v2 non porta
                // il tempo, e il tempo arriva proprio da qui. Col cronometro il flow E' il dato.
                launch { viewModel.matchTimer.collect { renderContesto() } }

                // Bianco se corre, grigio se e' fermo: il colore dice lo stato senza un segno in piu'.
                launch { viewModel.matchTimerRunning.collect { renderContesto() } }

                // Observe Keeper Timer
                // Il portiere si ridisegna anche all'uscita dall'ambient: vedi renderPortiere.
                launch { viewModel.keeperTimer.collect { renderPortiere(it) } }

                // Observe Keeper Progress
                launch {
                    viewModel.keeperProgress.collect { progress ->
                        binding.keeperProgressBar.progress = progress
                    }
                }

                // Il massimo dell'anello e' la durata. Il progresso si riapplica dopo, perche'
                // ProgressBar lo taglia al massimo vecchio se arriva prima del nuovo.
                launch {
                    viewModel.keeperDurationSeconds.collect { secondi ->
                        binding.keeperProgressBar.max = secondi
                        binding.keeperProgressBar.progress = viewModel.keeperProgress.value
                        // Da fermo la durata e' anche scritta accanto alla K.
                        renderPortiere(viewModel.keeperTimer.value)
                    }
                }

                // CHI? prende il posto del glifo per 8s dopo un gol confermato, e basta: la lista
                // non si apre piu' da sola. Collect riemette il valore a ogni ritorno in STARTED.
                launch { viewModel.finestraChi.collect { renderCapsula() } }
                // SERVE? per 8s a inizio set, nello stesso posto di CHI?.
                launch { viewModel.offertaServizio.collect { renderCapsula() } }
                // Il telefono e' tornato: cio' che si e' segnato senza di lui parte adesso, da solo.
                // Cosa dire del collegamento non e' affare di questo collector: lo dice la riga.
                launch {
                    viewModel.connectionState.collect { state ->
                        if (state is it.vantaggi.scoreboardessential.shared.communication.ConnectionState.Connected) {
                            viewModel.flushPending(collegatoDiNuovo = true)
                        }
                        aggiornaAppTelefono()
                    }
                }
            }
        }

        // Il listener della capability non vede il Bluetooth che cade: con la partita in corso il
        // collegamento si richiede da soli ogni 15 secondi. Legato a RESUMED e non a STARTED: a
        // schermo spento, o col quadrante di sistema in primo piano, l'activity puo' restare STARTED
        // ma nessuno guarda la riga, e le richieste sarebbero solo batteria. Fuori da RESUMED il
        // ciclo si ferma, e riparte dal primo onResume (che gia' chiede una volta). Stesso risparmio in
        // ambient: il ciclo gira ma non chiede, e il collegamento si richiede all'uscita dall'ambient.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    // Con dei punti da consegnare si guarda spesso: il ritorno del telefono non lo dice nessuno,
                    // e la coda aspettava anche mezzo minuto.
                    var atteso = 0L
                    do {
                        delay(INTERVALLO_CON_LA_CODA_MS)
                        atteso += INTERVALLO_CON_LA_CODA_MS
                    } while (atteso < INTERVALLO_VERIFICA_MS && viewModel.pendingCount.value == 0)
                    if (!ambient) {
                        viewModel.refreshConnectionSePartitaInCorso()
                        if (atteso >= INTERVALLO_VERIFICA_MS) {
                            viewModel.chiediLoStatoSeMaiArrivato()
                            recuperaLoStatoPerso()
                        }
                    }
                }
            }
        }
    }
}

/**
 * La frase di stato nella lingua dell'orologio.
 *
 * Fuori dalla schermata perche' il test delle lunghezze la chiama sulle risorse vere, in italiano e
 * in inglese: e' il solo modo di sapere che una frase entra nei 18 caratteri prima che la tagli il
 * quadrante tondo.
 */
internal fun Frase.testo(context: Context): String =
    when (this) {
        is Frase.Rifiutati -> context.getString(R.string.wear_status_rejected, n)
        is Frase.NonConsegnati -> context.getString(R.string.wear_status_not_delivered, n)
        is Frase.Invio -> context.getString(R.string.wear_status_sending, n)
        is Frase.InCoda -> context.getString(R.string.wear_status_queued, n)
        is Frase.Scollegato -> testoScollegato(context, alle)
        Frase.PartitaFinita -> context.getString(R.string.wear_match_over)
        Frase.TieniMeno -> context.getString(R.string.wear_hint_minus)
        Frase.TieniAnnulla -> context.getString(R.string.wear_hint_undo)
        Transitorio.NonConfermato -> context.getString(R.string.wear_status_not_confirmed)
        is Transitorio.Consegnati -> context.getString(R.string.wear_status_delivered, n)
        Transitorio.Chiusura -> context.getString(R.string.wear_status_closing)
        Transitorio.ChiusuraNonConfermata -> context.getString(R.string.wear_status_close_unconfirmed)
        Transitorio.CambioSport -> context.getString(R.string.wear_status_changing_sport)
        Transitorio.SportNonCambiato -> context.getString(R.string.wear_status_sport_unchanged)
        Transitorio.InAttesaDelTelefono -> context.getString(R.string.wear_status_phone_waiting)
    }

/** L'ora e' fissa a 24 ore, "18:42": la stessa larghezza in ogni lingua, dentro i 18 caratteri. */
private fun testoScollegato(
    context: Context,
    alle: Long?,
): String {
    if (alle == null) return context.getString(R.string.wear_status_offline)
    val ora = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(alle))
    return context.getString(R.string.wear_status_offline_at, ora)
}

/** Il colore del ruolo (status-error, status-warning, text-primary, text-secondary): ambra e rosso li distingue la parola. */
internal fun Tono.colore(): Int =
    when (this) {
        Tono.ROSSO -> R.color.status_error
        Tono.AMBRA -> R.color.status_warning
        Tono.CHIARO -> R.color.text_primary
        Tono.GRIGIO -> R.color.text_secondary
    }
