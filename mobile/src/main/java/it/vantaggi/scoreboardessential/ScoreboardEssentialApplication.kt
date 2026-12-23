package it.vantaggi.scoreboardessential

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import it.vantaggi.scoreboardessential.database.AppDatabase
import it.vantaggi.scoreboardessential.padelelite.DirettaAvvisoNotifica
import it.vantaggi.scoreboardessential.padelelite.DirettaChiusuraWorker
import it.vantaggi.scoreboardessential.padelelite.DirettaStore
import it.vantaggi.scoreboardessential.padelelite.PadelEliteConfig
import it.vantaggi.scoreboardessential.padelelite.PadelEliteServices
import it.vantaggi.scoreboardessential.repository.ColorRepository
import it.vantaggi.scoreboardessential.repository.MatchRepository
import it.vantaggi.scoreboardessential.repository.MatchSettingsRepository
import it.vantaggi.scoreboardessential.repository.PlayerRepository
import it.vantaggi.scoreboardessential.repository.UserPreferencesRepository
import it.vantaggi.scoreboardessential.utils.AltoContrasto
import it.vantaggi.scoreboardessential.utils.Aspetto
import it.vantaggi.scoreboardessential.utils.MovimentoRidotto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

open class ScoreboardEssentialApplication : Application() {
    val database by lazy { AppDatabase.getDatabase(this) }
    val colorRepository by lazy { ColorRepository(this) }
    val playerRepository by lazy { PlayerRepository(database.playerDao(), database.padelEliteLinkDao()) }
    val matchRepository by lazy { MatchRepository(database.matchDao(), this, colorRepository, database.padelEliteLinkDao()) }
    val userPreferencesRepository by lazy { UserPreferencesRepository(this) }
    val matchSettingsRepository by lazy { MatchSettingsRepository(this, colorRepository) }

    /**
     * Dove gira il lavoro dell'avvio del processo ([sistemaLaDirettaDiPrima]). Vive quanto il processo; i test lo
     * sostituiscono con uno che chiudono a fine test (debito 20 di D-3), perche' nessuna coroutine sopravviva al test.
     */
    internal open val scopeDiAvvio: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * L'invio a Padel Elite. Spento (nessun comando, nessuna rete) senza la configurazione di local.properties. Aperto: i
     * test strumentati lo puntano a un indirizzo muto (debito 12 di D-3).
     */
    open val padelElite: PadelEliteServices by lazy { PadelEliteServices(this, PadelEliteConfig.fromBuildConfig(), matchRepository) }

