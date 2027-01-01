package it.vantaggi.scoreboardessential.wear

import android.app.Application
import android.content.Context
import android.os.Vibrator
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.NodeClient
import it.vantaggi.scoreboardessential.core.DeuceRule
import it.vantaggi.scoreboardessential.core.MatchEngine
import it.vantaggi.scoreboardessential.core.MatchLogCodec
import it.vantaggi.scoreboardessential.core.ScoringEvent
import it.vantaggi.scoreboardessential.core.SetFormat
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.shared.communication.OptimizedWearDataSync
import it.vantaggi.scoreboardessential.shared.communication.WearConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito
import org.mockito.MockitoAnnotations
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Il punteggio che il polso mostra da solo deve essere quello che il telefono calcolera'.
 *
 * La promessa non e' "somigliante": e' IDENTICO per costruzione, perche' i due lati chiamano la
 * stessa funzione di :core sugli stessi eventi. Questi test la verificano sul caso che conta --
 * una partita cominciata col telefono presente e proseguita senza -- invece di darla per buona.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class OfflineScoreTest {
    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private val testDispatcher = StandardTestDispatcher()

    @Mock
    private lateinit var application: Application

    @Mock
    private lateinit var vibrator: Vibrator

    @Mock
    private lateinit var packageManager: android.content.pm.PackageManager

    private lateinit var viewModel: WearViewModel
    private lateinit var coda: PendingIntents

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        MockitoAnnotations.openMocks(this)
        val vero = RuntimeEnvironment.getApplication()

        Mockito.`when`(application.getSystemService(Context.VIBRATOR_SERVICE)).thenReturn(vibrator)
        Mockito.`when`(application.packageManager).thenReturn(packageManager)
        Mockito.`when`(packageManager.hasSystemFeature(Mockito.anyString())).thenReturn(false)
        Mockito.`when`(application.applicationContext).thenReturn(application)
        Mockito
            .`when`(application.getSharedPreferences(Mockito.anyString(), Mockito.anyInt()))
            .thenAnswer { inv -> vero.getSharedPreferences(inv.getArgument(0), inv.getArgument(1)) }

        listOf("wear_pending_intents", "wear_last_known_match").forEach { nome ->
            vero
                .getSharedPreferences(nome, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
        coda = PendingIntents(vero)

        viewModel =
            WearViewModel(
                application,
                OptimizedWearDataSync(
                    application,
                    Mockito.mock(DataClient::class.java),
                    Mockito.mock(MessageClient::class.java),
                    Mockito.mock(CapabilityClient::class.java),
                    Mockito.mock(NodeClient::class.java),
                ),
            )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Un padel a set unico e golden point, come lo configura il registro degli sport. */
    private fun motorePadel() = MatchEngine(SportRegistry.byId(SportRegistry.PADEL))

    private fun statoDalTelefono(
        registro: String,
        primo: String = "0",
        secondo: String = "0",
    ) = WearScoreState(
        side1Primary = primo,
        side1Secondary = "",
        side2Primary = secondo,
        side2Secondary = "",
        periodLabel = "",
        hasClock = false,
        hasAuxTimer = false,
        attributesScorer = false,
        decrementIsUndo = true,
        sportId = SportRegistry.PADEL,
        sportLabel = "Padel",
        sportIds = listOf(SportRegistry.PADEL),
        sportLabels = listOf("Padel"),
        matchInProgress = registro.isNotEmpty(),
        matchOver = false,
        eventLog = registro,
    )

    @Test
    fun `senza tocchi in coda vale cio' che dice il telefono`() {
        viewModel.applyStateV2(statoDalTelefono(registro = "", primo = "40", secondo = "30"))

        // Nessun calcolo locale: il telefono e' presente e autoritativo.
        assertEquals("40", viewModel.scoreState.value?.side1Primary)
        assertEquals("30", viewModel.scoreState.value?.side2Primary)
    }

    @Test
    fun `il punteggio offline continua la partita, non ne comincia una nuova`() {
        // Tre punti segnati col telefono in mano: 40-0.
        val telefono = motorePadel()
        repeat(3) { telefono.apply(ScoringEvent.Point(side = 1)) }
        assertEquals("40", SportRegistry.byId(SportRegistry.PADEL).display(telefono.state).side1Primary)

        // Il telefono sparisce e arriva un quarto punto, che col golden point chiude il game.
        coda.add(PendingIntent(WearConstants.INTENT_POINT, 1, 1_000L))
        viewModel.applyStateV2(statoDalTelefono(MatchLogCodec.encode(telefono.log), primo = "40"))

        // La verita' di confronto: lo stesso motore con lo stesso quarto punto.
        telefono.apply(ScoringEvent.Point(side = 1))
        val atteso = SportRegistry.byId(SportRegistry.PADEL).display(telefono.state)

        assertEquals(atteso.side1Primary, viewModel.scoreState.value?.side1Primary)
        assertEquals(atteso.side1Secondary.orEmpty(), viewModel.scoreState.value?.side1Secondary)
        assertEquals(atteso.side2Primary, viewModel.scoreState.value?.side2Primary)
    }

    @Test
    fun `una partita intera segnata offline coincide con quella del telefono`() {
        // Nessun evento sul telefono: il polso e' rimasto solo dall'inizio.
        val sequenza = listOf(1, 1, 2, 1, 2, 2, 2, 1, 1, 1)
        sequenza.forEachIndexed { i, lato ->
            coda.add(PendingIntent(WearConstants.INTENT_POINT, lato, (i + 1) * 1_000L))
        }
        viewModel.applyStateV2(statoDalTelefono(registro = ""))

        val telefono = motorePadel()
        sequenza.forEach { telefono.apply(ScoringEvent.Point(side = it)) }
        val atteso = SportRegistry.byId(SportRegistry.PADEL).display(telefono.state)

        assertEquals(atteso.side1Primary, viewModel.scoreState.value?.side1Primary)
        assertEquals(atteso.side2Primary, viewModel.scoreState.value?.side2Primary)
    }

    @Test
    fun `l'annullamento in coda toglie il punto anche nel conto locale`() {
        val telefono = motorePadel()
        repeat(2) { telefono.apply(ScoringEvent.Point(side = 1)) }

        coda.add(PendingIntent(WearConstants.INTENT_POINT, 1, 1_000L))
        coda.add(PendingIntent(WearConstants.INTENT_UNDO, 1, 2_000L))
        // Il primario del telefono e' una sentinella che non e' un punteggio di padel: base e
        // atteso valevano entrambi "30", e il test passava anche senza alcun calcolo locale.
        viewModel.applyStateV2(statoDalTelefono(MatchLogCodec.encode(telefono.log), primo = "X"))

        // Punto piu' annullamento: si torna dov'era il telefono.
        val atteso = SportRegistry.byId(SportRegistry.PADEL).display(telefono.state)
        assertEquals("30", atteso.side1Primary)
        assertEquals(atteso.side1Primary, viewModel.scoreState.value?.side1Primary)
    }

    @Test
    fun `un orologio riavviato senza telefono ritrova il punteggio`() {
        // Il telefono aveva raccontato una partita a 30-0, poi e' sparito e sono arrivati due
        // punti. Qui l'orologio si riavvia: la memoria e' vuota, resta solo il disco.
        val telefono = motorePadel()
        repeat(2) { telefono.apply(ScoringEvent.Point(side = 1)) }
        LastKnownMatch(RuntimeEnvironment.getApplication())
            .save(SportRegistry.PADEL, MatchLogCodec.encode(telefono.log))
        coda.add(PendingIntent(WearConstants.INTENT_POINT, 1, 1_000L))
        coda.add(PendingIntent(WearConstants.INTENT_POINT, 2, 2_000L))

        // E' cio' che fa MainActivity in onCreate.
        viewModel.refreshPendingCount()

        telefono.apply(ScoringEvent.Point(side = 1))
        telefono.apply(ScoringEvent.Point(side = 2))
        val atteso = SportRegistry.byId(SportRegistry.PADEL).display(telefono.state)
        assertEquals(atteso.side1Primary, viewModel.scoreState.value?.side1Primary)
        assertEquals(atteso.side2Primary, viewModel.scoreState.value?.side2Primary)
    }

    /**
     * Il caso visto in campo: col killer point il polso chiudeva il game al primo 40-40, perche'
     * rifaceva il conto con la regola del registro (punto secco) invece che con quella della partita.
     * Si rompe togliendo la regola dallo stato o non passandola a forMatch in rebuildLocalState.
     */
    @Test
    fun `col killer point il polso gioca il vantaggio e poi il punto secco come il telefono`() {
        val regole = SportRegistry.forMatch(SportRegistry.PADEL, deuce = DeuceRule.KILLER_POINT)
        // Il telefono e' a 40-40.
        val telefono = MatchEngine(regole)
        repeat(3) {
            telefono.apply(ScoringEvent.Point(side = 1))
            telefono.apply(ScoringEvent.Point(side = 2))
        }
        coda.add(PendingIntent(WearConstants.INTENT_POINT, 1, 1_000L))
        viewModel.applyStateV2(
            statoDalTelefono(MatchLogCodec.encode(telefono.log), primo = "X", secondo = "X").copy(deuceRule = "KILLER_POINT"),
        )
        // Vantaggio, non game.
        assertEquals("AV", viewModel.scoreState.value?.side1Primary)
        assertEquals("40", viewModel.scoreState.value?.side2Primary)

        // Di nuovo parita': ora e' punto secco per entrambi.
        coda.add(PendingIntent(WearConstants.INTENT_POINT, 2, 2_000L))
        viewModel.refreshPendingCount()
        assertEquals("PV", viewModel.scoreState.value?.side1Primary)
        assertEquals("PV", viewModel.scoreState.value?.side2Primary)

        // Lo stesso motore del telefono, con gli stessi punti, dice la stessa cosa.
        telefono.apply(ScoringEvent.Point(side = 1))
        telefono.apply(ScoringEvent.Point(side = 2))
        assertEquals(regole.display(telefono.state).side1Primary, viewModel.scoreState.value?.side1Primary)
    }

    @Test
    fun `un orologio riavviato ritrova anche la regola del 40-40`() {
        val regole = SportRegistry.forMatch(SportRegistry.PADEL, deuce = DeuceRule.ADVANTAGE)
        val telefono = MatchEngine(regole)
        repeat(3) {
            telefono.apply(ScoringEvent.Point(side = 1))
            telefono.apply(ScoringEvent.Point(side = 2))
        }
        LastKnownMatch(RuntimeEnvironment.getApplication())
            .save(SportRegistry.PADEL, MatchLogCodec.encode(telefono.log), deuceRule = "ADVANTAGE")
        coda.add(PendingIntent(WearConstants.INTENT_POINT, 2, 1_000L))

        viewModel.refreshPendingCount()

        // Col punto secco del registro sarebbe stato game: con i vantaggi e' AV.
        assertEquals("AV", viewModel.scoreState.value?.side2Primary)
    }

    /**
     * Padel al meglio di tre: dopo il primo set il telefono resta in borsa. Coi set dello sport (uno) il polso direbbe
     * "partita finita" e butterebbe via i tocchi. Rosso se i set non stanno nello stato o regoleDi non li usa.
     */
    @Test
    fun `al meglio di tre il polso da solo gioca il secondo set`() {
        val regole = SportRegistry.forMatch(SportRegistry.PADEL, setFormat = SetFormat.BEST_OF_3)
        val telefono = MatchEngine(regole)
        repeat(24) { telefono.apply(ScoringEvent.Point(side = 1)) }
        coda.add(PendingIntent(WearConstants.INTENT_POINT, 2, 1_000L))
        viewModel.applyStateV2(statoDalTelefono(MatchLogCodec.encode(telefono.log)).copy(setFormat = "BEST_OF_3"))

        telefono.apply(ScoringEvent.Point(side = 2))
        val stato = viewModel.scoreState.value!!
        assertFalse("la partita non e' finita", stato.matchOver)
        assertEquals("15", stato.side2Primary)
        assertEquals(regole.display(telefono.state).side1Secondary, stato.side1Secondary)
        assertEquals("Set 2", stato.periodLabel)
    }

    /** Lo stesso dopo un riavvio dell'orologio, dal disco. Rosso se LastKnownMatch non tiene i set. */
    @Test
    fun `un orologio riavviato ritrova anche i set`() {
        val telefono = MatchEngine(SportRegistry.forMatch(SportRegistry.PADEL, setFormat = SetFormat.BEST_OF_3))
        repeat(24) { telefono.apply(ScoringEvent.Point(side = 1)) }
        LastKnownMatch(RuntimeEnvironment.getApplication())
            .save(SportRegistry.PADEL, MatchLogCodec.encode(telefono.log), setFormat = "BEST_OF_3")
        coda.add(PendingIntent(WearConstants.INTENT_POINT, 2, 1_000L))

        viewModel.refreshPendingCount()

        assertEquals("15", viewModel.scoreState.value?.side2Primary)
        assertEquals(false, viewModel.scoreState.value?.matchOver)
    }

    @Test
    fun `il punto che chiude la partita spegne i comandi anche offline`() {
        // Col telefono lontano, il polso deve sapere DA SOLO che la partita e' finita: altrimenti
        // i due lati resterebbero premibili a vuoto proprio dove e' piu' facile toccare senza
        // guardare. E' lo stesso calcolo che fara' il telefono, quindi dice la stessa cosa.
        val telefono = motorePadel()
        // 23 punti: manca l'ultimo per chiudere 6-0 con il golden point.
        repeat(23) { telefono.apply(ScoringEvent.Point(side = 1)) }
        coda.add(PendingIntent(WearConstants.INTENT_POINT, 1, 1_000L))

        viewModel.applyStateV2(statoDalTelefono(MatchLogCodec.encode(telefono.log)))

        assertTrue("il 24esimo punto chiude la partita", viewModel.scoreState.value?.matchOver == true)
    }

    @Test
    fun `senza sport non si calcola niente e resta cio' che il telefono aveva mandato`() {
        // Telefono che parla una bozza precedente del v2: nessuno sportId.
        coda.add(PendingIntent(WearConstants.INTENT_POINT, 1, 1_000L))
        viewModel.applyStateV2(statoDalTelefono(registro = "", primo = "7").copy(sportId = ""))

        // Non si inventa un calcolo con regole indovinate: si mostra l'ultimo dato vero.
        assertEquals("7", viewModel.scoreState.value?.side1Primary)
    }

    @Test
    fun `chi serve si ricalcola al polso con i game segnati in coda`() {
        // Il telefono ha mandato l'inizio partita: serve la squadra 1. Poi, da soli, quattro punti
        // alla squadra 1 chiudono il primo game col golden point, e il servizio passa alla 2.
        viewModel.applyStateV2(statoDalTelefono(registro = "").copy(servingSide = 1))
        repeat(4) { i -> coda.add(PendingIntent(WearConstants.INTENT_POINT, 1, (i + 1) * 1_000L)) }
        viewModel.refreshPendingCount()

        val telefono = motorePadel()
        repeat(4) { telefono.apply(ScoringEvent.Point(side = 1)) }
        val atteso = SportRegistry.byId(SportRegistry.PADEL).display(telefono.state).servingSide

        assertEquals(2, atteso)
        // Senza il ricalcolo resterebbe l'1 del telefono: il pallino, quando ci sara', mentirebbe.
        assertEquals(atteso, viewModel.scoreState.value?.servingSide)
    }

    @Test
    fun `chi batte si ricalcola al polso come il telefono, nel padel`() {
        // Un game a testa, poi un terzo alla squadra 1: batte il secondo giocatore della 1.
        viewModel.applyStateV2(statoDalTelefono(registro = "").copy(servingSide = 1, servingSlot = 1))
        val lati = listOf(1, 1, 1, 1, 2, 2, 2, 2)
        lati.forEachIndexed { i, lato -> coda.add(PendingIntent(WearConstants.INTENT_POINT, lato, (i + 1) * 1_000L)) }
        viewModel.refreshPendingCount()

        val telefono = motorePadel()
        lati.forEach { telefono.apply(ScoringEvent.Point(side = it)) }
        val atteso = SportRegistry.byId(SportRegistry.PADEL).display(telefono.state)

        assertEquals(1, atteso.servingSide)
        assertEquals(2, atteso.servingPlayerSlot)
        assertEquals(atteso.servingSide, viewModel.scoreState.value?.servingSide)
        assertEquals(atteso.servingPlayerSlot, viewModel.scoreState.value?.servingSlot)
    }

    @Test
    fun `nel tennis l'orologio sa che si gioca in coppia solo dal telefono`() {
        // Il telefono dice "batte il primo": e' un tennis in coppia, e il polso non ha le rose per
        // saperlo da solo. Otto punti da soli (quattro per squadra) chiudono due game.
        viewModel.applyStateV2(
            statoDalTelefono(registro = "").copy(sportId = SportRegistry.TENNIS, servingSide = 1, servingSlot = 1),
        )
        repeat(8) { i -> coda.add(PendingIntent(WearConstants.INTENT_POINT, if (i < 4) 1 else 2, (i + 1) * 1_000L)) }
        viewModel.refreshPendingCount()

        assertEquals("terzo game: batte il secondo giocatore", 2, viewModel.scoreState.value?.servingSlot)
        assertEquals(1, viewModel.scoreState.value?.servingSide)
    }

    @Test
    fun `un tennis in doppio ritrovato dal disco senza telefono ha ancora due pallini`() {
        // Il telefono racconta un doppio (batte il primo), poi l'orologio si riavvia: la memoria
        // e' vuota, resta il disco. Senza il flag salvato il ricalcolo lo prenderebbe per singolare.
        LastKnownMatch(RuntimeEnvironment.getApplication())
            .save(SportRegistry.TENNIS, "", servingSlot = 1)
        repeat(8) { i -> coda.add(PendingIntent(WearConstants.INTENT_POINT, if (i < 4) 1 else 2, (i + 1) * 1_000L)) }

        viewModel.refreshPendingCount()

        assertEquals("terzo game: batte il secondo giocatore", 2, viewModel.scoreState.value?.servingSlot)
    }

    @Test
    fun `la coppia salvata si azzera quando la partita cambia`() {
        val nota = LastKnownMatch(RuntimeEnvironment.getApplication())
        val registro = MatchLogCodec.encode(motorePadel().also { it.apply(ScoringEvent.Point(side = 1)) }.log)
        nota.save(SportRegistry.TENNIS, registro, servingSlot = 1)
        // Stesso sport e registro che prosegue: il telefono puo' non mandare lo slot, il flag resta.
        nota.save(SportRegistry.TENNIS, registro, servingSlot = 0)
        assertTrue(nota.inCoppia)

        // Registro che riparte da vuoto: nuova partita, singolare.
        nota.save(SportRegistry.TENNIS, "", servingSlot = 0)
        assertFalse(nota.inCoppia)

        nota.save(SportRegistry.TENNIS, registro, servingSlot = 1)
        // Sport diverso: il flag non si porta dietro.
        nota.save(SportRegistry.PADEL, registro, servingSlot = 0)
        assertFalse(nota.inCoppia)
    }

    @Test
    fun `nel singolare l'orologio non inventa un secondo giocatore`() {
        viewModel.applyStateV2(
            statoDalTelefono(registro = "").copy(sportId = SportRegistry.TENNIS, servingSide = 1, servingSlot = 0),
        )
        repeat(8) { i -> coda.add(PendingIntent(WearConstants.INTENT_POINT, if (i < 4) 1 else 2, (i + 1) * 1_000L)) }
        viewModel.refreshPendingCount()

        assertEquals(0, viewModel.scoreState.value?.servingSlot)
        assertEquals(1, viewModel.scoreState.value?.servingSide)
    }

    /**
     * L'invio passa da Dispatchers.IO, un thread vero che il dispatcher di test non governa: si
     * fa girare il Main finto finche' l'esito non e' tornato, con un limite.
     */
    private fun aspettaChe(condizione: () -> Boolean) {
        val limite = System.currentTimeMillis() + 5_000
        while (!condizione() && System.currentTimeMillis() < limite) {
            // runCurrent e non advanceUntilIdle: il tempo finto saltava oltre la scadenza del tocco prima che
            // l'invio, su un thread vero, rispondesse, e il tocco partiva anche come arretrato.
            testDispatcher.scheduler.runCurrent()
            Thread.sleep(10)
        }
        assertTrue("L'esito dell'invio non e' tornato in tempo", condizione())
    }

    @Test
    fun `il tocco non consegnato finisce in coda con lato, tipo e orario`() {
        // I client GMS sono finti e senza nodi: l'invio fallisce, come col telefono in borsa.
        val prima = System.currentTimeMillis()
        viewModel.applyStateV2(statoDalTelefono(registro = ""))

        viewModel.incrementScore(2)
        val dopoIlPrimoTocco = System.currentTimeMillis()
        // Il tempo che l'invio fallito impiega a tornare: se l'orario fosse preso alla consegna
        // e non al tocco, sarebbe per forza posteriore a dopoIlPrimoTocco.
        Thread.sleep(5)
        aspettaChe { viewModel.pendingCount.value == 1 }
        viewModel.decrementScore(1)
        val dopoIlSecondoTocco = System.currentTimeMillis()
        Thread.sleep(5)
        aspettaChe { viewModel.pendingCount.value == 2 }

        // Sul disco, non solo nel contatore: e' da li' che riparte un orologio riavviato.
        val voci = coda.all()
        assertEquals(listOf(WearConstants.INTENT_POINT, WearConstants.INTENT_UNDO), voci.map { it.kind })
        assertEquals(listOf(2, 1), voci.map { it.side })
        // L'orario e' quello del tocco, non della consegna: compreso fra prima e subito dopo il tocco.
        assertTrue(voci[0].atMillis in prima..dopoIlPrimoTocco)
        assertTrue(voci[1].atMillis in prima..dopoIlSecondoTocco)
        assertTrue("l'ordine del tocco si conserva", voci[0].atMillis <= voci[1].atMillis)
    }
}
