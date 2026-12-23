package it.vantaggi.scoreboardessential.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMap
import it.vantaggi.scoreboardessential.core.MatchEngine
import it.vantaggi.scoreboardessential.core.MatchLogCodec
import it.vantaggi.scoreboardessential.core.ScoringEvent
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.shared.HapticFeedbackManager
import it.vantaggi.scoreboardessential.shared.communication.ConnectionState
import it.vantaggi.scoreboardessential.shared.communication.OptimizedWearDataSync
import it.vantaggi.scoreboardessential.shared.communication.WearConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** La sveglia di sistema finta: tiene l'ultima puntata, e la suona il test. */
private class SvegliaFinta : SvegliaDelPortiere {
    var fraMillis: Long? = null
    private var suona: (() -> Unit)? = null

    override fun punta(
        fraMillis: Long,
        suona: () -> Unit,
    ) {
        this.fraMillis = fraMillis
        this.suona = suona
    }

    override fun annulla() {
        fraMillis = null
        suona = null
    }

    fun scatta() = suona!!.invoke()
}

private class VibratoreDiProva : WearHaptics {
    var fini = 0
    var annullati = 0

    override fun suona(pattern: LongArray) {
        if (pattern.contentEquals(HapticFeedbackManager.PATTERN_ALERT)) fini++
    }

    override fun annulla() {
        annullati++
    }

    override fun tick() = Unit
}