    /**
     * Il motore della partita, cioe' il [MainViewModel], vive nel processo e non nella schermata.
     *
     * Prima stava nello store dell'Activity: chiusa la schermata (indietro, o l'Activity distrutta dal sistema col
     * telefono in tasca) il motore moriva, e i punti dell'orologio arrivavano a un servizio senza nessuno a cui
     * darli. Il polso li metteva in coda ("preso in custodia") ma non rivedeva il punteggio finche' l'app non si
     * riapriva. Ora chi ha bisogno del motore lo chiede qui, sia la schermata sia il servizio dell'orologio
     * ([SimplifiedDataLayerListenerService]): e' lo stesso oggetto, uno solo per processo.
     */
    private val motoreStore = ViewModelStore()
    private val motoreOwner =
        object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore get() = motoreStore
        }

    /** Il motore della partita; lo crea alla prima richiesta. Solo dal thread principale: il ViewModel scrive LiveData. */
    fun motore(): MainViewModel {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Il motore si chiede dal thread principale" }
        return ViewModelProvider(
            motoreOwner,
            MainViewModel.MainViewModelFactory(matchRepository, userPreferencesRepository, matchSettingsRepository, this),
        )[MainViewModel::class.java]
    }

    /**
     * Libera il motore: la schermata chiusa a partita ferma lo lascia andare, come faceva lo store dell'Activity.
     * Con una partita in corso non si chiama: e' quel motore che continua a servire l'orologio.
     */
    fun liberaIlMotore() {
        motoreStore.clear()
    }

    override fun onCreate() {
        // Il contesto dell'applicazione non riceve il tema del manifest (solo le activity): i token elite_* seguono il
        // tema (G-10), e senza questa riga un getColor() da servizio, ricevitore o test uscirebbe magenta.
        setTheme(R.style.Theme_ScoreboardEssential)
        super.onCreate()
        com.google.android.gms.wearable.Wearable.getMessageClient(this).addListener { messaggio ->
            android.util.Log.d("PROVA20", "diretto ${messaggio.path} da ${messaggio.sourceNodeId}")
        }
        MovimentoRidotto.registra(this)
        AltoContrasto.registra(this)
        Aspetto.registra(this)
        createNotificationChannel()
        sistemaLaDirettaDiPrima()
    }

    companion object {
        const val CHANNEL_ID = "scoreboard_channel"
        const val CHANNEL_ID_ALARM = "scoreboard_alarm_channel"
        const val CHANNEL_ID_TIMER = "scoreboard_timer_channel"

        /** La notifica fissa della diretta (D-3): importanza bassa, niente suono ne' vibrazione. */
        const val CHANNEL_ID_DIRETTA = "scoreboard_diretta_channel"

        /** La notifica fissa del servizio che tiene vivo il motore durante la partita: importanza bassa, muta. */
        const val CHANNEL_ID_PARTITA = "scoreboard_partita_channel"
    }

    /**
     * Cio' che la diretta del processo di prima ha lasciato, a ogni avvio del processo e **senza aprire la schermata** (D-3,
     * debiti 13 e 15): un messaggio dell'orologio fa risorgere il processo senza `MainViewModel`, e le chiusure rimaste segnate
     * restavano li' finche' l'app non si apriva. Si leggono solo le preferenze (nessun Keystore, nessuna rete, niente
     * `padelElite`); i lavori si scrivono su un altro thread. L'avviso del tetto delle 6 ore e' di una diretta che il processo
     * morto non trasmette piu': si toglie.
     */
    private fun sistemaLaDirettaDiPrima() {
        DirettaChiusuraWorker.accodaLeRimaste(
            this,
            DirettaStore(getSharedPreferences(DirettaStore.FILE, MODE_PRIVATE)),
            scopeDiAvvio,
        )
        DirettaAvvisoNotifica(this).togli()
    }

    private fun createNotificationChannel() {
        val notificationManager: NotificationManager =
            getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        // Service Channel (Low Importance - Silent)
        val name = getString(R.string.channel_name)
        val descriptionText = getString(R.string.channel_description)
        val importance = NotificationManager.IMPORTANCE_LOW
        val channel =
            NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                setShowBadge(false)
            }
        notificationManager.createNotificationChannel(channel)

        // Timer Channel (Low Importance - Silent for updates)
        val timerName = getString(R.string.match_timer)
        val timerDescription = getString(R.string.match_timer_channel_description)
        val timerChannel =
            NotificationChannel(CHANNEL_ID_TIMER, timerName, NotificationManager.IMPORTANCE_LOW).apply {
                description = timerDescription
                setShowBadge(false)
            }
        notificationManager.createNotificationChannel(timerChannel)

        // Senza la funzione (la versione pubblica) il canale non deve comparire nelle impostazioni del telefono.
        if (PadelEliteConfig.fromBuildConfig().isConfigured) creaIlCanaleDellaDiretta()

        // Partita Channel (Low Importance - Silent): la notifica fissa del servizio che tiene vivo il motore
        val partitaChannel =
            NotificationChannel(
                CHANNEL_ID_PARTITA,
                getString(R.string.partita_in_corso_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
        notificationManager.createNotificationChannel(partitaChannel)

        // Alarm Channel (High Importance - Sound & Pop-up)
        val alarmName = getString(R.string.timer_alarm_channel)
        val alarmDescription = getString(R.string.timer_alarm_channel_description)
        val alarmImportance = NotificationManager.IMPORTANCE_HIGH
        val alarmChannel =
            NotificationChannel(CHANNEL_ID_ALARM, alarmName, alarmImportance).apply {
                description = alarmDescription
                enableVibration(true)
                enableLights(true)
            }
        notificationManager.createNotificationChannel(alarmChannel)
    }

    /** Diretta Channel (Low Importance - Silent): la notifica fissa del servizio in primo piano della diretta. */
    internal fun creaIlCanaleDellaDiretta() {
        val canale =
            NotificationChannel(CHANNEL_ID_DIRETTA, getString(R.string.diretta_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                description = getString(R.string.diretta_channel_description)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(canale)
    }
}
