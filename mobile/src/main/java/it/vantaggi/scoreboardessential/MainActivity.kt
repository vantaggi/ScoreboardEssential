package it.vantaggi.scoreboardessential

import android.Manifest
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.TypefaceSpan
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AnimationUtils
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.doOnNextLayout
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.transition.ChangeBounds
import androidx.transition.TransitionManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import it.vantaggi.scoreboardessential.cartelli.AnelliView
import it.vantaggi.scoreboardessential.cartelli.Cartelli
import it.vantaggi.scoreboardessential.core.ClockMode
import it.vantaggi.scoreboardessential.core.DettaglioDelLato
import it.vantaggi.scoreboardessential.core.DeuceRule
import it.vantaggi.scoreboardessential.core.EtichettaSquadra
import it.vantaggi.scoreboardessential.core.ExportResult
import it.vantaggi.scoreboardessential.core.MatchSummarizer
import it.vantaggi.scoreboardessential.core.ReportLabels
import it.vantaggi.scoreboardessential.core.ScoreDisplay
import it.vantaggi.scoreboardessential.core.ScoringEvent
import it.vantaggi.scoreboardessential.core.SetFormat
import it.vantaggi.scoreboardessential.core.SportCapabilities
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.core.TabelloneInParole
import it.vantaggi.scoreboardessential.core.TeamInk
import it.vantaggi.scoreboardessential.core.VersoDelFoglio
import it.vantaggi.scoreboardessential.core.dettaglioDelLato
import it.vantaggi.scoreboardessential.core.inSuperTieBreak
import it.vantaggi.scoreboardessential.core.indiceDiChiServe
import it.vantaggi.scoreboardessential.core.siglaDiChiServe
import it.vantaggi.scoreboardessential.core.sigleDelleCoppie
import it.vantaggi.scoreboardessential.core.versoDelFoglio
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.domain.models.Formation
import it.vantaggi.scoreboardessential.domain.models.MatchEvent
import it.vantaggi.scoreboardessential.domain.models.MatchEventType
import it.vantaggi.scoreboardessential.padelelite.DirettaAzione
import it.vantaggi.scoreboardessential.padelelite.DirettaFase
import it.vantaggi.scoreboardessential.padelelite.DirettaIntent
import it.vantaggi.scoreboardessential.padelelite.ElencoDellaScelta
import it.vantaggi.scoreboardessential.padelelite.RemotePlayer
import it.vantaggi.scoreboardessential.padelelite.SceltaDallaDashboard
import it.vantaggi.scoreboardessential.padelelite.VoceDellaScelta
import it.vantaggi.scoreboardessential.padelelite.direttaLook
import it.vantaggi.scoreboardessential.shared.HapticFeedbackManager
import it.vantaggi.scoreboardessential.shared.cartelli.FoglioCheGira
import it.vantaggi.scoreboardessential.ui.InsetDividerDecoration
import it.vantaggi.scoreboardessential.ui.MatchSettingsActivity
import it.vantaggi.scoreboardessential.ui.onboarding.OnboardingActivity
import it.vantaggi.scoreboardessential.ui.scegliDaElenco
import it.vantaggi.scoreboardessential.ui.scegliLoSport
import it.vantaggi.scoreboardessential.ui.statistics.StatisticsActivity
import it.vantaggi.scoreboardessential.utils.Aspetto
import it.vantaggi.scoreboardessential.utils.ExportBlocked
import it.vantaggi.scoreboardessential.utils.MatchExportUtils
import it.vantaggi.scoreboardessential.utils.MatchReportUtils
import it.vantaggi.scoreboardessential.utils.MovimentoRidotto
import it.vantaggi.scoreboardessential.utils.TimeUtils
import it.vantaggi.scoreboardessential.utils.enableEdgeToEdgeConAspetto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import it.vantaggi.scoreboardessential.shared.R as SharedR

// Quanto scurisce la colonna di gioco a foglio PARTITA aperto: nero al 60%.
private const val SCRIM_ALPHA = 0.6f

// Un comando spento (ANNULLA senza niente da annullare) resta al suo posto, ma a 0,38.
private const val ALPHA_SPENTO = 0.38f

// Quanto resta un messaggio temporaneo nella striscia prima che torni il testo base.
private const val DURATA_MESSAGGIO_STRISCIA_MS = 3000L

// I token piu' larghi che il punteggio di uno sport puo' mostrare: in Anton "40" supera "AV". Con questi si
// misura il numero una volta sola, invece di ridimensionarlo a ogni punto.
internal val TOKEN_LARGHI_CALCIO = listOf("88")
internal val TOKEN_LARGHI_RACCHETTA = listOf("40", "AV", "PV")

// La dimensione a cui si misura il token; il risultato si scala linearmente.
private const val PROVA_DI_MISURA = 100f

// Dalla scala dei caratteri in su le due formazioni del foglio vanno una sotto l'altra.
private const val SCALA_SQUADRE_IMPILATE = 1.5f

// La larghezza dello schermo divisa per la scala del testo: sotto, un cognome lungo si spezza in mezza colonna.
private const val LARGHEZZA_PER_AFFIANCARE = 260f

// Il tempo piu' lungo che il pulsante del cronometro mostra: oltre i 99 minuti le cifre diventano sei.
private const val TEMPO_PIU_LUNGO = "100:00"

/**
 * La larghezza minima del pulsante del tempo: quella che ha con il tempo piu' lungo, padding e
 * icona compresi. Cosi' passando i 99 minuti il pulsante non si allarga e non sposta il portiere
 * e il resto della barra. Si misura con il pennello del pulsante, che ha gia' la dimensione e i
 * caratteri di sistema di adesso.
 */
internal fun larghezzaMinimaDelTempo(pulsante: MaterialButton): Int {
    val testo = Math.ceil(pulsante.paint.measureText(TEMPO_PIU_LUNGO).toDouble()).toInt()
    return testo + pulsante.paddingLeft + pulsante.paddingRight + pulsante.iconSize + pulsante.iconPadding
}

// Il secondo argomento di VibrationEffect.createWaveform: -1 e' "suona una volta e basta".
private const val NON_RIPETERE = -1

/** Se il registro del foglio era aperto quando la schermata si e' ricreata (tema, lingua). */
private const val STATO_REGISTRO_APERTO = "registro_aperto"

private const val STATO_FOGLIO_APERTO_DA_SOLO = "foglio_aperto_da_solo"

// Dalla scala dei caratteri in su il valore di una regola va sotto il suo nome: accanto spezzerebbe le parole.
private const val SCALA_VALORE_SOTTO = 1.3f

// Rientrando nell'app il numero e' gia' giusto: i fogli non girano per i primi momenti, come al polso.
private const val GUARDIA_DEL_RIENTRO_MS = 500L