/**
 * I tempi a polso abbassato e la coda che non parte (controllo prima della pubblicazione).
 *
 * "Processore addormentato" qui vuol dire: [SystemClock.elapsedRealtime] va avanti
 * ([ShadowSystemClock.advanceBy]) e il looper non gira, quindi nessun tick del conto a schermo.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TempiEConsegnaTest {
    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private val dispatcher = StandardTestDispatcher()
    private val sveglia = SvegliaFinta()
    private val vibratore = VibratoreDiProva()
    private val collegamento = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    private lateinit var telefono: OptimizedWearDataSync
    private lateinit var coda: PendingIntents
    private lateinit var viewModel: WearViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        val app = RuntimeEnvironment.getApplication()
        listOf("wear_pending_intents", "wear_last_known_match").forEach { nome ->
            app
                .getSharedPreferences(nome, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
        coda = PendingIntents(app)
        telefono = Mockito.mock(OptimizedWearDataSync::class.java)
        Mockito.`when`(telefono.connectionState).thenReturn(collegamento)
        viewModel =
            WearViewModel(app, telefono, orologio = { INIZIO + SystemClock.elapsedRealtime() }, haptics = vibratore, sveglia = sveglia)
        assestati()
    }

    @After
    fun tearDown() {
        WearDataLayerService.adesso = System::currentTimeMillis
        Dispatchers.resetMain()
    }

    private fun assestati() = dispatcher.scheduler.runCurrent()

    private fun dorme(secondi: Long) = ShadowSystemClock.advanceBy(Duration.ofSeconds(secondi))

    private fun residuo() = (viewModel.keeperTimer.value as KeeperTimerState.Running).secondsRemaining

    // --- Portiere ---

    @Test
    fun `la fine del portiere a processore addormentato la da' la sveglia, una volta sola`() {
        viewModel.setKeeperTimerState(KeeperTimerState.Running(300))
        assertEquals(300_000L, sveglia.fraMillis)

        dorme(300)
        sveglia.scatta()

        assertEquals(KeeperTimerState.Finished, viewModel.keeperTimer.value)
        assertEquals(1, vibratore.fini)
        assertNull("la sveglia non resta puntata", sveglia.fraMillis)

        viewModel.aggiornaTempi()
        assertEquals("finito una volta sola", 1, vibratore.fini)
    }

    @Test
    fun `un conto fermato o azzerato non lascia la sveglia puntata`() {
        viewModel.setKeeperTimerState(KeeperTimerState.Running(300))
        viewModel.setKeeperTimerState(KeeperTimerState.Paused(200))
        assertNull(sveglia.fraMillis)

        viewModel.setKeeperTimerState(KeeperTimerState.Running(200))
        viewModel.resetKeeperTimer()
        assertNull(sveglia.fraMillis)
    }

    @Test
    fun `al risveglio il residuo e' quello vero, non quello dell'ultimo tick`() {
        viewModel.setKeeperTimerState(KeeperTimerState.Running(300))
        dorme(120)
        assertEquals("nessun tick a processore addormentato", 300, residuo())

        viewModel.aggiornaTempi()
        assertEquals(180, residuo())
    }

    @Test
    fun `la scadenza detta dal telefono poco prima della nostra vibra lo stesso`() {
        viewModel.setKeeperTimerState(KeeperTimerState.Running(300))
        dorme(299)

        viewModel.applyKeeperFromPhone(0L, false, 300_000L)

        assertEquals(KeeperTimerState.Finished, viewModel.keeperTimer.value)
        assertEquals(1, vibratore.fini)
    }

    @Test
    fun `la scadenza detta dal telefono subito dopo la nostra non taglia la vibrazione`() {
        viewModel.setKeeperTimerState(KeeperTimerState.Running(300))
        dorme(300)
        sveglia.scatta()
        val annullati = vibratore.annullati

        dorme(2)
        viewModel.applyKeeperFromPhone(0L, false, 300_000L)

        assertEquals(annullati, vibratore.annullati)
        assertEquals(KeeperTimerState.Finished, viewModel.keeperTimer.value)
    }

    @Test
    fun `una durata nuova a conto scaduto non toglie il cambio da fare, un azzeramento si`() {
        viewModel.setKeeperTimerState(KeeperTimerState.Running(300))
        dorme(300)
        sveglia.scatta()
        dorme(60)

        viewModel.applyKeeperFromPhone(180_000L, false, 180_000L)

        assertEquals(KeeperTimerState.Finished, viewModel.keeperTimer.value)
        assertEquals("il prossimo conto e' quello nuovo", 180, viewModel.keeperDurationSeconds.value)
        assertEquals("l'anello resta vuoto accanto a K 0:00", 0, viewModel.keeperProgress.value)

        viewModel.applyKeeperFromPhone(0L, false, 180_000L)
        assertEquals(KeeperTimerState.Hidden, viewModel.keeperTimer.value)
    }

    @Test
    fun `un azzeramento del telefono a meta' conto resta un azzeramento`() {
        viewModel.setKeeperTimerState(KeeperTimerState.Running(300))
        dorme(100)

        viewModel.applyKeeperFromPhone(0L, false, 300_000L)

        assertFalse(viewModel.keeperTimer.value is KeeperTimerState.Finished)
        assertFalse(viewModel.keeperTimer.value is KeeperTimerState.Running)
        assertEquals(0, vibratore.fini)
    }

    @Test
    fun `il solo portiere che corre tiene viva la partita`() {
        viewModel.applyStateV2(statoCalcio())
        assertFalse(viewModel.partitaInCorso)

        viewModel.setKeeperTimerState(KeeperTimerState.Running(300))
        assertTrue(viewModel.partitaInCorso)
    }

    // --- Cronometro ---

    @Test
    fun `al risveglio il cronometro e' quello vero`() {
        viewModel.syncMatchTimer(60_000L, isRunning = true)
        assertEquals("01:00", viewModel.matchTimer.value)

        dorme(120)
        assertEquals("01:00", viewModel.matchTimer.value)

        viewModel.aggiornaTempi()
        assertEquals("03:00", viewModel.matchTimer.value)
    }

    // --- Consegna ---

    @Test
    fun `una coda rimasta indietro parte al controllo dopo anche se il collegamento non e' mai caduto`() {
        collegamento.value = ConnectionState.Connected(1)
        assestati()
        coda.add(PendingIntent(WearConstants.INTENT_POINT, 1, 1_000L))
        viewModel.refreshPendingCount()
        assestati()

        viewModel.refreshConnection()
        assestati()

        runBlocking {
            Mockito.verify(telefono).sendMessage(eq(WearConstants.MSG_INTENT_BATCH) ?: "", Mockito.any())
        }
    }

    @Test
    fun `a partita finita con punti da consegnare il controllo periodico continua`() {
        // Un padel chiuso 6-0: il punto in coda non la riapre.
        val motore = MatchEngine(SportRegistry.byId(SportRegistry.PADEL))
        repeat(24) { motore.apply(ScoringEvent.Point(side = 1)) }
        val finita =
            statoCalcio().copy(
                hasClock = false,
                decrementIsUndo = true,
                sportId = SportRegistry.PADEL,
                matchInProgress = true,
                matchOver = true,
                eventLog = MatchLogCodec.encode(motore.log),
            )
        viewModel.applyStateV2(finita)
        assestati()
        runBlocking { Mockito.verify(telefono, Mockito.never()).refreshConnection() }
        viewModel.refreshConnectionSePartitaInCorso()
        assestati()
        runBlocking { Mockito.verify(telefono, Mockito.never()).refreshConnection() }

        coda.add(PendingIntent(WearConstants.INTENT_POINT, 1, 1_000L))
        viewModel.refreshPendingCount()
        viewModel.refreshConnectionSePartitaInCorso()
        assestati()
        runBlocking { Mockito.verify(telefono).refreshConnection() }
    }

    @Test
    fun `un orologio mai collegato mostra i punti che segna`() {
        viewModel.incrementScore(1)
        assestati()
        viewModel.incrementScore(1)
        assestati()

        assertEquals(2, viewModel.pendingCount.value)
        assertEquals("2", viewModel.scoreState.value?.side1Primary)
        assertEquals("0", viewModel.scoreState.value?.side2Primary)
    }

    // --- Ritardo del viaggio ---

    private fun ricevuto(
        azione: String,
        item: DataItem,
    ): Intent {
        val app = RuntimeEnvironment.getApplication()
        val ricevuti = mutableListOf<Intent>()
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    ricevuti += intent
                }
            }
        val manager = LocalBroadcastManager.getInstance(app)
        manager.registerReceiver(receiver, IntentFilter(azione))
        try {
            WearDataLayerService.dispatchDataItem(app, item)
            shadowOf(Looper.getMainLooper()).idle()
        } finally {
            manager.unregisterReceiver(receiver)
        }
        return ricevuti.single()
    }

    @Test
    fun `un comando arrivato in ritardo parte dal tempo di adesso`() {
        WearDataLayerService.adesso = { 1_120_000L }
        val portiere =
            item("telefono", WearConstants.PATH_KEEPER_TIMER, 1_000_000L) {
                putLong(WearConstants.KEY_KEEPER_MILLIS, 300_000L)
                putBoolean(WearConstants.KEY_KEEPER_RUNNING, true)
            }
        val cronometro =
            item("telefono", WearConstants.PATH_TIMER_STATE, 1_000_000L) {
                putLong(WearConstants.KEY_TIMER_MILLIS, 60_000L)
                putBoolean(WearConstants.KEY_TIMER_RUNNING, true)
            }

        val conto = ricevuto(WearDataLayerService.ACTION_KEEPER_TIMER_UPDATE, portiere)
        assertEquals(180_000L, conto.getLongExtra(WearDataLayerService.EXTRA_KEEPER_MILLIS, -1L))
        val tempo = ricevuto(WearDataLayerService.ACTION_TIMER_UPDATE, cronometro)
        assertEquals(180_000L, tempo.getLongExtra(WearDataLayerService.EXTRA_TIMER_MILLIS, -1L))

        // Finito durante il viaggio: arriva fermo, e non riparte da capo.
        WearDataLayerService.adesso = { 1_400_000L }
        val finito = ricevuto(WearDataLayerService.ACTION_KEEPER_TIMER_UPDATE, portiere)
        assertEquals(0L, finito.getLongExtra(WearDataLayerService.EXTRA_KEEPER_MILLIS, -1L))
        assertFalse(finito.getBooleanExtra(WearDataLayerService.EXTRA_KEEPER_RUNNING, true))
    }

    // --- Rilettura alla riapertura ---

    private fun item(
        host: String,
        path: String,
        scrittoAlle: Long,
        resto: DataMap.() -> Unit = {},
    ): DataItem {
        val item = Mockito.mock(DataItem::class.java)
        val mappa = DataMap().apply { putLong(WearConstants.KEY_TIMESTAMP, scrittoAlle) }.apply(resto)
        Mockito.`when`(item.uri).thenReturn(Uri.parse("wear://$host$path"))
        Mockito.`when`(item.data).thenReturn(mappa.toByteArray())
        Mockito.`when`(item.freeze()).thenReturn(item)
        return item
    }

    @Test
    fun `alla riapertura dei tempi vale l'ultimo comando e la chiusura non azzera il cronometro`() {
        val avvio = item("telefono", WearConstants.PATH_KEEPER_TIMER, 1_000L)
        val pausaDalPolso = item("polso", WearConstants.PATH_KEEPER_TIMER, 2_000L)
        val cronometro = item("telefono", WearConstants.PATH_TIMER_STATE, 1_500L)
        val chiusura = item("telefono", WearConstants.PATH_MATCH_STATE, 500L)
        val chiusuraDelPolso = item("polso", WearConstants.PATH_MATCH_STATE, 3_000L)
        val stato = item("telefono", WearConstants.PATH_STATE_V2, 1_800L)

        val ordine =
            MainActivity.daRigiocare(
                listOf(avvio, cronometro, pausaDalPolso, chiusuraDelPolso, chiusura, stato),
            ) { it == "polso" }

        assertEquals(listOf(stato, chiusura), ordine.take(2))
        assertEquals(setOf(pausaDalPolso, cronometro), ordine.drop(2).toSet())
    }

    private fun statoCalcio() =
        WearScoreState(
            side1Primary = "0",
            side1Secondary = "",
            side2Primary = "0",
            side2Secondary = "",
            periodLabel = "",
            hasClock = true,
            hasAuxTimer = true,
            attributesScorer = true,
            decrementIsUndo = false,
            sportId = "football",
            sportLabel = "",
            sportIds = emptyList(),
            sportLabels = emptyList(),
            matchInProgress = false,
            matchOver = false,
            eventLog = "",
        )

    private companion object {
        const val INIZIO = 1_700_000_000_000L
    }
}