class MainActivity :
    AppCompatActivity(),
    SelectScorerDialogFragment.ScorerDialogListener {
    // Il motore e' del processo, non della schermata (ScoreboardEssentialApplication.motore): chiusa questa
    // Activity il motore resta, se c'e' una partita, a servire l'orologio.
    private val viewModel: MainViewModel by lazy { (application as ScoreboardEssentialApplication).motore() }

    // Core view references
    private lateinit var team1ScoreTextView: TextView
    private lateinit var team2ScoreTextView: TextView
    private lateinit var matchPeriodTextView: TextView
    private lateinit var team1Zone: MaterialCardView
    private lateinit var team2Zone: MaterialCardView
    private lateinit var keeperTimerTextView: TextView
    private lateinit var keeperSlot: MaterialCardView
    private lateinit var keeperTimerLabel: TextView

    // La dimensione del conto del portiere com'e' nel layout: CAMBIO la riduce, il conto la ripristina.
    private var dimensioneDelConto = 0f
    private lateinit var timerStartButton: MaterialButton
    private lateinit var undoGoalButton: Button
    private lateinit var lastActionStrip: View
    private lateinit var lastActionText: TextView

    // Vero mentre la striscia mostra un messaggio di 3 secondi: il testo base aspetta la fine.
    private var messaggioInStriscia = false
    private val fineMessaggioInStriscia =
        Runnable {
            messaggioInStriscia = false
            aggiornaStriscia()
        }

    // Sezioni che compaiono o spariscono a seconda dello sport
    private lateinit var rostersCard: View

    // Il foglio PARTITA: parte nascosto, si apre con il pulsante della barra.
    private lateinit var matchSheet: BottomSheetBehavior<View>
    private lateinit var chiudiConIndietro: OnBackPressedCallback

    // L'ultima configurazione osservata. Il countdown del portiere e l'annulla hanno un LiveData
    // proprio che potrebbe riaccenderli dopo il gating, quindi devono poterla riconsultare.
    private var capabilities: SportCapabilities? = null

    // New view references for refactored layout
    private lateinit var team1NameTextView: TextView
    private lateinit var team2NameTextView: TextView

    // Team roster recycler views
    private lateinit var team1RosterRecyclerView: RecyclerView
    private lateinit var team2RosterRecyclerView: RecyclerView
    private lateinit var matchLogRecyclerView: RecyclerView

    // Adapters
    private lateinit var team1RosterAdapter: TeamRosterAdapter
    private lateinit var team2RosterAdapter: TeamRosterAdapter
    private lateinit var matchLogAdapter: MatchLogAdapter

    /** Il registro mostra tutte le righe. Chiuso il foglio torna corto: chi lo riapre cerca i comandi o l'ultima azione. */
    private var registroAperto = false

    private var vibrator: Vibrator? = null

    // L'istante dell'ultimo tocco su ANNULLA accettato, per ignorare il rimbalzo del dito.
    private var ultimoToccoAnnulla: Long? = null

    // I due fogli della partita (cartelli): girano quando cambia la loro faccia. Il verso lo dice il confronto dei
    // due tabelloni (versoDelFoglio), tranne quando chi tocca annulla: allora tutto torna indietro.
    private lateinit var foglio1: FoglioCheGira
    private lateinit var foglio2: FoglioCheGira
    private lateinit var cartelli: Cartelli
    private var annullando = false
    private var displayASchermo: ScoreDisplay? = null
    private var esitoApparsoA = 0L

    // Finche' non si guarda il tabellone i fogli non girano: fino a mezzo secondo dopo il rientro (Long.MAX_VALUE = mai).
    private var fogliFermiFinoA = Long.MAX_VALUE

    private val requestPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { isGranted: Boolean ->
            if (!isGranted) {
                snackbarSopraLaStriscia(getString(R.string.notification_permission_required), Snackbar.LENGTH_LONG).show()
            }
        }

    // Il benvenuto torna con OK quando si tocca "Prepara la partita": il foglio si apre da solo, una volta. Con Salta no.
    private val benvenutoLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { risultato ->
            contenuto.visibility = View.VISIBLE
            if (risultato.resultCode != RESULT_OK) return@registerForActivityResult
            foglioApertoDaSolo = true
            apriIlFoglioDallAlto()
        }

    private val contenuto: View get() = findViewById(android.R.id.content)

    // Il foglio l'ha aperto il benvenuto: finche' resta aperto il suo comando in alto dice "Salta" e non "Chiudi".
    private var foglioApertoDaSolo = false

    // La Serata torna con OK quando l'utente preme "Inizia la partita": le coppie composte diventano le rose.
    private val serataLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { risultato ->
            if (risultato.resultCode != RESULT_OK) return@registerForActivityResult
            val messaggio =
                when (viewModel.avviaPartitaDellaSerata()) {
                    EsitoAvvioSerata.AVVIATA -> {
                        matchSheet.state = BottomSheetBehavior.STATE_HIDDEN
                        val numero = viewModel.serataInCorso()?.numeroDellaProssima ?: 1
                        getString(R.string.serata_started, numero)
                    }

                    // Rimandato dal ripristino: se poi parte, le rose cambiano; se no, niente da dire.
                    EsitoAvvioSerata.RIMANDATA -> {
                        null
                    }

                    EsitoAvvioSerata.PARTITA_IN_CORSO -> {
                        getString(R.string.serata_cannot_start)
                    }

                    EsitoAvvioSerata.SPORT_NON_AMMESSO -> {
                        getString(R.string.serata_wrong_sport)
                    }

                    EsitoAvvioSerata.NESSUNA_BOZZA -> {
                        getString(R.string.serata_no_pairs)
                    }
                }
            if (messaggio != null) snackbarSopraLaStriscia(messaggio, Snackbar.LENGTH_LONG).show()
            aggiornaLaSerata()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registroAperto = savedInstanceState?.getBoolean(STATO_REGISTRO_APERTO) == true
        foglioApertoDaSolo = savedInstanceState?.getBoolean(STATO_FOGLIO_APERTO_DA_SOLO) == true
        // La lingua non si applica piu' qui ma per tutta l'app (vedi LocaleHelper): resta solo
        // da recuperare, una volta, la scelta fatta con la versione precedente.
        it.vantaggi.scoreboardessential.utils.LocaleHelper
            .migrateLegacyChoice(this)
        enableEdgeToEdgeConAspetto(sulNero = true)

        setContentView(R.layout.activity_main)

        // Edge-to-edge: gli insets di sistema diventano padding della sola colonna di gioco. Sul
        // contenitore radice NO: BottomSheetBehavior posiziona il foglio su parent.getHeight() e lo
        // misura togliendo il padding del genitore, quindi il fondo del foglio finiva sotto la barra
        // di navigazione. Il foglio gestisce i suoi con padding*SystemWindowInsets.
        val colonna = findViewById<View>(R.id.scoreboard_live)
        val paddingIniziale = intArrayOf(colonna.paddingLeft, colonna.paddingTop, colonna.paddingRight, colonna.paddingBottom)
        ViewCompat.setOnApplyWindowInsetsListener(colonna) { view, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(
                paddingIniziale[0] + bars.left,
                paddingIniziale[1] + bars.top,
                paddingIniziale[2] + bars.right,
                paddingIniziale[3] + bars.bottom,
            )
            // Non consumati: il foglio, fratello della colonna, deve riceverli a sua volta.
            windowInsets
        }

        // Il foglio sale fin sotto la barra di stato, ma il behavior non ne sposta il contenuto: l'inset in
        // alto diventa padding del foglio e non del dettaglio, cosi' anche scorrendo i testi si fermano sotto
        // l'ora e le icone di sistema. Lo ascolta il dettaglio perche' il listener del foglio e' del behavior,
        // che pero' in alto lascia il padding che trova.
        val foglio = findViewById<View>(R.id.match_sheet)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.scoreboard_details)) { _, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            foglio.setPadding(foglio.paddingLeft, bars.top, foglio.paddingRight, foglio.paddingBottom)
            windowInsets
        }

        vibrator =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager =
                    getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vibratorManager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as Vibrator
            }

        // Al primo avvio arriva il benvenuto: fino al suo ritorno il tabellone non si vede, se no lampeggia uno 0-0.
        if (!viewModel.benvenutoFatto()) contenuto.visibility = View.INVISIBLE

        initializeViews()
        setupRecyclerViews()
        viewModel.rileggiLaLingua()
        observeViewModel()
        setupImprovedViews() // Call new setup method
        requestNotificationPermission()
        // Aperta dalla notifica fissa della diretta (D-3): il foglio PARTITA, ed eventualmente la conferma di interruzione.
        gestisciLIntentDellaDiretta(intent, ricreata = savedInstanceState != null)

        lifecycleScope.launch {
            delay(2000) // Aspetta che il servizio si registri

            // Prima si riallinea lo stato, cosi' l'icona in barra dice il vero. Niente toast: a ogni
            // rotazione ricompariva "Wear OS Not Connected", e lo stato lo mostra gia' l'icona
            // tramite isWearConnected.
            viewModel.ricontrollaLOrologio()
            val testResult = viewModel.connectionManager.testConnection()
            if (testResult) {
                Log.d("ConnectionTest", "✅ CONNECTION TEST PASSED")
            } else {
                Log.e("ConnectionTest", "❌ CONNECTION TEST FAILED")
            }
        }

        // Se il Bluetooth cade col tabellone davanti non lo dice nessuno: senza ricontrollare, la spunta
        // sull'orologio resterebbe li' fino al prossimo ritorno sulla schermata.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(INTERVALLO_VERIFICA_OROLOGIO_MS)
                    viewModel.ricontrollaLOrologio()
                }
            }
        }
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        // Ricreata durante l'animazione, BottomSheetBehavior ripristina STATE_COLLAPSED anche con
        // skipCollapsed: resterebbe una striscia di foglio sopra le zone da toccare. Il foglio non
        // ha una posizione intermedia, quindi si riporta a nascosto.
        if (matchSheet.state == BottomSheetBehavior.STATE_COLLAPSED) {
            matchSheet.state = BottomSheetBehavior.STATE_HIDDEN
        }
        // Lo stato ripristinato del foglio non passa dai callback del behavior: senza questo,
        // dopo una ricreazione a foglio aperto indietro uscirebbe dall'app invece di chiuderlo, e
        // la colonna resterebbe raggiungibile (o nascosta) da TalkBack come prima della ricreazione.
        allineaAlFoglio(matchSheet.state)
    }

    override fun onResume() {
        super.onResume()
        // Il Bluetooth puo' essere caduto mentre l'app era in secondo piano, e nessun listener lo
        // segnala: senza questo l'icona dell'orologio restava "collegato".
        viewModel.ricontrollaLOrologio()
        // La Serata scrive la sua bozza senza passare dal ViewModel: tornando qui l'orologio la rivede.
        viewModel.pubblicaCoppie()
        if (::matchSheet.isInitialized) {
            aggiornaLaSerata()
            // L'accesso e il gruppo si cambiano in un'altra schermata: il ruolo si rilegge al ritorno.
            aggiornaLaDiretta()
        }
        // Anche il gruppo si sceglie altrove: la rosa si rilegge in sottofondo, e "Aggiungi" la trova pronta.
        viewModel.preparaLaRosaDelGruppo()
        // Una partita cominciata dal polso a schermo spento non ha potuto avviare il servizio in primo piano
        // (il sistema lo consente solo a un'app visibile): ora che siamo visibili si riprova.
        viewModel.sincronizzaServizioPartita()
    }

    override fun onDestroy() {
        // Il ritorno al testo base dopo 3 secondi e' accodato sulla vista: non deve sopravvivere
        // all'Activity e tenerla in vita fino alla sua scadenza.
        if (::lastActionText.isInitialized) lastActionText.removeCallbacks(fineMessaggioInStriscia)
        // Chiusa da chi gioca (non ruotata, non distrutta dal sistema) a partita ferma: il motore non serve a
        // nessuno e si lascia andare, come prima. Con una partita in corso resta, e continua a rispondere al polso.
        if (isFinishing && !isChangingConfigurations && !viewModel.partitaInCorso()) {
            (application as ScoreboardEssentialApplication).liberaIlMotore()
        }
        super.onDestroy()
    }

    private fun initializeViews() {
        // Core views
        team1ScoreTextView = findViewById(R.id.team1_score_textview)
        team2ScoreTextView = findViewById(R.id.team2_score_textview)
        foglio1 = findViewById(R.id.team1_foglio)
        foglio2 = findViewById(R.id.team2_foglio)
        // Il contesto e' quello del foglio: ha sopra l'overlay del gioco, sempre sul nero.
        cartelli = Cartelli(foglio1.context)
        matchPeriodTextView = findViewById(R.id.match_period_textview)
        // Il testo della vittoria accorcia il nome in base alla larghezza: quando la barra prende la
        // sua misura (la prima volta arriva dopo il primo bind) il testo si riscrive.
        matchPeriodTextView.addOnLayoutChangeListener { _, sinistra, _, destra, _, vecchiaSinistra, _, vecchiaDestra, _ ->
            if (destra - sinistra != vecchiaDestra - vecchiaSinistra) viewModel.scoreDisplay.value?.let(::bindPeriod)
        }
        team1Zone = findViewById(R.id.team1_add_button_card)
        team2Zone = findViewById(R.id.team2_add_button_card)
        keeperTimerTextView = findViewById(R.id.keeper_timer_textview)
        keeperSlot = findViewById(R.id.keeper_slot)
        keeperTimerLabel = findViewById(R.id.keeper_timer_label)
        dimensioneDelConto = keeperTimerTextView.textSize
        keeperTimerTextView.minWidth = kotlin.math.ceil(larghezzaDelContoPiuLargo()).toInt()
        timerStartButton = findViewById(R.id.timer_start_button)
        timerStartButton.minWidth = larghezzaMinimaDelTempo(timerStartButton)
        undoGoalButton = findViewById(R.id.undo_goal_button)
        lastActionStrip = findViewById(R.id.last_action_strip)
        lastActionText = findViewById(R.id.last_action_text)
        rostersCard = findViewById(R.id.rosters_card)

        // New Views
        team1NameTextView = findViewById(R.id.team1_name_textview)
        team2NameTextView = findViewById(R.id.team2_name_textview)

        // Roster RecyclerViews
        team1RosterRecyclerView = findViewById(R.id.team1_roster_recyclerview)
        team2RosterRecyclerView = findViewById(R.id.team2_roster_recyclerview)
        matchLogRecyclerView = findViewById(R.id.match_log_recyclerview)

        impilaLeSquadre(findViewById(R.id.rosters_row), resources.configuration.fontScale, resources.configuration.screenWidthDp)
        // Una sotto l'altra le rose non stanno piu' tutte all'asta: solo la prima ha gli anelli.
        if (findViewById<LinearLayout>(R.id.rosters_row).orientation == LinearLayout.VERTICAL) {
            findViewById<AnelliView>(R.id.anelli_delle_rose).fogli = 1
        }
    }

    private fun setupRecyclerViews() {
        team1RosterAdapter =
            TeamRosterAdapter { playerWithRoles -> toccaChiGioca(playerWithRoles, 1) }
        team1RosterRecyclerView.apply {
            adapter = team1RosterAdapter
            layoutManager = LinearLayoutManager(this@MainActivity)
            addItemDecoration(InsetDividerDecoration(this@MainActivity, 0))
        }

        team2RosterAdapter =
            TeamRosterAdapter { playerWithRoles -> toccaChiGioca(playerWithRoles, 2) }
        team2RosterRecyclerView.apply {
            adapter = team2RosterAdapter
            layoutManager = LinearLayoutManager(this@MainActivity)
            addItemDecoration(InsetDividerDecoration(this@MainActivity, 0))
        }

        matchLogAdapter = MatchLogAdapter { evento -> apriAttribuzione(evento) }
        matchLogRecyclerView.apply {
            adapter = matchLogAdapter
            layoutManager = LinearLayoutManager(this@MainActivity)
            addItemDecoration(InsetDividerDecoration(this@MainActivity, 0))
        }
    }

    private fun observeViewModel() {
        // Lo stato della diretta (D-2) aggiorna il gruppo del foglio; con la funzione spenta non emette mai altro che "spenta".
        lifecycleScope.launch { viewModel.direttaStato.collect { aggiornaLaDiretta() } }
        // Anche lo stato della chiusura finale, del servizio in primo piano e il ruolo riletto all'avvio (D-3) ridisegnano il gruppo.
        lifecycleScope.launch { viewModel.direttaChiusura.collect { aggiornaLaDiretta() } }
        lifecycleScope.launch { viewModel.direttaServizio.collect { aggiornaLaDiretta() } }
        lifecycleScope.launch { viewModel.ruoloDirettaAggiornato.collect { aggiornaLaDiretta() } }
        // Il punteggio a schermo viene dalle regole dello sport, non dagli interi: per il calcio
        // e' la stessa cifra di prima, per gli sport a set e' "40"/"AV" con il dettaglio dei set
        // sotto. La schermata non sa che sport si sta giocando.
        viewModel.scoreDisplay.observe(this) { display ->
            mostraIFogli(display)
            aggiornaDescrizioni()
            aggiornaSchermoAcceso()
            aggiornaStriscia()
            aggiornaIlFoglio()
        }

        // A fine game, per qualche secondo, le sigle di chi serve adesso al posto dei pallini.
        viewModel.fineGame.observe(this) {
            val display = viewModel.scoreDisplay.value ?: return@observe
            // Se il nome della coppia sono le sue sigle, chi batte e' gia' segnato li' dentro.
            val nome = if (display.servingSide == 2) viewModel.team2Name.value else viewModel.team1Name.value
            if (sigleNelNome(display.servingSide ?: return@observe, nome.orEmpty(), rose()) != null) return@observe
            val sigla = siglaDiChiServe(display, rose()[0], rose()[1]) ?: return@observe
            mostraChiServe(findViewById(android.R.id.content), display.servingSide ?: return@observe, sigla)
        }

        viewModel.team1Name.observe(this) { name ->
            mostraNomeSquadra(findViewById(R.id.team1_name_container), team1NameTextView, name)
            // Il servente nella barra e "Vince ..." portano il nome: rinominare li riscrive.
            viewModel.scoreDisplay.value?.let(::riscriviINomi)
            aggiornaDescrizioni()
            aggiornaStriscia()
            aggiornaLeCoppie()
        }

        viewModel.team2Name.observe(this) { name ->
            mostraNomeSquadra(findViewById(R.id.team2_name_container), team2NameTextView, name)
            viewModel.scoreDisplay.value?.let(::riscriviINomi)
            aggiornaDescrizioni()
            aggiornaStriscia()
            aggiornaLeCoppie()
        }

        // Rose e coppie portano il nome scelto; senza, "Squadra 1": le sigle ripeterebbero i giocatori li' sotto.
        viewModel.team1ChosenName.observe(this) { nome ->
            intitolaLaSquadra(R.id.team1_roster_label, nome, R.string.label_team_1)
        }
        viewModel.team2ChosenName.observe(this) { nome ->
            intitolaLaSquadra(R.id.team2_roster_label, nome, R.string.label_team_2)
        }

        viewModel.team1Color.observe(this) { color ->
            aggiornaZona(1, color)
            dipingiLaRosa(findViewById(R.id.team1_roster_sheet), team1RosterAdapter, 1, color)
            matchLogAdapter.team1Color = color
            matchLogAdapter.notifyDataSetChanged()
        }

        viewModel.team2Color.observe(this) { color ->
            aggiornaZona(2, color)
            dipingiLaRosa(findViewById(R.id.team2_roster_sheet), team2RosterAdapter, 2, color)
            matchLogAdapter.team2Color = color
            matchLogAdapter.notifyDataSetChanged()
        }

        viewModel.matchTimerValue.observe(this) { timeInMillis ->
            updateTimerTextView(timeInMillis)
            if (viewModel.inPreparazione() != inPreparazione) {
                aggiornaIlFoglio()
                aggiornaStriscia()
            }
        }

        viewModel.keeperTimerValue.observe(this) { timeInMillis ->
            updateKeeperTimerTextView(timeInMillis)
        }

        viewModel.keeperAttivo.observe(this) {
            mostraSlotPortiere()
            aggiornaLeCoppie()
            aggiornaLeRegole()
        }

        // Il colore del conto dipende anche dal fatto che corra: si riscrive al cambio di stato.
        viewModel.isKeeperTimerRunning.observe(this) {
            updateKeeperTimerTextView(viewModel.keeperTimerValue.value ?: 0L)
        }

        // SCADUTO viene dall'evento di scadenza e dura fino al tocco o all'azzeramento.
        viewModel.isKeeperTimerExpired.observe(this) {
            updateKeeperTimerTextView(viewModel.keeperTimerValue.value ?: 0L)
        }

        viewModel.team1Players.observe(this) { players ->
            aggiornaLeCoppie()
            // La proposta di chi serve porta le sigle dei giocatori.
            aggiornaStriscia()
            aggiornaLeRegole()
        }

        viewModel.team2Players.observe(this) { players ->
            aggiornaLeCoppie()
            aggiornaStriscia()
            aggiornaLeRegole()
        }

        // La notizia dell'orologio e' uno stato: il badge e la card restano finche' non c'e' una
        // partita nuova, anche dopo una ricreazione. Il riepilogo dei punti entrati sta nella
        // striscia per 3 secondi, una volta sola (takeWatchSummary): una Snackbar copriva le zone +.
        viewModel.watchNotice.observe(this) { notizia ->
            aggiornaIconaOrologio()
            findViewById<View>(R.id.watch_notice_card).visibility =
                if (notizia is WatchNotice.Rejected) View.VISIBLE else View.GONE
            viewModel.takeWatchSummary()?.let { punti ->
                mostraMessaggioInStriscia(resources.getQuantityString(R.plurals.strip_msg_from_watch, punti, punti))
            }
        }

        viewModel.sportChangeRejected.observe(this) {
            // @string/sport_change_blocked era dichiarata e mai usata: era un debito registrato
            // nel piano. Ora ha il suo caso -- l'unico punto dell'app in cui un cambio sport puo'
            // essere chiesto da qualcuno che non vede la guardia.
            snackbarSopraLaStriscia(getString(R.string.sport_change_blocked), Snackbar.LENGTH_LONG).show()
        }

        // Il registro a schermo ha una riga per game nel padel e nel tennis: la striscia e lo schermo
        // acceso leggono invece le righe dei punti, che stanno in matchEvents.
        viewModel.registroDelFoglio.observe(this) { righe ->
            mostraIlRegistro(righe)
            // Vuoto dove non si attribuisce il marcatore: le righe non hanno un giocatore.
            val gol =
                righe
                    .filter { it.type == MatchEventType.SCORE }
                    .mapNotNull { it.playerId }
                    .groupingBy { it }
                    .eachCount()
            team1RosterAdapter.gol = gol
            team2RosterAdapter.gol = gol
        }

        viewModel.matchEvents.observe(this) {
            aggiornaSchermoAcceso()
            aggiornaStriscia()
        }

        // Lo stato si legge dal glifo e dal colore del tempo, non da una parola che cambia larghezza.
        viewModel.isMatchTimerRunning.observe(this) { isRunning ->
            timerStartButton.setIconResource(if (isRunning) R.drawable.ic_pause else R.drawable.ic_play_arrow)
            timerStartButton.setTextColor(
                ContextCompat.getColor(foglio1.context, if (isRunning) R.color.text_on_watch else R.color.text_secondary),
            )
            ViewCompat.setStateDescription(
                timerStartButton,
                getString(if (isRunning) R.string.timer_state_running else R.string.timer_state_stopped),
            )
            aggiornaIlFoglio()
            aggiornaStriscia()
        }

        viewModel.isWearConnected.observe(this) { aggiornaIconaOrologio() }

        viewModel.shareMatchReportData.observe(this) { data ->
            // Letto qui, sul thread principale, prima di passare al thread di I/O.
            val attributesScorer = viewModel.sportCapabilities.value?.attributesScorer == true
            lifecycleScope.launch(Dispatchers.IO) {
                val shareIntent = MatchReportUtils.generateAndGetShareIntent(this@MainActivity, data, attributesScorer)
                withContext(Dispatchers.Main) {
                    if (shareIntent == null) {
                        Toast.makeText(this@MainActivity, R.string.report_pdf_failed, Toast.LENGTH_LONG).show()
                    } else {
                        startActivity(Intent.createChooser(shareIntent, getString(R.string.share_match_results)))
                    }
                }
            }
        }

        viewModel.showOnboarding.observe(this) {
            benvenutoLauncher.launch(Intent(this, OnboardingActivity::class.java))
        }

        viewModel.canUndo.observe(this) {
            refreshUndoButtonState()
            // Il registro non vuoto e' anche il lucchetto dello scambio delle coppie.
            aggiornaLeCoppie()
            aggiornaIlFoglio()
        }

        viewModel.sportCapabilities.observe(this) { sportCapabilities ->
            applyCapabilities(sportCapabilities)
        }

        viewModel.serviceBindingStatus.observe(this) { isBound ->
            timerStartButton.isEnabled = isBound
            timerStartButton.alpha = if (isBound) 1.0f else 0.5f

            findViewById<Button>(R.id.sheet_reset_timer_button).apply {
                isEnabled = isBound
                alpha = if (isBound) 1.0f else 0.5f
            }
        }
    }

    /** Lo slot del portiere c'e' dove lo sport lo prevede e finche' la durata non e' spenta (0) nelle impostazioni. */
    private fun mostraSlotPortiere() {
        findViewById<View>(R.id.keeper_slot).visibility = if (siGiraInPorta()) View.VISIBLE else View.GONE
    }

    private fun siGiraInPorta(): Boolean = capabilities?.hasAuxCountdown == true && (viewModel.keeperAttivo.value ?: true)

    /**
     * Accende e spegne le sezioni in base a cosa lo sport prevede. Nessun `when` sullo sport:
     * l'unica cosa che questa schermata sa e' quali capacita' le servono.
     *
     * E' l'UNICO punto in cui una vista della colonna di gioco cambia visibilita': succede al
     * cambio sport, che a partita iniziata la guardia blocca. Durante la partita niente cambia
     * misura (vedi content_scoreboard_live).
     */
    private fun applyCapabilities(sportCapabilities: SportCapabilities) {
        capabilities = sportCapabilities
        // Negli sport a set sottrarre un punto non e' un'operazione definita: il comando annulla
        // l'ultima azione, qualunque lato l'abbia segnata. Quindi i due -1 ai bordi della riga dei
        // nomi spariscono: lasciarli sarebbe peggio, perche' un comando accanto al nome di una
        // squadra si legge "togli un punto A QUESTA squadra" mentre annullerebbe e basta. Al loro
        // posto resta l'unico annullamento che c'e' gia', quello della striscia. Per lo stesso
        // motivo negli sport a set compare il dettaglio (game, set) sotto i numeri.
        val sportASet = sportCapabilities.decrementIsUndo
        mostraMenoUnoODettaglio(findViewById(R.id.score_row), sportASet)
        mostraGliSlotDelServizio(findViewById(R.id.score_row), sportASet)

        // Il tempo e il portiere sono slot della barra: senza cronometro spariscono e il testo del
        // periodo (che fa da molla) prende il loro posto. L'ingranaggio e il reset non sono piu' in
        // barra: stanno nel foglio, dove il reset segue lo stesso cronometro.
        val orologioVisibile = sportCapabilities.clock != ClockMode.NONE
        timerStartButton.visibility = if (orologioVisibile) View.VISIBLE else View.GONE
        mostraSlotPortiere()
        // Le rose restano in ogni sport: nel padel e nel tennis sono l'unico posto dove si
        // assegnano i giocatori ai lati, e senza di loro l'export verso Padel Elite (4 giocatori,
        // 2 per lato) e l'ordine di servizio per nome erano impossibili. Legarle alle formazioni le
        // spegneva insieme a loro, che invece sono davvero solo del calcio. Le coppie seguono i
        // giocatori per lato: ci sono nel padel e nel tennis in doppio, non nel calcio.
        rostersCard.visibility = View.VISIBLE
        aggiornaLeCoppie()
        aggiornaLaSerata()
        aggiornaLaDiretta()
        refreshUndoButtonState()
        // Negli sport senza marcatore non esistono gol: il dialogo e il registro parlano di punti, e
        // le righe del registro smettono di offrire un marcatore da scegliere.
        matchLogAdapter.attribuisceMarcatore = sportCapabilities.attributesScorer
        matchLogAdapter.notifyDataSetChanged()
        aggiornaDescrizioni()
        aggiornaStriscia()
        aggiornaIlFoglio()
        dimensionaINumeri(if (sportASet) TOKEN_LARGHI_RACCHETTA else TOKEN_LARGHI_CALCIO)
    }

    /**
     * Il gruppo Serata del foglio: c'e' solo negli sport a coppie (padel, tennis). Dice se la serata c'e' e
     * quanti sono; il comando la apre (la crea al primo tocco sui presenti).
     */
    private fun aggiornaLaSerata() {
        findViewById<View>(R.id.serata_card).visibility = if (viewModel.sportDellaSerata()) View.VISIBLE else View.GONE
        val serata = viewModel.serataInCorso()
        val riassunto = findViewById<TextView>(R.id.serata_summary)
        val comando = findViewById<MaterialButton>(R.id.serata_open_button)
        if (serata == null || serata.presenti.isEmpty()) {
            riassunto.text = getString(R.string.serata_sheet_none)
            comando.setText(R.string.serata_sheet_new)
        } else {
            riassunto.text =
                resources.getQuantityString(R.plurals.serata_sheet_summary, serata.presenti.size, serata.presenti.size, serata.giocate.size)
            comando.setText(R.string.serata_sheet_open)
        }
        mostraIComandiDellaPartita()
    }

    /**
     * Il gruppo Diretta del foglio (D-2): c'e' solo dove si puo' trasmettere (funzione accesa, accesso, gruppo
     * con ruolo owner o admin, padel), o finche' una diretta ha uno stato da dire. L'interruttore segue lo
     * stato; lo stato si dice in parole con un'icona (in diretta, non trasmette col motivo, spenta, chiusa).
     */
    private fun aggiornaLaDiretta() {
        val stato = viewModel.direttaStato.value
        val visibile = viewModel.direttaDisponibile() || stato.fase != DirettaFase.SPENTA
        findViewById<View>(R.id.diretta_card).visibility = if (visibile) View.VISIBLE else View.GONE
        mostraIComandiDellaPartita()
        if (!visibile) return
        val interruttore = findViewById<MaterialSwitch>(R.id.diretta_switch)
        // Allineare l'interruttore allo stato non deve accendere ne' spegnere niente: il listener esce mentre si imposta.
        interruttore.setOnCheckedChangeListener(null)
        interruttore.isChecked = stato.fase == DirettaFase.IN_CORSO || stato.fase == DirettaFase.IN_ATTESA
        interruttore.setOnCheckedChangeListener { _, acceso -> if (acceso) accendiLaDiretta() else chiediDiSpegnereLaDiretta() }
        val riga = findViewById<View>(R.id.diretta_status_row)
        val aspetto = direttaLook(this, stato, viewModel.direttaChiusura.value, viewModel.direttaServizio.value)
        riga.visibility = if (aspetto == null) View.GONE else View.VISIBLE
        if (aspetto != null) {
            findViewById<TextView>(R.id.diretta_status_text).text = aspetto.text
            findViewById<ImageView>(R.id.diretta_status_icon).apply {
                setImageResource(aspetto.icon)
                imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this@MainActivity, aspetto.tint))
            }
        }
    }

    private fun accendiLaDiretta() {
        if (!viewModel.accendiLaDiretta()) {
            // Gia' chiusa per questa partita (la chiusura e' definitiva anche sul server): resta spenta e lo dice.
            aggiornaLaDiretta()
            val messaggio =
                when {
                    !viewModel.direttaDisponibile() -> R.string.diretta_unavailable
                    viewModel.partitaSenzaIdentificativo() -> R.string.diretta_unavailable_old_match
                    else -> R.string.diretta_cannot_reopen
                }
            Snackbar.make(findViewById(R.id.diretta_card), messaggio, Snackbar.LENGTH_LONG).show()
        }
    }

    /**
     * La notifica fissa della diretta (D-3) apre l'app: il tocco porta al foglio PARTITA, dove sta il gruppo Diretta;
     * «Interrompi diretta» ci porta e mostra la stessa conferma dell'interruttore (una notifica non puo' mostrare un
     * dialogo). Se la diretta intanto si e' chiusa non c'e' niente da chiedere: si apre solo il foglio.
     */
    private fun gestisciLIntentDellaDiretta(
        intent: Intent?,
        ricreata: Boolean = false,
    ) {
        val azione = DirettaIntent.azioneDaEseguire(intent, ricreata)
        DirettaIntent.consuma(intent)
        if (azione == null) return
        apriIlFoglioDallAlto()
        if (azione == DirettaAzione.INTERROMPI && viewModel.direttaAccesa()) chiediDiSpegnereLaDiretta()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        gestisciLIntentDellaDiretta(intent)
    }

    /** Spegnere chiude la diretta per questa partita e non si puo' disfare: si chiede, e "Continua" lascia l'interruttore acceso. */
    private fun chiediDiSpegnereLaDiretta() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.diretta_stop_title)
            .setMessage(R.string.diretta_stop_message)
            .setPositiveButton(R.string.diretta_stop_confirm) { _, _ -> viewModel.spegniLaDiretta() }
            .setNegativeButton(R.string.diretta_stop_keep) { _, _ -> aggiornaLaDiretta() }
            .setOnCancelListener { aggiornaLaDiretta() }
            .show()
    }

    /** Apre la Serata; con una partita in corso e' di sola lettura. */
    private fun apriLaSerata(inCorso: Boolean = viewModel.partitaInCorso()) {
        serataLauncher.launch(Intent(this, SerataActivity::class.java).putExtra(SerataActivity.EXTRA_PARTITA_IN_CORSO, inCorso))
    }

    /**
     * I posti delle coppie seguono le capacita' (giocatori per lato), le rose e il registro: lo scambio
     * si spegne dal primo punto, come l'ordine di servizio che non cambia a partita iniziata.
     */
    private fun aggiornaLeCoppie() {
        val rosa1 = viewModel.team1Players.value.orEmpty()
        val rosa2 = viewModel.team2Players.value.orEmpty()
        mostraLeCoppie(
            findViewById(R.id.scoreboard_details),
            capabilities?.playersPerSide,
            listOf(rosa1.map { it.player.playerName }, rosa2.map { it.player.playerName }),
            listOf(
                viewModel.team1Name.value ?: getString(R.string.label_team_1),
                viewModel.team2Name.value ?: getString(R.string.label_team_2),
            ),
            viewModel.canUndo.value == true,
        )
        // Nei posti numerati stanno i primi due: sotto resta solo chi e' in piu'.
        val inCoppia = capabilities?.playersPerSide == 2
        // Chi gira in porta non ha un posto suo: ruoli e modulo solo nel calcio col portiere fisso (scelta di Cioti, 30 dicembre 2026).
        val conIRuoli = capabilities?.hasFormations == true && !siGiraInPorta()
        listOf(rosa1 to team1RosterAdapter, rosa2 to team2RosterAdapter).forEachIndexed { indice, (rosa, adapter) ->
            adapter.mostraIRuoli = conIRuoli
            adapter.submitList(
                when {
                    inCoppia -> rosa.drop(2)
                    conIRuoli -> Formation.dallaPorta(rosa)
                    else -> rosa
                },
            )
            findViewById<TextView>(if (indice == 0) R.id.team1_formation else R.id.team2_formation).apply {
                text = if (conIRuoli) Formation.modulo(rosa) else null
                isVisible = text.isNotEmpty()
            }
            for (posto in 1..2) {
                val giocatore = rosa.getOrNull(posto - 1)
                findViewById<View>(slotId(indice + 1, posto)).setOnClickListener {
                    when {
                        siScrivonoINomi() -> apriINomi(indice + 1, posto)
                        giocatore == null -> showAddPlayerToTeamDialog(indice + 1)
                        else -> showRemovePlayerDialog(giocatore, indice + 1)
                    }
                }
            }
        }
    }

    /**
     * ANNULLA non sparisce mai: senza niente da annullare si spegne (isEnabled false, alpha 0,38).
     * Una partita arrivata dall'orologio mostra 5-3 con ANNULLA spento, invece di un pulsante che
     * compare e sposta tutto quello che sta intorno.
     */
    private fun refreshUndoButtonState() {
        // Finche' le capacita' non sono arrivate vale il comportamento storico (il calcio).
        //
        // Serve in due casi diversi: dove si attribuisce il marcatore (il calcio, per disfare un
        // gol) e dove il "meno" E' l'annullamento (padel e tennis) -- li' e' l'UNICO modo di
        // correggere, perche' i due -1 per squadra spariscono.
        val caps = capabilities
        val allowed = caps == null || caps.attributesScorer || caps.decrementIsUndo
        val acceso = allowed && viewModel.canUndo.value == true
        undoGoalButton.isEnabled = acceso
        undoGoalButton.alpha = if (acceso) 1f else ALPHA_SPENTO
    }

    /**
     * Il testo base della striscia e cosa fa toccandola. Non cambia mai l'altezza della striscia.
     * Mentre un messaggio di 3 secondi e' in mostra non si tocca: alla sua fine si rilegge tutto.
     */
    private fun aggiornaStriscia() {
        if (messaggioInStriscia) return
        val stato =
            statoDellaStriscia(
                this,
                viewModel.matchEvents.value,
                capabilities,
                viewModel.scoreDisplay.value,
                viewModel.team1Name.value ?: getString(R.string.label_team_1),
                viewModel.team2Name.value ?: getString(R.string.label_team_2),
                rose()[0],
                rose()[1],
                daPreparare = viewModel.inPreparazione() && rose().all { it.isEmpty() },
            )
        ViewCompat.setAccessibilityLiveRegion(lastActionText, ViewCompat.ACCESSIBILITY_LIVE_REGION_NONE)
        lastActionText.maxLines = stato.righe
        lastActionText.text = stato.testo
        impostaAzioneDellaStriscia(stato.daAttribuire, stato.terminaPartita, stato.sceltaDelServizio, stato.preparaLaPartita)
    }

    /** I nomi dei giocatori delle due squadre, nell'ordine del servizio. */
    private fun rose(): List<List<String>> =
        listOf(
            viewModel.team1Players.value
                .orEmpty()
                .map { it.player.playerName },
            viewModel.team2Players.value
                .orEmpty()
                .map { it.player.playerName },
        )

    private fun nomiDelleSquadre(): List<String> =
        listOf(
            viewModel.team1Name.value ?: getString(R.string.label_team_1),
            viewModel.team2Name.value ?: getString(R.string.label_team_2),
        )

    /**
     * La scelta di chi serve a inizio set (bozza A di chi serve): prima la coppia, poi in ciascuna
     * coppia chi serve per primo, a cominciare da quella che apre. Ogni passo e' il foglio delle
     * Impostazioni con la spunta sulla proposta: chi la tiene tocca la voce gia' segnata. Annulla, a
     * qualunque passo, non cambia niente. Senza i due nomi per coppia si sceglie solo la coppia.
     */
    private fun apriSceltaDelServizio() {
        val lato = viewModel.scoreDisplay.value?.servingSide ?: return
        val nomi = nomiDelleSquadre()
        val rose = rose()
        scegliDaElenco(getString(R.string.serve_choice_title), nomi, lato - 1) { scelta ->
            val apre = scelta + 1
            val slot = intArrayOf(viewModel.prossimoAServire(1) ?: 1, viewModel.prossimoAServire(2) ?: 1)
            val domande = domandeDelPrimo(this, apre, nomi, rose, viewModel::prossimoAServire)

            fun passo(indice: Int) {
                val domanda = domande.getOrNull(indice)
                if (domanda == null) {
                    viewModel.scegliChiServe(apre, slot[0], slot[1])
                    return
                }
                val (titolo, foglio) = domanda
                scegliDaElenco(titolo, foglio.voci.map { it.testo }, foglio.spunta) { voce ->
                    val scelto = foglio.voci[voce]
                    slot[scelto.lato - 1] = scelto.slot
                    passo(indice + 1)
                }
            }
            passo(0)
        }
    }

    /**
     * «Chi sta servendo adesso?» a partita in corso, dal foglio PARTITA: un errore da sistemare, non
     * un ordine nuovo. La rotazione riparte da chi si sceglie, i punti gia' giocati non cambiano.
     */
    private fun apriCorrezioneDelServizio() {
        val display = viewModel.scoreDisplay.value ?: return
        if (display.servingSide == null) return
        val foglio = foglioDellaCorrezione(this, display, nomiDelleSquadre(), rose(), viewModel::prossimoAServire)
        scegliDaElenco(getString(R.string.serve_correct_title), foglio.voci.map { it.testo }, foglio.spunta) { voce ->
            val scelta = foglio.voci[voce]
            viewModel.correggiChiServe(scelta.lato, scelta.slot)
        }
    }

    /** Com'e' vestito il foglio adesso: "Nuova partita" o "Partita". */
    private var inPreparazione: Boolean? = null

    /**
     * Prima del primo punto il foglio e' "Nuova partita": rose, regole che si possono ancora cambiare e "Vai al
     * tabellone". Dal primo punto, anche dall'orologio, o col cronometro partito e' "Partita": registro, condividi e
     * Fine partita, che sullo 0-0 non servono a niente.
     */
    private fun aggiornaIlFoglio() {
        val prepara = viewModel.inPreparazione()
        inPreparazione = prepara
        findViewById<TextView>(R.id.match_sheet_title).setText(if (prepara) R.string.new_match else R.string.label_match_sheet)
        listOf(R.id.match_rules_title, R.id.match_rules_card, R.id.go_to_scoreboard_button).forEach {
            findViewById<View>(it).isVisible = prepara
        }
        listOf(R.id.match_log_header, R.id.match_log_recyclerview, R.id.share_match_button, R.id.reset_scores_button).forEach {
            findViewById<View>(it).isVisible = !prepara
        }
        val cronometro = (capabilities?.clock ?: ClockMode.COUNT_UP) != ClockMode.NONE
        findViewById<View>(R.id.sheet_reset_timer_button).isVisible = !prepara && cronometro
        // Prima del primo punto chi serve si sceglie nelle regole; a partita finita non serve piu' nessuno.
        val display = viewModel.scoreDisplay.value
        findViewById<View>(R.id.serve_correct_button).isVisible =
            !prepara && display?.servingSide != null && !display.matchOver && viewModel.canUndo.value == true
        aggiornaLeRegole()
        mostraIComandiDellaPartita()
        intitolaLaChiusura()
    }

    /** Il gruppo "Questa partita" c'e' solo se ha almeno un comando. */
    private fun mostraIComandiDellaPartita() {
        val comandi =
            listOf(R.id.serata_card, R.id.diretta_card, R.id.serve_correct_button, R.id.share_match_button, R.id.sheet_reset_timer_button)
        val qualcuno = comandi.any { findViewById<View>(it).isVisible }
        findViewById<View>(R.id.match_actions).isVisible = qualcuno
        findViewById<View>(R.id.match_actions_card).isVisible = qualcuno
    }

    private fun intitolaLaChiusura() {
        val salta = foglioApertoDaSolo && inPreparazione == true
        findViewById<Button>(R.id.match_sheet_close_button).setText(if (salta) R.string.onboarding_skip else R.string.label_close_sheet)
    }

    /** Le regole della partita che comincia, solo quelle dello sport: set, 40-40 e chi serve, oppure il cambio portiere. */
    private fun aggiornaLeRegole() {
        if (inPreparazione != true) return
        val sport = viewModel.activeSport.value ?: SportRegistry.FOOTBALL
        scriviLaRegola(R.id.rule_sport_row, R.string.settings_sport_title, sportLabel(this, sport))
        scriviLaRegola(R.id.rule_sets_row, R.string.settings_sets_title, viewModel.formatoDeiSet()?.let { setFormatLabel(this, it) })
        scriviLaRegola(R.id.rule_deuce_row, R.string.settings_deuce_title, viewModel.regolaDel40()?.let { deuceLabel(this, it) })
        scriviLaRegola(R.id.rule_serve_row, R.string.rule_first_serve, chiServePerPrimo())
        findViewById<MaterialSwitch>(R.id.rule_keeper_switch).apply {
            isVisible = capabilities?.hasAuxCountdown == true
            setOnCheckedChangeListener(null)
            isChecked = viewModel.keeperAttivo.value ?: true
            setOnCheckedChangeListener { _, acceso -> viewModel.accendiIlCambioPortiere(acceso) }
        }
    }

    /** Il nome di chi batte per primo, o della squadra se nel suo posto non c'e' nessuno; null dove non si serve. */
    private fun chiServePerPrimo(): String? {
        val display = viewModel.scoreDisplay.value ?: return null
        val lato = display.servingSide ?: return null
        val rosa = rose()[lato - 1]
        val indice = indiceDiChiServe(lato, lato, display.servingPlayerSlot, rosa.size) ?: 0
        return rosa.getOrNull(indice) ?: nomiDelleSquadre()[lato - 1]
    }

    private fun scriviLaRegola(
        @IdRes riga: Int,
        @StringRes nome: Int,
        valore: String?,
    ) {
        val vista = findViewById<View>(riga)
        vista.isVisible = valore != null
        vista.findViewById<TextView>(R.id.regola_nome).setText(nome)
        vista.findViewById<TextView>(R.id.regola_valore).text = valore
    }

    private fun setupRegole() {
        val righe = listOf(R.id.rule_sport_row, R.id.rule_sets_row, R.id.rule_deuce_row, R.id.rule_serve_row).map { findViewById<View>(it) }
        if (resources.configuration.fontScale >= SCALA_VALORE_SOTTO) {
            righe.forEach { riga ->
                riga.findViewById<LinearLayout>(R.id.regola_testi).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.START
                }
                riga.findViewById<View>(R.id.regola_nome).layoutParams =
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }
        val (sport, set, quaranta, servizio) = righe
        sport.setOnClickListener {
            scegliLoSport(
                SportRegistry.selectable().map { it.id },
                viewModel.activeSport.value,
                viewModel::regolaSceltaPer,
                viewModel::setSceltiPer,
            ) {
                if (!viewModel.scegliLoSportDellaPartita(it)) {
                    snackbarSopraLaStriscia(getString(R.string.sport_change_blocked), Snackbar.LENGTH_LONG).show()
                }
            }
        }
        set.setOnClickListener {
            val formati = SetFormat.entries
            val corrente = formati.indexOf(viewModel.formatoDeiSet())
            scegliDaElenco(getString(R.string.settings_sets_title), formati.map { setSpiegati(this, it) }, corrente) {
                viewModel.scegliISet(formati[it])
            }
        }
        quaranta.setOnClickListener {
            val regole = DeuceRule.entries
            val corrente = regole.indexOf(viewModel.regolaDel40())
            scegliDaElenco(getString(R.string.settings_deuce_title), regole.map { deuceSpiegata(this, it) }, corrente) {
                viewModel.scegliLaRegolaDel40(regole[it])
            }
        }
        servizio.setOnClickListener { apriSceltaDelServizio() }
        findViewById<View>(R.id.go_to_scoreboard_button).setOnClickListener { matchSheet.state = BottomSheetBehavior.STATE_HIDDEN }
    }

    private fun apriIlFoglioDallAlto() {
        intitolaLaChiusura()
        findViewById<NestedScrollView>(R.id.match_sheet).scrollTo(0, 0)
        matchSheet.state = BottomSheetBehavior.STATE_EXPANDED
    }

    /**
     * Prima della partita i nomi si scrivono nella loro pagina. Con un gruppo di Padel Elite resta la scelta dalla rosa
     * del gruppo, che tiene il collegamento coi giocatori della dashboard.
     */
    private fun siScrivonoINomi(): Boolean = viewModel.inPreparazione() && !viewModel.sceltaDalGruppoPossibile()

    private fun apriINomi(
        squadra: Int,
        posto: Int,
    ) = startActivity(ChiGiocaActivity.intent(this, squadra, posto))

    /**
     * Il tocco sulla striscia e' la scorciatoia del marcatore: apre lo stesso dialogo della riga del
     * registro. A partita finita e' invece la scorciatoia di TERMINA e apre il dialogo di fine
     * partita. Senza nessuna delle due la striscia non e' un bersaglio. In quest'ordine:
     * setOnClickListener rende la vista cliccabile anche quando riceve null (vedi MatchLogAdapter).
     */
    private fun impostaAzioneDellaStriscia(
        daAttribuire: MatchEvent?,
        terminaPartita: Boolean = false,
        sceltaDelServizio: Boolean = false,
        preparaLaPartita: Boolean = false,
    ) {
        val azione =
            when {
                terminaPartita -> View.OnClickListener { showEndMatchConfirmation() }
                sceltaDelServizio -> View.OnClickListener { apriSceltaDelServizio() }
                preparaLaPartita -> View.OnClickListener { apriIlFoglioDallAlto() }
                daAttribuire != null -> View.OnClickListener { apriAttribuzione(daAttribuire) }
                else -> null
            }
        lastActionStrip.setOnClickListener(azione)
        lastActionStrip.isClickable = azione != null
    }

    /**
     * Un messaggio di 3 secondi al posto del testo base, poi si torna al testo base. Sostituisce le
     * Snackbar che coprivano le zone +. La regione live fa leggere il messaggio da TalkBack.
     */
    private fun mostraMessaggioInStriscia(testo: String) {
        lastActionText.removeCallbacks(fineMessaggioInStriscia)
        messaggioInStriscia = true
        ViewCompat.setAccessibilityLiveRegion(lastActionText, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
        lastActionText.maxLines = 1
        lastActionText.text = testo
        impostaAzioneDellaStriscia(null)
        lastActionText.postDelayed(fineMessaggioInStriscia, DURATA_MESSAGGIO_STRISCIA_MS)
    }

    /** Un nuovo punto toglie subito il messaggio: il testo base deve dire l'ultima azione vera. */
    private fun chiudiMessaggioInStriscia() {
        lastActionText.removeCallbacks(fineMessaggioInStriscia)
        messaggioInStriscia = false
        aggiornaStriscia()
    }

    /**
     * Il registro nel foglio: le ultime azioni, e tutte solo a richiesta, cosi' i comandi della partita restano vicini.
     * Con [anima] (il tocco sul comando) la lista cresce sotto il titolo fermo e cio' che sta sotto scorre al suo posto.
     */
    private fun mostraIlRegistro(
        registro: List<MatchEvent>,
        anima: Boolean = false,
    ) {
        val righe = righeUnite(registro)
        val lungo = righe.size > RIGHE_SENZA_COMANDO
        val mostrate = if (lungo && !registroAperto) righe.take(RIGHE_RECENTI) else righe
        findViewById<MaterialButton>(R.id.match_log_toggle).apply {
            visibility = if (lungo) View.VISIBLE else View.GONE
            text = if (registroAperto) getString(R.string.log_show_less) else getString(R.string.log_show_all, righe.size)
            setIconResource(if (registroAperto) R.drawable.ic_expand_less else R.drawable.ic_expand_more)
        }
        // La lista arriva dopo il confronto in secondo piano: la transizione parte li', prima che la pagina si ridisponga.
        matchLogAdapter.submitList(mostrate) {
            if (anima && !MovimentoRidotto.attivo(this)) {
                TransitionManager.beginDelayedTransition(
                    findViewById(R.id.scoreboard_details),
                    // Le righe le anima gia' la lista.
                    ChangeBounds()
                        .setDuration(resources.getInteger(R.integer.duration_fast).toLong())
                        .excludeChildren(R.id.match_log_recyclerview, true),
                )
            }
        }
    }

    private fun apriOChiudiIlRegistro(
        aperto: Boolean,
        anima: Boolean,
    ) {
        if (registroAperto == aperto) return
        registroAperto = aperto
        mostraIlRegistro(viewModel.registroDelFoglio.value.orEmpty(), anima)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATO_REGISTRO_APERTO, registroAperto)
        outState.putBoolean(STATO_FOGLIO_APERTO_DA_SOLO, foglioApertoDaSolo)
    }

    /**
     * Apre la scelta del marcatore per il gol di questo evento. La usano la riga del registro e la
     * striscia, cosi' fanno la stessa cosa.
     *
     * La rosa e' quella del lato che ha segnato: attribuire a un giocatore dell'altra squadra non e'
     * un caso da gestire, e' un caso da non offrire.
     */
    private fun apriAttribuzione(evento: MatchEvent) {
        val rosa = if (evento.team == 1) viewModel.team1Players.value else viewModel.team2Players.value
        val indice = evento.engineIndex
        if (rosa.isNullOrEmpty() || indice == null) {
            snackbarSopraLaStriscia(getString(R.string.no_players_to_attribute), Snackbar.LENGTH_LONG).show()
        } else {
            mostraDialogo(
                SelectScorerDialogFragment.newInstance(
                    rosa,
                    evento.team ?: 1,
                    indice,
                    colore = (if (evento.team == 2) viewModel.team2Color else viewModel.team1Color).value ?: 0,
                    gol =
                        viewModel.matchEvents.value
                            .orEmpty()
                            .filter { it.type == MatchEventType.SCORE }
                            .mapNotNull { it.playerId }
                            .groupingBy { it }
                            .eachCount(),
                ),
                SelectScorerDialogFragment.TAG,
            )
        }
    }

    /**
     * Ogni Snackbar dell'Activity passa di qui: ancorata sopra la striscia, cosi' non copre le zone +
     * che stanno in fondo alla colonna.
     *
     * A foglio PARTITA aperto la striscia sta sotto lo scrim: una Snackbar ancorata a lei
     * galleggerebbe sulle righe del foglio, quindi senza ancora sta in fondo allo schermo.
     */
    private fun snackbarSopraLaStriscia(
        testo: CharSequence,
        durata: Int,
    ): Snackbar {
        val strisciaInVista =
            !::matchSheet.isInitialized ||
                matchSheet.state == BottomSheetBehavior.STATE_HIDDEN ||
                matchSheet.state == BottomSheetBehavior.STATE_COLLAPSED
        return Snackbar
            .make(findViewById(R.id.main_root), testo, durata)
            .setAnchorView(if (strisciaInVista) lastActionStrip else null)
    }

    /**
     * La dimensione del numero, una volta per sport, uguale per tutta la partita.
     *
     * Si misura il token piu' largo dello sport sul foglio e si prende il minimo fra il
     * tetto (184) e cio' che entra, per larghezza e per altezza, con un pavimento di 72. Niente
     * autoSize di sistema: cambierebbe dimensione fra "1" e "15", e il numero e' la cosa che si
     * legge a due metri. Tutto in pixel: con il carattere di sistema al 200% un limite in sp
     * raddoppierebbe e il numero uscirebbe dal suo spazio.
     */
    private fun dimensionaINumeri(token: List<String>) {
        // Il chiamante ha appena cambiato la visibilita' di qualcosa sopra o sotto la riga (il
        // dettaglio dei set): doOnLayout, con la vista gia' misurata, girerebbe subito sulla misura
        // vecchia. requestLayout obbliga un passaggio nuovo e doOnNextLayout aspetta quello.
        val scatola = findViewById<View>(R.id.team1_score_box)
        scatola.requestLayout()
        scatola.doOnNextLayout {
            val pixel = dimensioneDelNumero(team1ScoreTextView.paint, token, scatola.width.toFloat(), scatola.height.toFloat())
            team1ScoreTextView.setTextSize(TypedValue.COMPLEX_UNIT_PX, pixel)
            team2ScoreTextView.setTextSize(TypedValue.COMPLEX_UNIT_PX, pixel)
            // Siamo dentro un layout: la richiesta di setTextSize si perde, e la cifra resterebbe tagliata in basso.
            scatola.post {
                team1ScoreTextView.requestLayout()
                team2ScoreTextView.requestLayout()
            }
        }
    }

    private fun dimensioneDelNumero(
        pennello: Paint,
        token: List<String>,
        larghezzaDelFoglio: Float,
        altezzaDellaScatola: Float,
    ): Float {
        val massimo = resources.getDimension(R.dimen.score_text_max)
        val minimo = resources.getDimension(R.dimen.score_text_min)
        val prova = Paint(pennello).apply { textSize = PROVA_DI_MISURA }
        val larghezza = token.maxOf { prova.measureText(it) }
        val metriche = prova.fontMetrics
        val altezza = metriche.descent - metriche.ascent
        // 8dp di aria per parte fra il numero e il bordo del foglio.
        val disponibile = larghezzaDelFoglio - resources.getDimension(R.dimen.space_16)
        val perLarghezza = PROVA_DI_MISURA * disponibile / larghezza
        val perAltezza = PROVA_DI_MISURA * altezzaDellaScatola / altezza
        return minOf(massimo, perLarghezza, perAltezza).coerceAtLeast(minimo)
    }

    private fun setupImprovedViews() {
        setupScoreButtons()
        setupMatchActions()
        setupPlayerManagementButtons()
        setupNavigationButtons()
        setupMatchSheet()
        setupRegole()
    }

    /**
     * Il foglio PARTITA: rose, registro, formazioni e azioni, sopra la colonna di gioco.
     *
     * Parte nascosto e dal nascosto passa direttamente ad aperto (skipCollapsed): una via di mezzo
     * lascerebbe una striscia di foglio sopra le zone da toccare. Indietro lo richiude prima di
     * uscire: il callback e' acceso solo finche' il foglio non e' nascosto, cosi' a foglio chiuso
     * indietro torna a fare cio' che ha sempre fatto.
     */
    private fun setupMatchSheet() {
        matchSheet = BottomSheetBehavior.from(findViewById(R.id.match_sheet))
        // Dopo una ricreazione il behavior ripristina da solo lo stato salvato, piu' tardi
        // (onRestoreInstanceState): qui si fissa solo il punto di partenza.
        matchSheet.state = BottomSheetBehavior.STATE_HIDDEN

        chiudiConIndietro =
            object : OnBackPressedCallback(false) {
                override fun handleOnBackPressed() {
                    matchSheet.state = BottomSheetBehavior.STATE_HIDDEN
                }
            }
        onBackPressedDispatcher.addCallback(this, chiudiConIndietro)
        matchSheet.addBottomSheetCallback(
            object : BottomSheetBehavior.BottomSheetCallback() {
                override fun onStateChanged(
                    bottomSheet: View,
                    newState: Int,
                ) {
                    allineaAlFoglio(newState)
                }

                override fun onSlide(
                    bottomSheet: View,
                    slideOffset: Float,
                ) {
                    // Il behavior non da' un offset unico da nascosto ad aperto (va da -1 a 0 fino
                    // al punto di riposo, poi da 0 a 1): si legge la parte di foglio in vista.
                    val inVista = (findViewById<View>(R.id.main_root).height - bottomSheet.top).coerceAtLeast(0)
                    val frazione = if (bottomSheet.height > 0) (inVista.toFloat() / bottomSheet.height).coerceIn(0f, 1f) else 0f
                    findViewById<View>(R.id.match_sheet_scrim).alpha = SCRIM_ALPHA * frazione
                    aggiornaLeIconeDiStato()
                }
            },
        )
        // Un foglio che cresce o si accorcia da aperto cambia posizione senza passare dal callback.
        findViewById<View>(R.id.match_sheet).let { foglio ->
            foglio.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> foglio.doOnPreDraw { aggiornaLeIconeDiStato() } }
        }
        findViewById<View>(R.id.match_sheet_scrim).setOnClickListener {
            matchSheet.state = BottomSheetBehavior.STATE_HIDDEN
        }

        findViewById<View>(R.id.match_sheet_button).setOnClickListener {
            matchSheet.state = BottomSheetBehavior.STATE_EXPANDED
        }
        // L'icona dell'orologio apre lo stesso foglio: li' sta la card che spiega il badge. Il foglio
        // e' una NestedScrollView e tiene lo scrollY anche da nascosto: si riporta in cima SEMPRE,
        // non solo con una notizia, perche' chi tocca l'icona cerca lo stato dell'orologio e questo
        // sta in testa al foglio; senza, la card poteva restare fuori vista.
        findViewById<View>(R.id.wear_status_icon).setOnClickListener { apriIlFoglioDallAlto() }
        findViewById<View>(R.id.match_log_toggle).setOnClickListener { apriOChiudiIlRegistro(!registroAperto, anima = true) }
        findViewById<View>(R.id.match_sheet_close_button).setOnClickListener {
            matchSheet.state = BottomSheetBehavior.STATE_HIDDEN
        }
    }

    /**
     * Allinea indietro, scrim e accessibilita' allo stato del foglio.
     *
     * A foglio non nascosto la colonna di gioco sta sotto lo scrim: nessun tocco la raggiunge, e
     * TalkBack non deve piu' arrivarci (un doppio tocco segnava un punto sotto il foglio).
     */
    private fun allineaAlFoglio(stato: Int) {
        val nascosto = stato == BottomSheetBehavior.STATE_HIDDEN
        chiudiConIndietro.isEnabled = !nascosto
        val scrim = findViewById<View>(R.id.match_sheet_scrim)
        scrim.visibility = if (nascosto) View.GONE else View.VISIBLE
        if (stato == BottomSheetBehavior.STATE_EXPANDED) scrim.alpha = SCRIM_ALPHA
        if (nascosto) {
            scrim.alpha = 0f
            apriOChiudiIlRegistro(false, anima = false)
            foglioApertoDaSolo = false
            intitolaLaChiusura()
        }
        findViewById<View>(R.id.scoreboard_live).importantForAccessibility =
            if (nascosto) {
                View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            } else {
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
        // Dopo una ricreazione lo stato arriva prima della posizione: si guarda a foglio disposto.
        findViewById<View>(R.id.match_sheet).doOnPreDraw { aggiornaLeIconeDiStato() }
    }

    /**
     * Ora e batteria stanno sul nero della partita e sono chiare; col tema chiaro il foglio Partita ci passa sotto e
     * resterebbero bianche sul bianco. Diventano scure quando il foglio copre meta' della barra di stato.
     */
    private fun aggiornaLeIconeDiStato() {
        val foglio = findViewById<View>(R.id.match_sheet)
        val barra = ViewCompat.getRootWindowInsets(foglio)?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        val coperta = matchSheet.state != BottomSheetBehavior.STATE_HIDDEN && foglio.top <= barra / 2
        val iconeScure = coperta && Aspetto.chiaro(this)
        val barre = WindowCompat.getInsetsController(window, foglio)
        if (barre.isAppearanceLightStatusBars != iconeScure) barre.isAppearanceLightStatusBars = iconeScure
    }

    /**
     * Mostra un dialogo solo se l'activity puo' ancora ospitarlo.
     *
     * `DialogFragment.show` usa `commit()`, che dopo `onSaveInstanceState` lancia
     * `IllegalStateException` e porta giu' l'app. Non e' teoria: e' il modo in cui questo test
     * strumentato e' diventato rosso la prima volta che ha girato su un dispositivo vero.
     *
     * Un tocco che arriva mentre l'activity sta salvando lo stato non viene eseguito, e va bene
     * cosi': in quel momento l'activity sta andando via e non c'e' nessuna schermata su cui
     * mostrare un dialogo. Meglio un tocco perso di un'app chiusa.
     */
    private fun mostraDialogo(
        fragment: androidx.fragment.app.DialogFragment,
        tag: String,
    ) {
        if (supportFragmentManager.isStateSaved) return
        fragment.show(supportFragmentManager, tag)
    }

    private fun setupScoreButtons() {
        // Lo slot del portiere: da fermo o scaduto avvia dalla durata piena, in corso riparte da
        // capo. Un tocco breve come quello di un punto; lo stato lo dicono il colore e il conto.
        keeperSlot.setOnClickListener {
            vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            viewModel.toccaIlPortiere()
        }

        // I due contenitori del nome avevano il ripple e una contentDescription che prometteva
        // "tocca per cambiare il nome", ma nessun listener: il commento qui diceva "no longer
        // clickable" mentre la card continuava ad accendersi sotto il dito. TeamNameDialogFragment
        // esisteva gia', completo, e non lo apriva nessuno. O si toglieva l'apparenza, o si
        // rimetteva la sostanza: a bordo campo rinominare senza passare dalle impostazioni vale
        // piu' di un controllo in meno.
        findViewById<View>(R.id.team1_name_container).setOnClickListener {
            mostraDialogo(
                TeamNameDialogFragment.newInstance(1, viewModel.team1ChosenName.value.orEmpty()),
                TeamNameDialogFragment.TAG,
            )
        }

        findViewById<View>(R.id.team2_name_container).setOnClickListener {
            mostraDialogo(
                TeamNameDialogFragment.newInstance(2, viewModel.team2ChosenName.value.orEmpty()),
                TeamNameDialogFragment.TAG,
            )
        }

        team1Zone.setOnClickListener { toccaLaZona(1) }

        // Il -1 e' una correzione rara e voluta: ha la pressione condivisa e niente altro.
        findViewById<View>(R.id.team1_subtract_button_card).setOnClickListener {
            decrementScore(1)
        }

        team2Zone.setOnClickListener { toccaLaZona(2) }

        findViewById<View>(R.id.team2_subtract_button_card).setOnClickListener {
            decrementScore(2)
        }
    }

    /**
     * Il tocco su una zona +. A partita finita la zona e' spenta ma risponde: niente punto, un colpo
     * lungo e «PARTITA FINITA» per 3 secondi nella striscia. Altrimenti e' un punto, e il riscontro
     * (game chiuso, partita finita) si decide dai due display attorno alla chiamata: il ViewModel
     * aggiorna lo stato in modo sincrono, e un punto dell'orologio non passa da qui.
     */
    private fun toccaLaZona(team: Int) {
        if (viewModel.scoreDisplay.value?.matchOver == true) {
            vibrator?.vibrate(VibrationEffect.createWaveform(HapticFeedbackManager.PATTERN_INERT_TAP, NON_RIPETERE))
            mostraMessaggioInStriscia(getString(R.string.strip_msg_match_over))
            return
        }
        // Il riscontro del tocco (scala 0,97 e opacita' 0,85) e' lo StateListAnimator condiviso della zona.
        chiudiMessaggioInStriscia()
        val prima = viewModel.scoreDisplay.value
        viewModel.addScore(team)
        val riscontro =
            riscontroDelPunto(
                prima,
                viewModel.scoreDisplay.value,
                capabilities?.decrementIsUndo == true,
                modalitaAGame(viewModel.activeSport.value ?: SportRegistry.FOOTBALL),
            )
        playGoalVibrationPattern(riscontro)
    }

    /** Esegue [azione] sapendo che e' un annullamento: nel padel e nel tennis ogni foglio che cambia torna indietro. */
    private fun <T> annullandoIPunti(azione: () -> T): T {
        annullando = capabilities?.decrementIsUndo == true
        try {
            return azione()
        } finally {
            annullando = false
        }
    }

    /**
     * Porta i due fogli al tabellone di adesso. Le due chiamate sono una dentro l'altra di proposito: ogni foglio si
     * ritrae com'era PRIMA che si scriva qualcosa, e poi si scrivono tutti e due insieme.
     */
    private fun mostraIFogli(display: ScoreDisplay) {
        val prima = displayASchermo
        displayASchermo = display
        foglio1.cambia(facciaDelFoglio(1, display), versoDelGiro(1, prima, display)) {
            foglio2.cambia(facciaDelFoglio(2, display), versoDelGiro(2, prima, display)) {
                // Ogni cambio di punteggio interrompe le sigle di fine game: se il game e' appena finito,
                // fineGame le rimette subito dopo, con chi serve adesso.
                togliChiServe(findViewById(android.R.id.content))
                // Riscrivere lo stesso testo farebbe rileggere a TalkBack anche il lato che non e' cambiato.
                if (team1ScoreTextView.text.toString() != display.side1Primary) team1ScoreTextView.text = display.side1Primary
                if (team2ScoreTextView.text.toString() != display.side2Primary) team2ScoreTextView.text = display.side2Primary
                scriviIlDettaglio(display)
                bindPeriod(display)
                applyMatchOver(display)
            }
        }
    }

    private fun versoDelGiro(
        lato: Int,
        prima: ScoreDisplay?,
        dopo: ScoreDisplay,
    ): Int {
        if (prima == null || SystemClock.uptimeMillis() < fogliFermiFinoA) return FoglioCheGira.FERMO
        if (annullando) return FoglioCheGira.INDIETRO
        return when (versoDelFoglio(lato, prima.inParole(), dopo.inParole())) {
            VersoDelFoglio.AVANTI -> FoglioCheGira.AVANTI
            VersoDelFoglio.INDIETRO -> FoglioCheGira.INDIETRO
            VersoDelFoglio.FERMO -> FoglioCheGira.FERMO
        }
    }

    override fun onStart() {
        super.onStart()
        fogliFermiFinoA = SystemClock.uptimeMillis() + GUARDIA_DEL_RIENTRO_MS
    }

    override fun onStop() {
        fogliFermiFinoA = Long.MAX_VALUE
        foglio1.ferma()
        foglio2.ferma()
        super.onStop()
    }

    /**
     * Il "-" e' una correzione oppure un annullamento, a seconda dello sport: dove il punteggio
     * non e' un contatore (game, set) sottrarre un punto non e' un'operazione definita, quindi si
     * disfa l'ultima azione invece di inventarne l'inversa.
     */
    private fun decrementScore(team: Int) {
        if (capabilities?.decrementIsUndo == true) {
            annullandoIPunti { viewModel.undoLastGoal() }
        } else {
            val prima = viewModel.scoreDisplay.value
            viewModel.subtractScore(team)
            // A zero la correzione non fa niente, e la striscia non deve dire che e' successo.
            if (viewModel.scoreDisplay.value != prima) {
                val nome = if (team == 1) viewModel.team1Name.value else viewModel.team2Name.value
                mostraMessaggioInStriscia(getString(R.string.strip_msg_correction, nome ?: ""))
            }
        }
    }

    private fun setupMatchActions() {
        findViewById<Button>(R.id.reset_scores_button).setOnClickListener {
            showEndMatchConfirmation()
        }
        // A partita finita sta al posto delle zone +: salvare la partita e' cio' che ne fa cominciare una nuova.
        findViewById<Button>(R.id.new_match_button).setOnClickListener {
            // Appare sotto il dito che ha segnato l'ultimo punto: un doppio tocco non deve aprire il dialogo.
            if (SystemClock.uptimeMillis() - esitoApparsoA >= GUARDIA_DEL_RIENTRO_MS) showEndMatchConfirmation()
        }

        findViewById<Button>(R.id.share_match_button).setOnClickListener {
            // Due modi di condividere la stessa partita, non due pulsanti. Il riassunto testuale
            // e' quello che si manda al gruppo appena finito di giocare; il PDF resta per chi
            // vuole archiviare. Una scelta in piu' al momento dell'uso, zero controlli in piu'
            // sulla schermata -- che e' la direzione della Fase D.
            // Le voci sono quelle che hanno senso per QUESTO sport. L'export verso Padel Elite
            // era un quarto pulsante in fila: con quattro comandi sulla stessa riga, i due con
            // testo (HISTORY, END MATCH) restavano schiacciati dai due con icona. Entra qui, e la
            // riga torna a tre comandi in ogni sport.
            val voci = modiDiCondividere(viewModel.activeSport.value)
            // Un modo solo: niente scelta fra una voce.
            if (voci.size == 1) {
                shareMatchSummary()
                return@setOnClickListener
            }
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.share_choose_title)
                .setItems(voci.map(::getString).toTypedArray()) { _, quale ->
                    when (voci[quale]) {
                        R.string.share_as_text -> shareMatchSummary()
                        R.string.share_as_pdf -> viewModel.shareMatchResults()
                        else -> exportMatchToPadel()
                    }
                }.show()
        }

        undoGoalButton.setOnClickListener {
            // Nel padel e nel tennis un punto si rimette con un altro tocco: ANNULLA e' un tocco
            // solo. Il calcio tiene il dialogo, perche' un gol puo' portare un marcatore.
            if (annullaChiedeConferma(capabilities)) {
                // L'ultima azione puo' essere un −1: annullarlo fa salire il punteggio, e il dialogo lo dice.
                val correzione = viewModel.prossimaDaAnnullare() is ScoringEvent.Correction
                MaterialAlertDialogBuilder(this)
                    .setTitle(if (correzione) R.string.undo_correction_title else R.string.undo_goal_title)
                    .setMessage(if (correzione) R.string.undo_correction_message else R.string.undo_goal_message)
                    .setPositiveButton(if (correzione) R.string.undo_correction_confirm else R.string.undo_goal_confirm) { _, _ ->
                        annullaEMostra()
                    }.setNegativeButton(if (correzione) R.string.undo_correction_keep else R.string.undo_goal_keep, null)
                    .show()
            } else {
                annullaEMostra()
            }
        }
    }

    /**
     * Annulla l'ultima azione e ne da' il segno: il doppio tick dell'annullamento (lo stesso
     * schema condiviso con l'orologio, HapticFeedbackManager.PATTERN_UNDO) e «ANNULLATO: PUNTO
     * ROSSI» per 3 secondi nella striscia. Tutti e due solo se il motore ha tolto davvero
     * qualcosa: il tocco puo' cadere durante il ripristino (e si scarta), o non trovare che eventi
     * inerti. Un tocco entro mezzo secondo dal precedente si ignora ([toccoAnnullaRipetuto]).
     */
    private fun annullaEMostra() {
        val adesso = SystemClock.elapsedRealtime()
        if (toccoAnnullaRipetuto(adesso, ultimoToccoAnnulla)) return
        ultimoToccoAnnulla = adesso
        // Rimandarlo non serve: durante il ripristino a schermo non c'e' ancora niente da annullare,
        // e a ripristino finito toglierebbe un punto che chi tocca non ha mai visto, senza segnale.
        val tolto = annullandoIPunti { viewModel.annullaUltimaAzione(rimandabile = false) } ?: return
        vibrator?.vibrate(VibrationEffect.createWaveform(HapticFeedbackManager.PATTERN_UNDO, NON_RIPETERE))
        mostraMessaggioInStriscia(
            testoDellAnnullamento(
                this,
                tolto,
                capabilities,
                viewModel.team1Name.value ?: getString(R.string.label_team_1),
                viewModel.team2Name.value ?: getString(R.string.label_team_2),
            ),
        )
    }

    private fun setupPlayerManagementButtons() {
        findViewById<Button>(R.id.add_team1_player_button).setOnClickListener {
            aggiungiUnGiocatore(1)
        }

        findViewById<Button>(R.id.add_team2_player_button).setOnClickListener {
            aggiungiUnGiocatore(2)
        }

        findViewById<Button>(R.id.team1_swap_button).setOnClickListener { viewModel.swapPlayers(1) }
        findViewById<Button>(R.id.team2_swap_button).setOnClickListener { viewModel.swapPlayers(2) }
        findViewById<Button>(R.id.serve_correct_button).setOnClickListener { apriCorrezioneDelServizio() }

        findViewById<Button>(R.id.serata_open_button).setOnClickListener { apriLaSerata() }

        findViewById<View>(R.id.players_button).setOnClickListener {
            startActivity(Intent(this, PlayersManagementActivity::class.java))
        }
    }

    private fun setupNavigationButtons() {
        findViewById<View>(R.id.match_history_button).setOnClickListener {
            startActivity(Intent(this, MatchHistoryActivity::class.java))
        }

        // Storico, Statistiche, Giocatori e Impostazioni sono righe del gruppo App in fondo al foglio.
        findViewById<View>(R.id.sheet_settings_button).setOnClickListener {
            startActivity(Intent(this, MatchSettingsActivity::class.java))
        }

        mostraLeStatistiche(findViewById(R.id.app_places_card))
        findViewById<View>(R.id.statistics_button).setOnClickListener {
            startActivity(Intent(this, StatisticsActivity::class.java))
        }

        findViewById<Button>(R.id.sheet_reset_timer_button).setOnClickListener { resetTimer(it) }
    }

    private fun animateTextChange(
        textView: TextView,
        newText: String,
    ) {
        // Dissolvenza breve (G-2): fuori e dentro in duration_fast in tutto, senza traslazione ne' rimbalzo.
        val meta = resources.getInteger(R.integer.duration_fast) / 2L
        textView
            .animate()
            .alpha(0f)
            .setDuration(meta)
            .withEndAction {
                textView.text = newText
                textView
                    .animate()
                    .alpha(1f)
                    .setDuration(meta)
                    .start()
            }.start()
    }

    /** Il file JSON della partita. Si raggiunge dalla stessa scelta di Condividi. */
    private fun exportMatchToPadel() {
        MatchExportUtils.shareExport(this, viewModel.buildExport(), viewModel.exportFileLabel())
    }

    /**
     * Compone il riassunto e lo manda a una chat.
     *
     * Le etichette arrivano da qui e non da :core, che e' Kotlin puro e non vede strings.xml: e'
     * il compromesso che tiene il calcolo testabile senza emulatore e il testo traducibile.
     */
    private fun shareMatchSummary() {
        val summary = viewModel.summarizeMatch()
        if (summary.totalPoints == 0) {
            MatchExportUtils.showBlocked(this, ExportBlocked.NO_MATCH)
            return
        }
        val labels =
            ReportLabels(
                vince = getString(R.string.report_wins),
                durata = getString(R.string.report_duration),
                punti = getString(R.string.report_points),
                alServizio = getString(R.string.report_on_serve),
                breakVinti = getString(R.string.report_breaks),
                serieMigliore = getString(R.string.report_best_run),
                marcatori = getString(R.string.report_scorers),
                unitaOre = getString(R.string.report_hours_short),
                unitaMinuti = getString(R.string.report_minutes_short),
                squadra1 = viewModel.team1Name.value.orEmpty(),
                squadra2 = viewModel.team2Name.value.orEmpty(),
            )
        MatchExportUtils.shareMatchText(this, MatchSummarizer.format(summary, labels))
    }

    /**
     * A partita finita le zone + lasciano il posto a chi ha vinto e a "Nuova partita", e il foglio di chi ha perso
     * si spegne. Niente cambia misura. Se un tocco arriva lo stesso su una zona, risponde [toccaLaZona].
     *
     * L'annullamento NON si spegne: e' esattamente cio' che serve se l'ultimo punto era sbagliato,
     * e riportarlo indietro riaccende tutto perche' lo stato torna "non finita".
     */
    private fun applyMatchOver(display: ScoreDisplay) {
        aggiornaZone()
        val finita = vincitoreDellaPartita(display) != null
        val esito = findViewById<View>(R.id.esito)
        val appare = finita && esito.visibility != View.VISIBLE
        if (appare) esitoApparsoA = SystemClock.uptimeMillis()
        scambiaZoneEdEsito(findViewById(R.id.zones_row), esito, finita)
        // Dopo lo scambio: TalkBack annuncia chi ha vinto solo se la riga e' gia' in vista.
        scriviChiHaVinto(display, daAnnunciare = appare)
    }

    private fun scriviChiHaVinto(
        display: ScoreDisplay,
        daAnnunciare: Boolean = false,
    ) {
        val nome =
            when (vincitoreDellaPartita(display)) {
                1 -> viewModel.team1Name.value
                2 -> viewModel.team2Name.value
                else -> return
            }
        val testo = getString(R.string.match_winner, nome.orEmpty())
        val titolo = findViewById<TextView>(R.id.esito_titolo)
        if (daAnnunciare || titolo.text.toString() != testo) titolo.text = testo
    }

    private fun riscriviINomi(display: ScoreDisplay) {
        bindPeriod(display)
        scriviChiHaVinto(display)
    }

    private fun aggiornaZone() {
        viewModel.team1Color.value?.let { aggiornaZona(1, it) }
        viewModel.team2Color.value?.let { aggiornaZona(2, it) }
    }

    /**
     * L'orologio, sull'icona e nella testata del foglio: con la spunta se collegato, grigio e barrato se no.
     * Il badge rosso resta finche' la notizia e' Rejected, cioe' fino alla partita nuova. Il badge e' il foreground
     * dell'icona, cosi' non prende il colore del tint e non occupa spazio nella barra. Toccarla apre
     * il foglio, dove sta la card con la spiegazione.
     */
    private fun aggiornaIconaOrologio() {
        val statusIcon = findViewById<ImageView>(R.id.wear_status_icon)
        val collegato = viewModel.isWearConnected.value == true
        val rifiutato = viewModel.watchNotice.value is WatchNotice.Rejected
        statusIcon.setImageResource(iconaDellOrologio(collegato, rifiutato))
        mostraLoStatoDellOrologio(findViewById(R.id.watch_status), collegato)
        statusIcon.imageTintList =
            ColorStateList.valueOf(
                ContextCompat.getColor(foglio1.context, if (collegato) R.color.text_primary else R.color.text_secondary),
            )
        statusIcon.foreground = if (rifiutato) ContextCompat.getDrawable(this, R.drawable.bg_watch_notice_badge) else null
        // Il tooltip si vede solo tenendo premuto, e chi usa TalkBack non lo incontra:
        // la contentDescription restava quella cablata nel layout, uguale nei due stati. Con un
        // arretrato rifiutato la descrizione dice anche quello, perche' il badge e' solo grafica.
        val stato = getString(if (collegato) R.string.wear_connected_tooltip else R.string.wear_disconnected_tooltip)
        statusIcon.contentDescription =
            if (rifiutato) getString(R.string.cd_wear_status_with_notice, stato, getString(R.string.watch_batch_rejected)) else stato
        statusIcon.tooltipText = stato
    }

    /** Il foglio e la zona + di una squadra col suo colore, e il foglio spento se ha perso. */
    private fun aggiornaZona(
        squadra: Int,
        colore: Int,
    ) {
        val prima = squadra == 1
        applicaColoreDiSquadra(
            cartelli,
            if (prima) team1Zone else team2Zone,
            findViewById(if (prima) R.id.team1_plus_icon else R.id.team2_plus_icon),
            colore,
        )
        val vincitore = vincitoreDellaPartita(viewModel.scoreDisplay.value)
        dipingiIlFoglio(cartelli, if (prima) foglio1 else foglio2, squadra, colore, perso = vincitore != null && vincitore != squadra)
    }

    /**
     * Le descrizioni per TalkBack, con il nome della squadra e il punteggio di adesso.
     *
     * La zona dice cosa fa il tocco e a che punto siamo ("Punto a ROSSI. 30 a 15"), il numero dice
     * di chi e' ("ROSSI, 30"), il -1 dice a chi toglie. Prima erano stringhe fisse: "aumenta
     * squadra 1" non dice niente a chi non vede il tabellone. A partita finita la zona lo dichiara.
     * Il contenitore del nome ha la sua descrizione, scritta da [mostraNomeSquadra].
     */
    private fun aggiornaDescrizioni() {
        val display = viewModel.scoreDisplay.value ?: return
        val gol = capabilities?.attributesScorer != false
        val lati =
            listOf(
                Triple(viewModel.team1Name.value.orEmpty(), display.side1Primary, display.side2Primary),
                Triple(viewModel.team2Name.value.orEmpty(), display.side2Primary, display.side1Primary),
            )
        val zone = listOf(team1Zone, team2Zone)
        val numeri = listOf(team1ScoreTextView, team2ScoreTextView)
        val meno = listOf(R.id.team1_subtract_button_card, R.id.team2_subtract_button_card)
        lati.forEachIndexed { i, (nome, proprio, altrui) ->
            zone[i].contentDescription =
                if (display.matchOver) {
                    getString(R.string.cd_match_over)
                } else {
                    getString(if (gol) R.string.cd_add_goal else R.string.cd_add_point, nome, proprio, altrui)
                }
            numeri[i].contentDescription = getString(R.string.cd_score_of_team, nome, proprio)
            findViewById<View>(meno[i]).contentDescription = getString(R.string.cd_correct_team, nome)
        }
    }

    /**
     * Che periodo si gioca e chi serve.
     *
     * L'orologio lo mostrava e il telefono no, pur avendo gli stessi dati: [ScoreDisplay] porta
     * periodLabel e servingSide, e il telefono li spediva al polso per poi buttarne via meta'.
     * In un padel al meglio di tre, "che set stiamo giocando" serve a chi guarda il tabellone
     * almeno quanto il punteggio. Va nello spazio lasciato libero dal cronometro spento. Il testo
     * cambia, la vista no: resta sempre in barra (vuota, nel calcio) e il pallino del servizio
     * accanto al nome e' INVISIBLE e non GONE, cosi' niente cambia misura a partita in corso.
     */
    private fun bindPeriod(display: ScoreDisplay) {
        val disponibile = matchPeriodTextView.width - matchPeriodTextView.compoundPaddingLeft - matchPeriodTextView.compoundPaddingRight
        // A partita finita chi ha vinto sta in grande sotto i fogli: la barra torna a dire solo lo sport.
        matchPeriodTextView.text =
            testoDellaBarra(
                this,
                viewModel.activeSport.value ?: SportRegistry.FOOTBALL,
                if (display.matchOver) display.copy(matchOver = false, servingSide = null) else display,
                viewModel.team1Name.value.orEmpty(),
                viewModel.team2Name.value.orEmpty(),
                // Non ancora misurata: niente da accorciare, ci pensa il listener del layout.
            ) { candidato -> disponibile <= 0 || matchPeriodTextView.paint.measureText(candidato) <= disponibile }
        mostraIlServizio(
            findViewById<View>(android.R.id.content),
            display,
            viewModel.team1Name.value.orEmpty(),
            viewModel.team2Name.value.orEmpty(),
            rose(),
        )
    }

    /** Game e set in fondo a ogni foglio, dal punto di vista del suo lato; vuoto nel calcio. */
    private fun scriviIlDettaglio(display: ScoreDisplay) {
        // Dalla partita e non dallo sport: il padel si gioca a set unico o a piu' set.
        val aPiuSet = (viewModel.formatoDeiSet()?.sets ?: 1) > 1
        val superTieBreak = inSuperTieBreak(display.periodLabel)
        listOf(
            R.id.team1_detail_textview to display.side1Secondary,
            R.id.team2_detail_textview to display.side2Secondary,
        ).forEach { (id, secondario) ->
            val vista = findViewById<TextView>(id)
            vista.text = testoDelDettaglio(vista, dettaglioDelLato(secondario, display.matchOver, aPiuSet, superTieBreak), aPiuSet)
        }
    }

    /**
     * Un colpo breve di sistema, non piu' la sequenza da 500ms che partiva a ogni + in tutti gli
     * sport: nel padel, con un punto ogni pochi secondi, durava quasi quanto lo scambio di tocchi.
     * Un game chiuso o la fine della partita lo sostituiscono con un colpo piu' deciso (doppio o
     * pesante): una vibrazione nuova interrompe quella in corso, quindi ne parte una sola.
     */
    private fun playGoalVibrationPattern(riscontro: RiscontroDelPunto) {
        val effetto =
            when (riscontro) {
                RiscontroDelPunto.NESSUNO -> VibrationEffect.EFFECT_CLICK
                RiscontroDelPunto.GAME_CHIUSO -> VibrationEffect.EFFECT_DOUBLE_CLICK
                RiscontroDelPunto.PARTITA_FINITA -> VibrationEffect.EFFECT_HEAVY_CLICK
            }
        vibrator?.vibrate(VibrationEffect.createPredefined(effetto))
    }

    /**
     * Lo schermo resta acceso finche' c'e' una partita viva, e torna a seguire il timeout di
     * sistema appena finisce o ne comincia una nuova. Senza, fra un punto e l'altro lo schermo si
     * spegneva e a bordo campo andava sbloccato a ogni punto.
     */
    private fun aggiornaSchermoAcceso() {
        val acceso =
            schermoDaTenereAcceso(
                viewModel.matchEvents.value,
                viewModel.scoreDisplay.value?.matchOver == true,
            )
        if (acceso) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /**
     * "Aggiungi un giocatore". Con un gruppo di Padel Elite (padel, accesso, gruppo scelto) l'elenco offre anche
     * la rosa della dashboard, senza averla collegata prima: vedi [mostraLaSceltaConLaDashboard]. Senza, e' il
     * dialogo di sempre coi giocatori dell'app. [alPostoDi] e' chi si sta correggendo a partita iniziata.
     */
    private fun showAddPlayerToTeamDialog(
        team: Int,
        alPostoDi: PlayerWithRoles? = null,
    ) {
        if (!viewModel.sceltaDalGruppoPossibile()) {
            mostraIGiocatoriDellApp(team, alPostoDi)
            return
        }
        // In corso: la prima lettura della rosa puo' chiedere un attimo, e un secondo tocco non apre due dialoghi.
        val bottone = findViewById<Button>(if (team == 1) R.id.add_team1_player_button else R.id.add_team2_player_button)
        bottone.isEnabled = false
        lifecycleScope.launch {
            val elenco =
                try {
                    viewModel.elencoDellaScelta()
                } finally {
                    bottone.isEnabled = true
                }
            when {
                elenco == null -> mostraIGiocatoriDellApp(team, alPostoDi)
                elenco.voci.isEmpty() -> nessunGiocatoreDisponibile(team, alPostoDi)
                else -> mostraLaSceltaConLaDashboard(team, elenco, alPostoDi)
            }
        }
    }

    /** Una riga della rosa: prima della partita il nome si cambia nella sua pagina, dopo si toglie o si corregge. */
    private fun toccaChiGioca(
        giocatore: PlayerWithRoles,
        team: Int,
    ) {
        val rosa = (if (team == 1) viewModel.team1Players else viewModel.team2Players).value.orEmpty()
        if (siScrivonoINomi()) apriINomi(team, rosa.indexOf(giocatore) + 1) else showRemovePlayerDialog(giocatore, team)
    }

    /** Dal comando sotto una rosa: prima della partita la pagina dei nomi, sul primo posto libero. */
    private fun aggiungiUnGiocatore(team: Int) {
        if (siScrivonoINomi()) apriINomi(team, rose()[team - 1].size + 1) else showAddPlayerToTeamDialog(team)
    }

    /** Nessuno da scegliere: per aggiungere si scrive un nome nuovo, per correggere si passa da Giocatori. */
    private fun nessunGiocatoreDisponibile(
        team: Int,
        alPostoDi: PlayerWithRoles?,
    ) {
        if (alPostoDi == null) {
            apriINomi(team, rose()[team - 1].size + 1)
            return
        }
        snackbarSopraLaStriscia(getString(R.string.no_available_players), Snackbar.LENGTH_LONG)
            .setAction(getString(R.string.manage)) {
                startActivity(Intent(this, PlayersManagementActivity::class.java))
            }.show()
    }

    /** Il titolo dell'elenco dei giocatori: dove va chi si sceglie, o al posto di chi. */
    private fun titoloDellaScelta(
        team: Int,
        alPostoDi: PlayerWithRoles?,
    ): String =
        if (alPostoDi == null) {
            getString(R.string.add_player_title, team)
        } else {
            getString(R.string.correct_player_choice_title, alPostoDi.player.playerName)
        }

    private fun mostraIGiocatoriDellApp(
        team: Int,
        alPostoDi: PlayerWithRoles?,
    ) {
        val allPlayers = viewModel.allPlayers.value ?: emptyList()
        // Chi e' gia' in campo, da una parte o dall'altra: la partita salvata tiene un lato solo per giocatore, e chi
        // stava in tutte e due le squadre ne perdeva una. L'elenco con la dashboard lo faceva gia'.
        val teamPlayerIds =
            (viewModel.team1Players.value.orEmpty() + viewModel.team2Players.value.orEmpty()).map { it.player.playerId }.toSet()
        val availablePlayers =
            allPlayers.filter { playerWithRoles ->
                !teamPlayerIds.contains(playerWithRoles.player.playerId)
            }

        if (availablePlayers.isEmpty()) {
            nessunGiocatoreDisponibile(team, alPostoDi)
            return
        }

        val playerNames = availablePlayers.map { it.player.playerName }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(titoloDellaScelta(team, alPostoDi))
            .setItems(playerNames) { _, which -> mettiInSquadra(availablePlayers[which], team, alPostoDi) }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun mettiInSquadra(
        selectedPlayer: PlayerWithRoles,
        team: Int,
        alPostoDi: PlayerWithRoles?,
    ) {
        if (alPostoDi != null) {
            viewModel.sostituisciGiocatore(alPostoDi, selectedPlayer, team)
            snackbarSopraLaStriscia(
                getString(R.string.player_corrected_message, selectedPlayer.player.playerName, alPostoDi.player.playerName),
                Snackbar.LENGTH_SHORT,
            ).show()
            return
        }
        viewModel.addPlayerToTeam(selectedPlayer, team)
        val teamName = if (team == 1) viewModel.team1Name.value else viewModel.team2Name.value
        snackbarSopraLaStriscia(
            getString(R.string.player_added_message, selectedPlayer.player.playerName, teamName),
            Snackbar.LENGTH_SHORT,
        ).show()
    }

    /** Mette in squadra il giocatore dell'app [localId] (appena creato, o gia' esistente); se non si trova lo dice. */
    private fun mettiInSquadra(
        localId: Int?,
        team: Int,
        alPostoDi: PlayerWithRoles?,
    ) {
        lifecycleScope.launch {
            val giocatore = localId?.let { viewModel.giocatoreDellApp(it) }
            if (giocatore == null) {
                snackbarSopraLaStriscia(getString(R.string.scelta_dashboard_failed), Snackbar.LENGTH_LONG).show()
            } else {
                mettiInSquadra(giocatore, team, alPostoDi)
            }
        }
    }

    /**
     * L'elenco con le sezioni: prima la rosa del gruppo (chi e' collegato lo dice, chi non lo e' "si aggiunge
     * all'app" quando lo si sceglie), poi chi c'e' solo nell'app, cosi' una partita mista resta possibile. Se la
     * dashboard non ha risposto la sezione lo dice e restano i giocatori dell'app.
     */
    private fun mostraLaSceltaConLaDashboard(
        team: Int,
        elenco: ElencoDellaScelta,
        alPostoDi: PlayerWithRoles?,
    ) {
        val righe = righeDellaScelta(this, elenco)
        MaterialAlertDialogBuilder(this)
            .setTitle(titoloDellaScelta(team, alPostoDi))
            .setAdapter(RigheDelDialogo(this, righe)) { _, which ->
                when (val voce = elenco.voci[which]) {
                    is VoceDellaScelta.Intestazione -> {
                        Unit
                    }

                    is VoceDellaScelta.SoloNellApp -> {
                        mettiInSquadra(voce.localId, team, alPostoDi)
                    }

                    is VoceDellaScelta.DallaDashboard -> {
                        if (voce.localId != null) {
                            mettiInSquadra(voce.localId, team, alPostoDi)
                        } else {
                            scegliDallaDashboard(elenco.gruppo, voce.remote, team, alPostoDi)
                        }
                    }
                }
            }.setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    /** Un giocatore della dashboard non ancora nell'app: nasce adesso, o se c'e' un omonimo decide l'utente. */
    private fun scegliDallaDashboard(
        gruppo: String,
        remote: RemotePlayer,
        team: Int,
        alPostoDi: PlayerWithRoles?,
    ) {
        lifecycleScope.launch {
            when (val esito = viewModel.scegliDallaDashboard(gruppo, remote)) {
                null -> snackbarSopraLaStriscia(getString(R.string.scelta_dashboard_failed), Snackbar.LENGTH_LONG).show()
                is SceltaDallaDashboard.Pronto -> mettiInSquadra(esito.localId, team, alPostoDi)
                is SceltaDallaDashboard.Omonimi -> chiediSeELoStesso(gruppo, esito, team, alPostoDi)
            }
        }
    }

    /**
     * Nell'app c'e' gia' qualcuno con lo stesso nome. Nella dashboard spesso c'e' solo il cognome, quindi non si
     * unisce da solo: per ogni omonimo le partite giocate e l'ultima (quando, con chi, contro chi), e l'ultima
     * riga e' "un'altra persona", che crea un giocatore nuovo. Annulla non scrive niente.
     */
    private fun chiediSeELoStesso(
        gruppo: String,
        omonimi: SceltaDallaDashboard.Omonimi,
        team: Int,
        alPostoDi: PlayerWithRoles?,
    ) {
        val righe = righeDellaDomanda(this, omonimi.remote.name, omonimi.candidati)
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.scelta_same_person_title, omonimi.remote.name))
            .setAdapter(RigheDelDialogo(this, righe)) { _, which ->
                // La riga 0 e' la spiegazione (non si tocca); poi gli omonimi; l'ultima e' "un'altra persona".
                if (which == 0) return@setAdapter
                val candidato = omonimi.candidati.getOrNull(which - 1)
                lifecycleScope.launch {
                    val id =
                        if (candidato != null) {
                            viewModel.unisciAllOmonimo(gruppo, omonimi.remote, candidato.localId)
                        } else {
                            viewModel.creaDallaDashboard(gruppo, omonimi.remote)
                        }
                    mettiInSquadra(id, team, alPostoDi)
                }
            }.setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun showRemovePlayerDialog(
        playerWithRoles: PlayerWithRoles,
        team: Int,
    ) {
        if (viewModel.postoInPartita(playerWithRoles, team)) {
            chiediDiCorreggere(playerWithRoles, team)
            return
        }
        val teamName = if (team == 1) viewModel.team1Name.value else viewModel.team2Name.value
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.remove_player_title))
            .setMessage(getString(R.string.remove_player_message, playerWithRoles.player.playerName, teamName))
            .setPositiveButton(getString(R.string.remove)) { _, _ ->
                viewModel.removePlayerFromTeam(playerWithRoles, team)
                snackbarSopraLaStriscia(
                    getString(R.string.player_removed_message, playerWithRoles.player.playerName, teamName),
                    Snackbar.LENGTH_SHORT,
                ).show()
            }.setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    /**
     * A partita a coppie iniziata un giocatore non si toglie: si corregge il nome sbagliato, e il messaggio dice
     * che le coppie della prossima partita si fanno dopo aver salvato questa.
     */
    private fun chiediDiCorreggere(
        playerWithRoles: PlayerWithRoles,
        team: Int,
    ) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.correct_player_title)
            .setMessage(getString(R.string.correct_player_message, playerWithRoles.player.playerName))
            .setPositiveButton(R.string.correct_player_choose) { _, _ -> showAddPlayerToTeamDialog(team, playerWithRoles) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onScorerSelected(
        playerWithRoles: PlayerWithRoles,
        teamId: Int,
        engineIndex: Int,
    ) {
        // Il messaggio solo se l'attribuzione e' avvenuta: il punto puo' essere sparito nel frattempo.
        if (viewModel.attributeScorer(engineIndex, playerWithRoles)) {
            mostraMessaggioInStriscia(
                getString(R.string.strip_msg_goal_by, playerWithRoles.player.playerName),
            )
        }
    }

    /**
     * Il dialogo di TERMINA. Il messaggio viene dal display (vedi [testoDelDialogoDiFine]): a
     * partita chiusa e' PARTITA FINITA con chi ha vinto e il positivo dice SALVA. SCARTA e' in
     * #FF6E6E, solo qui: e' il comando che butta via la partita.
     */
    private fun showEndMatchConfirmation() {
        val team1Name = viewModel.team1Name.value ?: getString(R.string.label_team_1)
        val team2Name = viewModel.team2Name.value ?: getString(R.string.label_team_2)
        val display = viewModel.scoreDisplay.value ?: return
        val sport = viewModel.activeSport.value ?: SportRegistry.FOOTBALL
        val testo = testoDelDialogoDiFine(this, sport, display, team1Name, team2Name, modalitaAGame(sport))

        // "Invia anche a Padel Elite": solo con la funzione configurata, nel padel e con un file
        // esportabile. L'identificativo si prende ORA: la chiusura azzera la partita in corso.
        val padelElite = (application as ScoreboardEssentialApplication).padelElite
        val uuidDaInviare = viewModel.currentMatchUuid
        val inviaBox =
            if (padelElite.isEnabled && sport == SportRegistry.PADEL && uuidDaInviare != null &&
                viewModel.buildExport() is ExportResult.Ready
            ) {
                MaterialCheckBox(this).apply {
                    setText(R.string.padel_elite_send_in_dialog)
                    minHeight = resources.getDimensionPixelSize(R.dimen.control_touch)
                }
            } else {
                null
            }

        // "Prossima partita della serata": con una serata in corso e acceso di default; dopo il salvataggio
        // apre la Serata, che ha gia' proposto le coppie successive.
        val serataBox =
            if (viewModel.sportDellaSerata() && viewModel.serataInCorso()?.inGioco != null) {
                MaterialCheckBox(this).apply {
                    setText(R.string.serata_next_in_dialog)
                    isChecked = true
                    minHeight = resources.getDimensionPixelSize(R.dimen.control_touch)
                }
            } else {
                null
            }

        // Solo a set unico finito: chi gioca cosi' salva con lo stesso tocco di prima.
        val continua =
            if (viewModel.puoContinuareAlMeglioDiTre()) {
                LayoutInflater.from(this).inflate(R.layout.bottone_continua_al_meglio, null) as Button
            } else {
                null
            }

        val dialogo =
            MaterialAlertDialogBuilder(this)
                .setTitle(testo.titolo)
                .setMessage(testo.messaggio)
                .apply {
                    val caselle = listOfNotNull(inviaBox, serataBox, continua)
                    if (caselle.isNotEmpty()) {
                        val margine = resources.getDimensionPixelSize(R.dimen.space_24)
                        setView(
                            android.widget.LinearLayout(this@MainActivity).apply {
                                orientation = android.widget.LinearLayout.VERTICAL
                                setPadding(margine, 0, margine, 0)
                                caselle.forEach { addView(it) }
                            },
                        )
                    }
                }.setPositiveButton(getString(if (testo.salva) R.string.btn_save_match else R.string.btn_end_match)) { _, _ ->
                    if (viewModel.endMatch()) {
                        snackbarSopraLaStriscia(getString(R.string.match_saved), Snackbar.LENGTH_LONG).show()
                        // Se l'invio ha bisogno dell'accesso apre la sua schermata: la Serata non le si mette sopra
                        // (le due schermate in fila), si riapre dalla scheda quando l'accesso e' fatto.
                        var invioHaApertoUnaSchermata = false
                        if (inviaBox?.isChecked == true && uuidDaInviare != null) {
                            when (padelElite.send(uuidDaInviare)) {
                                it.vantaggi.scoreboardessential.padelelite.SendOutcome.NEED_LOGIN,
                                it.vantaggi.scoreboardessential.padelelite.SendOutcome.NEED_GROUP,
                                -> {
                                    startActivity(
                                        it.vantaggi.scoreboardessential.padelelite.PadelEliteActivity
                                            .intent(this),
                                    )
                                    invioHaApertoUnaSchermata = true
                                }

                                else -> {
                                    Unit
                                }
                            }
                        }
                        // Salvata: la partita e' finita, anche se il motore si svuota un attimo dopo.
                        if (serataBox?.isChecked == true && !invioHaApertoUnaSchermata) apriLaSerata(inCorso = false)
                    } else {
                        snackbarSopraLaStriscia(getString(R.string.match_not_started_error), Snackbar.LENGTH_LONG).show()
                    }
                }.setNeutralButton(getString(R.string.btn_discard_match)) { _, _ ->
                    // "Termina" salva, "scarta" butta via: due intenzioni diverse, due comandi
                    // diversi. Prima esisteva solo la prima, quindi una partita cominciata per
                    // sbaglio poteva solo finire nello storico.
                    val messaggio =
                        if (viewModel.discardMatch()) R.string.match_discarded else R.string.match_not_started_error
                    snackbarSopraLaStriscia(getString(messaggio), Snackbar.LENGTH_LONG).show()
                }.setNegativeButton(getString(if (continua != null) R.string.label_close_sheet else R.string.continue_action), null)
                .show()
        continua?.setOnClickListener {
            dialogo.dismiss()
            viewModel.continuaAlMeglioDiTre()
        }
        // Un solo primario nel dialogo: SALVA e' pieno, SCARTA e CONTINUA sono testo primario (la parola dice il resto).
        dialogo.getButton(DialogInterface.BUTTON_NEUTRAL).setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        dialogo.getButton(DialogInterface.BUTTON_NEGATIVE).setTextColor(ContextCompat.getColor(this, R.color.text_primary))
    }

    // Il tempo sta nel testo del pulsante della barra: e' il pulsante a dire se corre, col glifo.
    private fun updateTimerTextView(timeInMillis: Long) {
        timerStartButton.text = TimeUtils.formatTime(timeInMillis)
    }

    /**
     * Il valore dello slot del portiere. Lo slot e' sempre in barra nel calcio (lo decide
     * applyCapabilities): prima la riga spariva a 0 e sotto tutto saltava proprio alla scadenza.
     * Fermo o a 00:00 e' grigio (testo secondario), in corso e' testo primario: la stessa scelta del polso.
     */
    private fun updateKeeperTimerTextView(timeInMillis: Long) {
        val inCorso = timeInMillis > 0 && viewModel.isKeeperTimerRunning.value == true
        val stato = statoDelPortiere(inCorso, viewModel.isKeeperTimerExpired.value == true)
        // Fermo dice da quanto parte. Il servizio, prima del primo conto, manda zero: con la durata predefinita lo slot
        // diceva «00:00» (e TalkBack «fermo, 00:00») e con una scelta a mano «06:00».
        val daMostrare = if (stato == StatoPortiere.FERMO && timeInMillis <= 0) viewModel.durataDelPortiere else timeInMillis
        val conto = TimeUtils.formatTime(daMostrare)
        val scaduto = stato == StatoPortiere.SCADUTO
        // SCADUTO: slot pieno status_error con «CAMBIO» in background_canvas (5,08:1). L'errore e' un riempimento e
        // lo sfondo l'inchiostro, come nelle zone +; il conto in corso e' testo primario.
        val nero = ContextCompat.getColor(foglio1.context, R.color.background_canvas)
        val rosso = ContextCompat.getColor(foglio1.context, R.color.status_error)
        keeperSlot.setCardBackgroundColor(if (scaduto) rosso else Color.TRANSPARENT)
        keeperSlot.strokeColor = if (scaduto) rosso else ContextCompat.getColor(foglio1.context, R.color.border_strong)
        keeperTimerLabel.setTextColor(if (scaduto) nero else ContextCompat.getColor(foglio1.context, R.color.text_secondary))
        keeperTimerTextView.text = if (scaduto) getString(R.string.label_keeper_change) else conto
        keeperTimerTextView.setTextSize(TypedValue.COMPLEX_UNIT_PX, if (scaduto) dimensioneDelCambio() else dimensioneDelConto)
        keeperTimerTextView.setTextColor(
            when {
                scaduto -> nero
                inCorso -> ContextCompat.getColor(foglio1.context, R.color.text_primary)
                else -> ContextCompat.getColor(foglio1.context, R.color.text_secondary)
            },
        )
        keeperSlot.contentDescription = descrizioneDelPortiere(this, stato, conto)
    }

    /**
     * La dimensione di «CAMBIO»: quella del conto, ridotta quanto basta perche' la parola non sia
     * piu' larga di «00:00». Lo slot e' largo quanto il suo testo piu' largo, e per tutta la partita
     * non deve cambiare misura: se la parola fosse piu' larga del conto, alla scadenza la barra si
     * stringerebbe e lo spazio lasciato libero sposterebbe i comandi accanto (laZonaPiuNonSiSposta).
     */
    private fun dimensioneDelCambio(): Float {
        val larghezzaDelConto = larghezzaDelContoPiuLargo()
        val larghezzaDellaParola = misuraDelConto().measureText(getString(R.string.label_keeper_change))
        if (larghezzaDellaParola <= larghezzaDelConto) return dimensioneDelConto
        return dimensioneDelConto * larghezzaDelConto / larghezzaDellaParola
    }

    private fun misuraDelConto() = Paint(keeperTimerTextView.paint).apply { textSize = dimensioneDelConto }

    /**
     * Il conto piu' largo, «88:88» fra le coppie di cifre uguali: le cifre del carattere non sono
     * tutte larghe uguale (due pixel di differenza fra «02:00» e «00:00» sono bastati a far muovere
     * lo slot). Il valore ha questa come larghezza minima, cosi' lo slot misura sempre lo stesso,
     * qualunque sia il conto o CAMBIO.
     */
    private fun larghezzaDelContoPiuLargo(): Float {
        val misura = misuraDelConto()
        return ('0'..'9').maxOf { cifra -> misura.measureText("$cifra$cifra:$cifra$cifra") }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun startStopTimer(view: View) {
        android.util.Log.d("MainActivity", "START/STOP timer button clicked")
        viewModel.startStopMatchTimer()

        // Verifica lo stato del timer dopo 1 secondo
        view.postDelayed({
            val isRunning = viewModel.isMatchTimerRunning.value ?: false
            android.util.Log.d("MainActivity", "Timer running state: $isRunning")
        }, 1000)
    }

    @Suppress("UNUSED_PARAMETER")
    fun resetTimer(view: View) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.reset_timer_title))
            .setMessage(getString(R.string.reset_timer_message))
            .setPositiveButton(getString(R.string.reset)) { _, _ ->
                viewModel.resetMatchTimer()
            }.setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun intitolaLaSquadra(
        @IdRes rosa: Int,
        nome: String?,
        @StringRes predefinito: Int,
    ) {
        findViewById<TextView>(rosa).text = EtichettaSquadra.mostrato(nome, getString(predefinito))
    }
}

/**
 * Se lo schermo va tenuto acceso: almeno un punto segnato e partita non finita.
 *
 * Un punto e non un avvio: una partita aperta e mai giocata non deve tenere acceso il telefono in
 * tasca. Finita la partita, o cominciata la nuova che svuota il registro, lo schermo torna al
 * timeout di sistema. Sta fuori dall'Activity perche' sotto Robolectric MainActivity non si
 * monta: cosi' la decisione si prova da sola.
 */
internal fun schermoDaTenereAcceso(
    eventi: List<MatchEvent>?,
    partitaFinita: Boolean,
): Boolean = !partitaFinita && eventi.orEmpty().any { it.type == MatchEventType.SCORE }

/** Quello che si legge su un foglio: se cambia, il foglio gira. Nome e colore non contano, non sono un punto. */
internal fun facciaDelFoglio(
    lato: Int,
    display: ScoreDisplay,
): List<Any?> {
    val vincitore = vincitoreDellaPartita(display)
    return if (lato == 2) {
        listOf(display.side2Primary, display.side2Secondary, vincitore != null && vincitore != lato)
    } else {
        listOf(display.side1Primary, display.side1Secondary, vincitore != null && vincitore != lato)
    }
}

internal fun ScoreDisplay.inParole() = TabelloneInParole(side1Primary, side2Primary, side1Secondary)

/**
 * Il colore della squadra sulla zona +: pieno, col glifo in [TeamInk] (nero o bianco puro, almeno 4,58:1 con
 * qualsiasi colore). Un colore quasi nero sul nero del gioco prende il filo di ferro ([Cartelli.contorno]).
 */
internal fun applicaColoreDiSquadra(
    cartelli: Cartelli,
    zona: MaterialCardView,
    glifo: ImageView,
    colore: Int,
) {
    zona.setCardBackgroundColor(colore)
    // Nessuna increspatura: il riscontro del tocco e' la pressione condivisa (scala 0,97 e opacita' 0,85).
    zona.rippleColor = ColorStateList.valueOf(Color.TRANSPARENT)
    val (filo, spessore) = cartelli.contorno(colore)
    zona.strokeColor = filo ?: Color.TRANSPARENT
    zona.strokeWidth = spessore.toInt()
    glifo.imageTintList = ColorStateList.valueOf(TeamInk.on(colore))
}

/**
 * Il foglio di un lato: il disegno col colore della squadra e l'inchiostro di tutto quello che ci sta scritto.
 * [foglio] contiene le viste di quel lato; [perso] lo spegne a partita finita.
 */
internal fun dipingiIlFoglio(
    cartelli: Cartelli,
    foglio: View,
    lato: Int,
    colore: Int,
    perso: Boolean,
) {
    val prima = lato == 1
    foglio.findViewById<View>(if (prima) R.id.team1_foglio_faccia else R.id.team2_foglio_faccia).background =
        cartelli.foglioDiGioco(colore, lato, perso)
    val testata = cartelli.inchiostroDellaTestata(colore, lato, perso)
    foglio.findViewById<TextView>(if (prima) R.id.team1_name_textview else R.id.team2_name_textview).setTextColor(testata)
    foglio.findViewById<TextView>(if (prima) R.id.team1_serve_next else R.id.team2_serve_next).setTextColor(testata)
    foglio.findViewById<MaterialButton>(if (prima) R.id.team1_subtract_button_card else R.id.team2_subtract_button_card).apply {
        setTextColor(testata)
        strokeColor = ColorStateList.valueOf(testata)
    }
    val pallini =
        if (prima) {
            listOf(R.id.team1_serve_dot, R.id.team1_serve_dot_second)
        } else {
            listOf(R.id.team2_serve_dot, R.id.team2_serve_dot_second)
        }
    pallini.forEach { foglio.findViewById<View>(it).backgroundTintList = ColorStateList.valueOf(testata) }
    foglio
        .findViewById<TextView>(if (prima) R.id.team1_score_textview else R.id.team2_score_textview)
        .setTextColor(cartelli.inchiostroDellaCifra(colore, perso))
    foglio
        .findViewById<TextView>(if (prima) R.id.team1_detail_textview else R.id.team2_detail_textview)
        .setTextColor(cartelli.inchiostroDelTesto(colore, perso))
}

/**
 * A partita finita chi ha vinto prende il posto delle zone +, con una dissolvenza di duration_fast; quando la
 * partita si riapre (annulla) il contrario. Le due viste occupano lo stesso spazio: niente si sposta, e quella
 * nascosta e' INVISIBLE, quindi non si tocca e TalkBack non la legge.
 */
internal fun scambiaZoneEdEsito(
    zone: View,
    esito: View,
    finita: Boolean,
) {
    val entra = if (finita) esito else zone
    val esce = if (finita) zone else esito
    esce.animate().cancel()
    esce.visibility = View.INVISIBLE
    if (entra.visibility == View.VISIBLE) return
    entra.visibility = View.VISIBLE
    if (!entra.isLaidOut || MovimentoRidotto.attivo(entra.context)) {
        entra.alpha = 1f
        return
    }
    entra.alpha = 0f
    entra
        .animate()
        .alpha(1f)
        .setDuration(entra.resources.getInteger(R.integer.duration_fast).toLong())
        .setInterpolator(AnimationUtils.loadInterpolator(entra.context, R.interpolator.ease_standard))
}

/**
 * "Game 3", "Set 1  Game 3" ("Set 1" nel super tie-break) o, a partita finita in piu' set, "Set  6  3  7": la parola piccola, il numero nel
 * carattere dei cartelli. A set unico finito il numero grande e' gia' il risultato e non c'e' niente da ripetere.
 */
internal fun testoDelDettaglio(
    vista: TextView,
    dettaglio: DettaglioDelLato?,
    aPiuSet: Boolean,
): CharSequence {
    val risorse = vista.resources
    val testo = SpannableStringBuilder()
    val carattere = ResourcesCompat.getFont(vista.context, SharedR.font.anton_cifre)
    val misura = risorse.getDimensionPixelSize(R.dimen.foglio_dettaglio_cifra)

    fun numero(valore: Int) {
        testo.append("\u2002")
        val inizio = testo.length
        testo.append(valore.toString())
        carattere?.let { testo.setSpan(TypefaceSpan(it), inizio, testo.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        testo.setSpan(AbsoluteSizeSpan(misura), inizio, testo.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    if (dettaglio == null) return testo
    if (dettaglio.game == null) {
        if (!aPiuSet) return testo
        testo.append(risorse.getString(R.string.caption_set))
        if (dettaglio.setChiusi.isEmpty()) dettaglio.set?.let { numero(it) }
        dettaglio.setChiusi.forEachIndexed { i, game ->
            if (i > 0) testo.append(" ")
            numero(game)
        }
        return testo
    }
    dettaglio.set?.let {
        testo.append(risorse.getString(R.string.caption_set))
        numero(it)
        testo.append("   ")
    }
    testo.append(risorse.getString(R.string.caption_game))
    numero(dettaglio.game!!)
    return testo
}

/**
 * Scrive il nome sulla card e lo mette anche nella descrizione del contenitore cliccabile.
 *
 * Il contenitore aveva la descrizione fissa "Modifica nome Squadra 1": TalkBack legge quella e non
 * il testo dentro, cosi' il nome della squadra non si sentiva mai. Sta fuori dall'Activity perche'
 * sotto Robolectric MainActivity non si monta.
 */
internal fun mostraNomeSquadra(
    contenitore: View,
    testo: TextView,
    nome: String,
) {
    testo.text = nome
    contenitore.contentDescription = contenitore.context.getString(R.string.cd_edit_team_name, nome)
}

/**
 * Il -1 accanto al nome negli sport a punti, il dettaglio (game, set) sotto la cifra in quelli a set: mai tutti e due.
 * Fuori dall'Activity perche' lo usano anche le immagini del negozio, che mostravano il -1 nel padel e non i game.
 */
internal fun mostraMenoUnoODettaglio(
    radice: View,
    sportASet: Boolean,
) {
    listOf(R.id.team1_subtract_button_card, R.id.team2_subtract_button_card).forEach {
        radice.findViewById<View>(it).visibility = if (sportASet) View.GONE else View.VISIBLE
    }
    listOf(R.id.team1_detail_textview, R.id.team2_detail_textview).forEach {
        radice.findViewById<View>(it).visibility = if (sportASet) View.VISIBLE else View.GONE
    }
}

/**
 * Lo slot dei pallini del servizio c'e' solo negli sport che hanno il servizio (padel e tennis).
 * Nel calcio non servirebbe a niente e a 360dp con testo grande rubava 34dp al nome della squadra
 * ("Squa..."). Si decide al cambio sport come ogni altra visibilita' della colonna di gioco, mai
 * a partita in corso. Sta fuori dall'Activity perche' sotto Robolectric MainActivity non si monta.
 */
internal fun mostraGliSlotDelServizio(
    righeDeiNomi: View,
    sportConServizio: Boolean,
) {
    for (id in listOf(R.id.team1_serve_slot, R.id.team2_serve_slot)) {
        val slot = righeDeiNomi.findViewById<View>(id)
        slot.visibility = if (sportConServizio) View.VISIBLE else View.GONE
        // [mostraIlServizio] lo toglie quando il nome della coppia sono le sue sigle, e lo rimette solo qui.
        slot.setTag(R.id.team1_serve_slot, sportConServizio)
    }
}

/**
 * Le due squadre del foglio PARTITA (rose e coppie) stanno affiancate; col testo dal 150% in su, o prima
 * se lo schermo e' stretto (320dp al 130%), una sotto l'altra, a tutta larghezza. Affiancate a 360dp col testo al 200% la colonna era piu' stretta di
 * una parola sola («Squadra 1: nessuna formazione» andava a capo dentro «forma-zione»). Si decide
 * alla creazione, come la scala dei caratteri. Sta fuori dall'Activity per i test.
 */
internal fun impilaLeSquadre(
    riga: LinearLayout,
    scalaCaratteri: Float,
    larghezzaDp: Int,
) {
    val entranoAffiancate = scalaCaratteri < SCALA_SQUADRE_IMPILATE && larghezzaDp / scalaCaratteri >= LARGHEZZA_PER_AFFIANCARE
    if (entranoAffiancate) return
    riga.orientation = LinearLayout.VERTICAL
    val stacco = riga.resources.getDimensionPixelSize(R.dimen.space_16)
    for (indice in 0 until riga.childCount) {
        val figlio = riga.getChildAt(indice)
        val parametri = figlio.layoutParams as LinearLayout.LayoutParams
        parametri.width = LinearLayout.LayoutParams.MATCH_PARENT
        parametri.height = LinearLayout.LayoutParams.WRAP_CONTENT
        parametri.weight = 0f
        parametri.marginStart = 0
        parametri.marginEnd = 0
        parametri.topMargin = if (indice == 0) 0 else stacco
        figlio.layoutParams = parametri
    }
}

/**
 * Chi serve, accanto al nome della coppia.
 *
 * Se il nome della coppia sono le sue sigle ("VAN/GLO", [EtichettaSquadra]), un pallino dice che la coppia batte e
 * la sigla di chi batte e' in 600 (l'altra in 400): si legge sempre chi batte e quale coppia e' la propria, come
 * sull'orologio. Niente colore: l'inchiostro e' quello della testata del foglio.
 *
 * Altrimenti (un nome scelto, nessuna rosa) i pallini: uno se batte il primo giocatore della
 * squadra, due se batte il secondo. Niente nomi e niente numeri: la barra dice gia' chi serve, qui si
 * dice quale dei due. Il singolare ha un solo giocatore per lato, quindi un pallino. Lo slot ha
 * sempre la larghezza di due pallini e quelli spenti sono INVISIBLE e non GONE, cosi' nulla si
 * sposta. Sta fuori dall'Activity perche' sotto Robolectric MainActivity non si monta.
 *
 * TalkBack non vede i pallini uno a uno: lo slot ha una descrizione sola, e solo mentre la
 * squadra serve, che dice chi batte.
 */
internal fun mostraIlServizio(
    radice: View,
    display: ScoreDisplay,
    nome1: String,
    nome2: String,
    rose: List<List<String>> = emptyList(),
) {
    val lati =
        listOf(
            listOf(R.id.team1_name_container, R.id.team1_serve_slot, R.id.team1_serve_dot, R.id.team1_serve_dot_second),
            listOf(R.id.team2_name_container, R.id.team2_serve_slot, R.id.team2_serve_dot, R.id.team2_serve_dot_second),
        )
    lati.forEachIndexed { indice, ids ->
        val nome = if (indice == 0) nome1 else nome2
        val serve = display.servingSide == indice + 1
        val slot = radice.findViewById<View>(ids[1])
        val sigle = sigleNelNome(indice + 1, nome, rose)
        val conServizio = slot.getTag(R.id.team1_serve_slot) as? Boolean ?: true
        slot.visibility = if (conServizio) View.VISIBLE else View.GONE
        radice.findViewById<TextView>(if (indice == 0) R.id.team1_name_textview else R.id.team2_name_textview)?.let { testo ->
            testo.text =
                if (sigle == null) {
                    nome
                } else {
                    nomeConChiBatte(testo, sigle, indiceDiChiServe(indice + 1, display.servingSide, display.servingPlayerSlot, sigle.size))
                }
        }
        radice.findViewById<View>(ids[2]).visibility = if (serve) View.VISIBLE else View.INVISIBLE
        radice.findViewById<View>(ids[3]).visibility =
            when {
                // Le sigle dicono gia' quale dei due batte: basta un pallino, e lo spazio va al nome.
                sigle != null -> View.GONE

                serve && display.servingPlayerSlot == 2 -> View.VISIBLE

                else -> View.INVISIBLE
            }
        val frase =
            when {
                !serve -> null
                display.servingPlayerSlot == 1 -> R.string.cd_serving_first_player
                display.servingPlayerSlot == 2 -> R.string.cd_serving_second_player
                else -> R.string.cd_serving
            }?.let { slot.context.getString(it, nome) }
        slot.contentDescription = frase
        slot.importantForAccessibility =
            if (frase == null) View.IMPORTANT_FOR_ACCESSIBILITY_NO else View.IMPORTANT_FOR_ACCESSIBILITY_YES
        // Il contenitore del nome e' un bersaglio solo: TalkBack legge la SUA descrizione e non
        // quella dei figli, quindi chi serve va detto anche li'.
        val modifica = slot.context.getString(R.string.cd_edit_team_name, nome)
        radice.findViewById<View>(ids[0]).contentDescription = if (frase == null) modifica else "$modifica. $frase"
    }
}

/**
 * Le sigle della coppia [lato] se il suo nome a schermo e' fatto proprio di quelle ("VAN/GLO": nessun
 * nome scelto e una o due persone per parte), altrimenti null.
 */
internal fun sigleNelNome(
    lato: Int,
    nome: String,
    rose: List<List<String>>,
): List<String>? {
    val coppie = sigleDelleCoppie(rose.getOrNull(0).orEmpty(), rose.getOrNull(1).orEmpty()) ?: return null
    val sigle = if (lato == 2) coppie.second else coppie.first
    return sigle.takeIf { it.joinToString(EtichettaSquadra.SEPARATORE) == nome }
}

/** Il nome "VAN/GLO" con la sigla [chiBatte] (0 o 1, null nessuna) in 600 e l'altra in 400: il pallino li' accanto dice che batte la coppia. */
private fun nomeConChiBatte(
    testo: TextView,
    sigle: List<String>,
    chiBatte: Int?,
): CharSequence {
    val nome = SpannableStringBuilder()
    val forte = ResourcesCompat.getFont(testo.context, SharedR.font.inter_semibold)
    val leggero = ResourcesCompat.getFont(testo.context, SharedR.font.inter_regular)
    sigle.forEachIndexed { i, sigla ->
        if (i > 0) nome.append(EtichettaSquadra.SEPARATORE)
        val inizio = nome.length
        nome.append(sigla)
        if (chiBatte == null) return@forEachIndexed
        (if (i == chiBatte) forte else leggero)?.let {
            nome.setSpan(TypefaceSpan(it), inizio, nome.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    return nome
}

/**
 * A fine game, per tre secondi, le sigle di chi serve adesso prendono il posto dei pallini, dalla
 * parte della squadra che serve, con il loro colore (bozza A di chi serve, 31 ottobre 2026). Due
 * stati, pallini e sigle, collegati da una dissolvenza incrociata di duration_fast; col movimento
 * ridotto il cambio e' secco. Sta fuori dall'Activity per i test, come [mostraIlServizio].
 *
 * Un altro cambio di punteggio entro i tre secondi la interrompe ([togliChiServe]). TalkBack non la
 * legge: chi serve e' gia' nella descrizione dello slot, e la striscia dice il game.
 */
internal fun mostraChiServe(
    radice: View,
    lato: Int,
    sigla: String,
    durataMs: Long = DURATA_MESSAGGIO_STRISCIA_MS,
) {
    togliChiServe(radice, subito = true)
    val (idPallini, idSigla) =
        if (lato ==
            2
        ) {
            R.id.team2_serve_dots to R.id.team2_serve_next
        } else {
            R.id.team1_serve_dots to R.id.team1_serve_next
        }
    val pallini = radice.findViewById<View>(idPallini) ?: return
    val testo = radice.findViewById<TextView>(idSigla) ?: return
    testo.text = sigla
    testo.visibility = View.VISIBLE
    if (MovimentoRidotto.attivo(radice.context)) {
        testo.alpha = 1f
        pallini.alpha = 0f
    } else {
        val durata = radice.resources.getInteger(R.integer.duration_fast).toLong()
        val curva = AnimationUtils.loadInterpolator(radice.context, R.interpolator.ease_standard)
        testo.alpha = 0f
        testo
            .animate()
            .alpha(1f)
            .setDuration(durata)
            .setInterpolator(curva)
        pallini
            .animate()
            .alpha(0f)
            .setDuration(durata)
            .setInterpolator(curva)
    }
    val fine = Runnable { togliChiServe(radice, subito = false) }
    // Dal looper principale e non dalla vista: una vista non ancora agganciata alla finestra tiene i
    // post in coda finche' non si aggancia.
    val principale = android.os.Handler(android.os.Looper.getMainLooper())
    testo.setTag(R.id.team1_serve_next, principale to fine)
    principale.postDelayed(fine, durataMs)
}

/** Rimette i pallini al posto delle sigle: con la dissolvenza alla fine dei tre secondi, [subito] se interrotta. */
internal fun togliChiServe(
    radice: View,
    subito: Boolean = true,
) {
    listOf(R.id.team1_serve_dots to R.id.team1_serve_next, R.id.team2_serve_dots to R.id.team2_serve_next).forEach { (idPallini, idSigla) ->
        val pallini = radice.findViewById<View>(idPallini) ?: return@forEach
        val testo = radice.findViewById<TextView>(idSigla) ?: return@forEach
        (testo.getTag(R.id.team1_serve_next) as? Pair<*, *>)?.let { (gestore, fine) ->
            (gestore as? android.os.Handler)?.removeCallbacks(fine as? Runnable ?: return@let)
        }
        testo.setTag(R.id.team1_serve_next, null)
        if (testo.visibility != View.VISIBLE) return@forEach
        testo.animate().cancel()
        pallini.animate().cancel()
        if (subito || MovimentoRidotto.attivo(radice.context)) {
            testo.visibility = View.GONE
            pallini.alpha = 1f
        } else {
            val durata = radice.resources.getInteger(R.integer.duration_fast).toLong()
            val curva = AnimationUtils.loadInterpolator(radice.context, R.interpolator.ease_standard)
            pallini
                .animate()
                .alpha(1f)
                .setDuration(durata)
                .setInterpolator(curva)
            testo
                .animate()
                .alpha(0f)
                .setDuration(durata)
                .setInterpolator(curva)
                .withEndAction { testo.visibility = View.GONE }
        }
    }
}

/**
 * La mattonella Statistiche c'e' solo con le [FunzioniExtra]. Senza, le altre tre stanno su una riga se ci stanno le
 * parole; se no Impostazioni va sotto, a tutta larghezza. Se le parole non stanno nemmeno in due colonne
 * le mattonelle vanno in colonna. Decide la misura delle parole, non una scala fissa: «Impostazioni» si spezzava in
 * «Impostazion-i» a 360dp gia' col testo normale. Sta fuori dall'Activity per i test.
 */
internal fun mostraLeStatistiche(gruppo: ViewGroup) {
    val statistiche = gruppo.findViewById<View>(R.id.statistics_button)
    statistiche.visibility = if (FunzioniExtra.attive) View.VISIBLE else View.GONE
    val prima = gruppo.getChildAt(0) as LinearLayout
    val impostazioni = gruppo.findViewById<View>(R.id.sheet_settings_button)
    val sotto = impostazioni.parent as LinearLayout
    if (sotto === prima) return
    val coppia = prima.children.toList()
    val stacco = gruppo.resources.getDimensionPixelSize(R.dimen.space_8)
    if (!FunzioniExtra.attive && leParoleEntrano(coppia + impostazioni, 3)) {
        sotto.removeView(impostazioni)
        sotto.visibility = View.GONE
        (impostazioni.layoutParams as ViewGroup.MarginLayoutParams).marginStart = stacco
        prima.addView(impostazioni)
        return
    }
    // Senza Statistiche, Impostazioni e' gia' sola nella sua riga: contano solo le due di sopra.
    if (leParoleEntrano(if (FunzioniExtra.attive) coppia + statistiche + impostazioni else coppia, 2)) return
    listOf(prima, sotto).forEach { riga ->
        riga.orientation = LinearLayout.VERTICAL
        riga.children.filter { it.visibility != View.GONE }.forEachIndexed { indice, mattonella ->
            mattonella.layoutParams =
                LinearLayout
                    .LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = if (indice == 0) 0 else stacco }
        }
    }
}

/** La parola piu' lunga di ogni mattonella sta intera in una di [colonne] colonne uguali, larghe quanto lo schermo. */
private fun leParoleEntrano(
    mattonelle: List<View>,
    colonne: Int,
): Boolean {
    val risorse = mattonelle.first().resources
    val schermo = risorse.configuration.screenWidthDp * risorse.displayMetrics.density
    val margini = 2 * risorse.getDimension(R.dimen.space_16) + (colonne - 1) * risorse.getDimension(R.dimen.space_8)
    val colonna = (schermo - margini) / colonne
    return mattonelle.all { mattonella ->
        val testo = (mattonella as ViewGroup).children.filterIsInstance<TextView>().single()
        val parola = testo.text.split(' ').maxOf { testo.paint.measureText(it) }
        // Un pixel di riserva: le misure vere delle viste sono intere e arrotondate.
        parola + 1 <= colonna - mattonella.paddingLeft - mattonella.paddingRight
    }
}

/**
 * Il foglio di una rosa: il fondo di [Cartelli.foglioAppeso] e un solo inchiostro per tutto quello che ci sta scritto.
 * Sta fuori dall'Activity per i test.
 */
internal fun dipingiLaRosa(
    foglio: LinearLayout,
    rosa: TeamRosterAdapter,
    lato: Int,
    colore: Int,
) {
    val cartelli = Cartelli(foglio.context)
    val inchiostro = cartelli.inchiostroDelTesto(colore)
    val spento = ColorUtils.setAlphaComponent(inchiostro, ALPHA_INCHIOSTRO_SPENTO)
    val stati = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(spento, inchiostro))
    val impilato = (foglio.parent as? LinearLayout)?.orientation == LinearLayout.VERTICAL
    foglio.background = cartelli.foglioAppeso(colore, lato, appeso = lato == 1 || !impilato)
    rosa.inchiostro = inchiostro
    foglio.vistePerTipo<TextView>().forEach {
        it.setTextColor(stati)
        if (it is MaterialButton) it.iconTint = stati
    }
    val giocatori = foglio.vistePerTipo<RecyclerView>().first()
    for (indice in 0 until giocatori.itemDecorationCount) {
        (giocatori.getItemDecorationAt(indice) as? InsetDividerDecoration)?.colore = ColorUtils.setAlphaComponent(inchiostro, ALPHA_LINEA)
    }
}

private const val ALPHA_INCHIOSTRO_SPENTO = 0x99
private const val ALPHA_LINEA = 0x33

/** Le viste di un tipo dentro questa, senza entrare nelle liste (le loro righe si colorano da sole). */
private inline fun <reified T : View> ViewGroup.vistePerTipo(): List<T> {
    val trovate = mutableListOf<T>()
    val daGuardare = ArrayDeque<View>(children.toList())
    while (daGuardare.isNotEmpty()) {
        val vista = daGuardare.removeFirst()
        if (vista is T) trovate += vista
        if (vista is ViewGroup && vista !is RecyclerView) daGuardare.addAll(vista.children)
    }
    return trovate
}

/**
 * I modi di condividere la partita in corso, nell'ordine del dialogo: il testo sempre, il PDF con le
 * [FunzioniExtra], il file della partita solo nel padel (e' l'unico sport che si importa altrove).
 */
internal fun modiDiCondividere(sport: String?): List<Int> =
    buildList {
        add(R.string.share_as_text)
        if (FunzioniExtra.attive) add(R.string.share_as_pdf)
        if (sport == SportRegistry.PADEL) add(R.string.export_match)
    }
