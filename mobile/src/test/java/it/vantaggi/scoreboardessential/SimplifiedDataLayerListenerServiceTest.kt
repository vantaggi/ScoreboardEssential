package it.vantaggi.scoreboardessential

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Looper
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.NodeClient
import com.google.android.gms.wearable.Wearable
import it.vantaggi.scoreboardessential.shared.communication.NodoLocale
import it.vantaggi.scoreboardessential.shared.communication.WearConstants
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.MockedStatic
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.`when`
import org.mockito.MockitoAnnotations
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class SimplifiedDataLayerListenerServiceTest {
    private lateinit var service: SimplifiedDataLayerListenerService
    private lateinit var mockDataEventBuffer: DataEventBuffer
    private lateinit var mockDataEvent: DataEvent
    private lateinit var mockDataItem: DataItem
    private lateinit var mockDataMapItem: DataMapItem
    private lateinit var mockDataMap: DataMap
    private lateinit var mockUri: Uri

    private lateinit var dataMapItemStatic: MockedStatic<DataMapItem>
    private val assicuraDiProduzione = SimplifiedDataLayerListenerService.assicuraIlMotore

    @Before
    fun setup() {
        MockitoAnnotations.openMocks(this)
        service = SimplifiedDataLayerListenerService()

        mockDataEventBuffer = mock(DataEventBuffer::class.java)
        mockDataEvent = mock(DataEvent::class.java)
        mockDataItem = mock(DataItem::class.java)
        mockDataMapItem = mock(DataMapItem::class.java)
        mockDataMap = mock(DataMap::class.java)
        mockUri = mock(Uri::class.java)

        dataMapItemStatic = mockStatic(DataMapItem::class.java)
        NodoLocale.azzera()
        // Sotto test il motore vero non nasce: qui conta cosa fa il servizio, non l'Application.
        SimplifiedDataLayerListenerService.assicuraIlMotore = {}
    }

    @After
    fun tearDown() {
        dataMapItemStatic.close()
        NodoLocale.azzera()
        SimplifiedDataLayerListenerService.assicuraIlMotore = assicuraDiProduzione
    }

    /** Un tempo avviato al polso col telefono lontano arriva al ricollegamento: parte da adesso, non da allora. */
    @Test
    fun `i tempi arrivati in ritardo dal polso partono dal tempo di adesso`() {
        val manager = LocalBroadcastManager.getInstance(ApplicationProvider.getApplicationContext())
        val ricevuti = mutableListOf<Intent>()
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    ricevuti.add(intent)
                }
            }
        val filtro = IntentFilter(SimplifiedDataLayerListenerService.ACTION_TIMER_UPDATE)
        filtro.addAction(SimplifiedDataLayerListenerService.ACTION_KEEPER_TIMER_UPDATE)
        manager.registerReceiver(receiver, filtro)
        service =
            org.robolectric.Robolectric
                .buildService(SimplifiedDataLayerListenerService::class.java)
                .get()

        fun consegna(
            percorso: String,
            chiaveMillis: String,
            chiaveCorre: String,
            millis: Long,
        ) {
            `when`(mockDataEventBuffer.iterator()).thenReturn(mutableListOf(mockDataEvent).iterator())
            `when`(mockDataEvent.type).thenReturn(DataEvent.TYPE_CHANGED)
            `when`(mockDataEvent.dataItem).thenReturn(mockDataItem)
            `when`(mockDataItem.uri).thenReturn(mockUri)
            `when`(mockUri.path).thenReturn(percorso)
            dataMapItemStatic.`when`<DataMapItem> { DataMapItem.fromDataItem(mockDataItem) }.thenReturn(mockDataMapItem)
            `when`(mockDataMapItem.dataMap).thenReturn(mockDataMap)
            `when`(mockDataMap.getLong(chiaveMillis, 0L)).thenReturn(millis)
            `when`(mockDataMap.getBoolean(chiaveCorre, false)).thenReturn(true)
            `when`(mockDataMap.getLong(WearConstants.KEY_TIMESTAMP, 0L)).thenReturn(System.currentTimeMillis() - 120_000L)
            service.onDataChanged(mockDataEventBuffer)
            shadowOf(Looper.getMainLooper()).idle()
        }

        try {
            consegna(WearConstants.PATH_TIMER_STATE, WearConstants.KEY_TIMER_MILLIS, WearConstants.KEY_TIMER_RUNNING, 60_000L)
            consegna(WearConstants.PATH_KEEPER_TIMER, WearConstants.KEY_KEEPER_MILLIS, WearConstants.KEY_KEEPER_RUNNING, 300_000L)
            consegna(WearConstants.PATH_KEEPER_TIMER, WearConstants.KEY_KEEPER_MILLIS, WearConstants.KEY_KEEPER_RUNNING, 60_000L)
        } finally {
            manager.unregisterReceiver(receiver)
        }

        val (cronometro, portiere, finito) = ricevuti
        assertEquals(180_000.0, cronometro.getLongExtra(WearConstants.KEY_TIMER_MILLIS, -1L).toDouble(), 2_000.0)
        assertEquals(180_000.0, portiere.getLongExtra(WearConstants.KEY_KEEPER_MILLIS, -1L).toDouble(), 2_000.0)
        assertEquals("finito durante il viaggio", 0L, finito.getLongExtra(WearConstants.KEY_KEEPER_MILLIS, -1L))
        assertEquals(false, finito.getBooleanExtra(WearConstants.KEY_KEEPER_RUNNING, true))
    }

    /**
     * Un aggiornamento di punteggio dall'orologio arriva all'interfaccia come broadcast locale, coi
     * due valori giusti negli extra, e i valori NON finiscono nel log.
     *
     * Prima c'era solo l'asserzione negativa sul log, con la verifica del broadcast scritta come
     * commento: il test passava anche se il servizio non inviava niente.
     */
    @Test
    fun `onDataChanged inoltra il punteggio 10 a 5 in broadcast e non lo scrive nel log`() {
        // LocalBroadcastManager vuole un contesto: il servizio va costruito da Robolectric.
        service =
            org.robolectric.Robolectric
                .buildService(SimplifiedDataLayerListenerService::class.java)
                .get()

        val ricevuti = mutableListOf<Intent>()
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    ricevuti.add(intent)
                }
            }
        val manager = LocalBroadcastManager.getInstance(ApplicationProvider.getApplicationContext())
        manager.registerReceiver(receiver, IntentFilter(SimplifiedDataLayerListenerService.ACTION_SCORE_UPDATE))

        `when`(mockDataEventBuffer.count).thenReturn(1)
        `when`(mockDataEventBuffer.get(0)).thenReturn(mockDataEvent)
        // Iteratore per il forEach del servizio
        `when`(mockDataEventBuffer.iterator()).thenReturn(mutableListOf(mockDataEvent).iterator())

        `when`(mockDataEvent.type).thenReturn(DataEvent.TYPE_CHANGED)
        `when`(mockDataEvent.dataItem).thenReturn(mockDataItem)
        `when`(mockDataItem.uri).thenReturn(mockUri)
        `when`(mockUri.path).thenReturn(WearConstants.PATH_SCORE)

        dataMapItemStatic.`when`<DataMapItem> { DataMapItem.fromDataItem(mockDataItem) }.thenReturn(mockDataMapItem)
        `when`(mockDataMapItem.dataMap).thenReturn(mockDataMap)
        `when`(mockDataMap.getInt(WearConstants.KEY_TEAM1_SCORE, 0)).thenReturn(10)
        `when`(mockDataMap.getInt(WearConstants.KEY_TEAM2_SCORE, 0)).thenReturn(5)

        try {
            service.onDataChanged(mockDataEventBuffer)
            shadowOf(Looper.getMainLooper()).idle()
        } finally {
            manager.unregisterReceiver(receiver)
        }

        assertEquals("un solo broadcast di punteggio", 1, ricevuti.size)
        assertEquals(10, ricevuti[0].getIntExtra(WearConstants.KEY_TEAM1_SCORE, -1))
        assertEquals(5, ricevuti[0].getIntExtra(WearConstants.KEY_TEAM2_SCORE, -1))

        val fughe =
            ShadowLog
                .getLogsForTag("SimplifiedDataService")
                .filter { it.msg.contains("T1=10") || it.msg.contains("T2=5") }
        assertTrue("Dati di punteggio nel log: ${fughe.map { it.msg }}", fughe.isEmpty())
    }

    /**
     * L4: un orologio che ha gia' parlato v2 non ha piu' un punteggio v1 da ascoltare: il suo 0-0
     * arrivato in ritardo (un DataItem puo' tardare minuti) svuoterebbe il motore. Il MATCH_STATE
     * invece passa sempre, anche da un nodo v2: e' l'unico modo di chiudere per gli orologi v2
     * precedenti a L4, che non conoscono end_match. Un orologio che non ha mai parlato v2 resta
     * ascoltato su entrambi: e' la compatibilita' con gli orologi non aggiornati.
     */
    @Test
    fun `del nodo che ha gia' parlato v2 non arriva il punteggio v1 ma arriva MATCH_STATE`() {
        service =
            org.robolectric.Robolectric
                .buildService(SimplifiedDataLayerListenerService::class.java)
                .get()
        val ricevuti = mutableListOf<String>()
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    intent.action?.let { ricevuti.add(it) }
                }
            }
        val manager = LocalBroadcastManager.getInstance(ApplicationProvider.getApplicationContext())
        manager.registerReceiver(
            receiver,
            IntentFilter().apply {
                addAction(SimplifiedDataLayerListenerService.ACTION_SCORE_UPDATE)
                addAction(SimplifiedDataLayerListenerService.ACTION_MATCH_STATE_UPDATE)
            },
        )
        val nodoV2 = "orologio-v2-${java.util.UUID.randomUUID()}"
        val nodoVecchio = "orologio-v1-${java.util.UUID.randomUUID()}"

        // Il nodo v2 manda una sequenza: da qui e' un orologio che parla v2.
        val messaggio = mock(com.google.android.gms.wearable.MessageEvent::class.java)
        `when`(messaggio.path).thenReturn(WearConstants.MSG_SCORE_INTENT)
        `when`(messaggio.sourceNodeId).thenReturn(nodoV2)
        `when`(messaggio.data)
            .thenReturn(
                DataMap()
                    .apply {
                        putString(WearConstants.KEY_INTENT_KIND, WearConstants.INTENT_END_MATCH)
                        putLong(WearConstants.KEY_SEQ, 1L)
                    }.toByteArray(),
            )
        service.onMessageReceived(messaggio)

        `when`(mockDataEventBuffer.iterator()).thenAnswer { mutableListOf(mockDataEvent).iterator() }
        `when`(mockDataEvent.type).thenReturn(DataEvent.TYPE_CHANGED)
        `when`(mockDataEvent.dataItem).thenReturn(mockDataItem)
        `when`(mockDataItem.uri).thenReturn(mockUri)
        dataMapItemStatic.`when`<DataMapItem> { DataMapItem.fromDataItem(mockDataItem) }.thenReturn(mockDataMapItem)
        `when`(mockDataMapItem.dataMap).thenReturn(mockDataMap)
        `when`(mockDataMap.getInt(WearConstants.KEY_TEAM1_SCORE, 0)).thenReturn(0)
        `when`(mockDataMap.getInt(WearConstants.KEY_TEAM2_SCORE, 0)).thenReturn(0)
        `when`(mockDataMap.getBoolean(WearConstants.KEY_MATCH_ACTIVE, true)).thenReturn(false)

        try {
            listOf(WearConstants.PATH_SCORE, WearConstants.PATH_MATCH_STATE).forEach { path ->
                `when`(mockUri.path).thenReturn(path)
                `when`(mockUri.host).thenReturn(nodoV2)
                service.onDataChanged(mockDataEventBuffer)
            }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(
                "dal nodo v2 solo la chiusura, mai il punteggio: $ricevuti",
                listOf(SimplifiedDataLayerListenerService.ACTION_MATCH_STATE_UPDATE),
                ricevuti,
            )
            ricevuti.clear()

            listOf(WearConstants.PATH_SCORE, WearConstants.PATH_MATCH_STATE).forEach { path ->
                `when`(mockUri.path).thenReturn(path)
                `when`(mockUri.host).thenReturn(nodoVecchio)
                service.onDataChanged(mockDataEventBuffer)
            }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(
                listOf(
                    SimplifiedDataLayerListenerService.ACTION_SCORE_UPDATE,
                    SimplifiedDataLayerListenerService.ACTION_MATCH_STATE_UPDATE,
                ),
                ricevuti,
            )
        } finally {
            manager.unregisterReceiver(receiver)
        }
    }

    /**
     * L6: il telefono scrive gli stessi path che ascolta. Se il Data Layer gli riconsegna i propri
     * DataItem, un punteggio scritto da lui tornerebbe come punteggio dell'orologio e riscriverebbe
     * il registro del motore. Un DataItem col suo stesso host e' scartato; uno di un altro nodo passa.
     */
    @Test
    fun `un DataItem scritto dal nodo locale e' scartato e uno dell'orologio passa`() {
        val nodoLocale = mock(Node::class.java)
        `when`(nodoLocale.id).thenReturn("telefono-locale")
        val nodeClient = mock(NodeClient::class.java)
        `when`(nodeClient.localNode).thenReturn(Tasks.forResult(nodoLocale))

        mockStatic(Wearable::class.java).use { wearableStatic ->
            wearableStatic
                .`when`<NodeClient> { Wearable.getNodeClient(org.mockito.ArgumentMatchers.any(Context::class.java)) }
                .thenReturn(nodeClient)

            service =
                org.robolectric.Robolectric
                    .buildService(SimplifiedDataLayerListenerService::class.java)
                    .create()
                    .get()
            // L'id del nodo locale arriva su un listener del thread principale.
            shadowOf(Looper.getMainLooper()).idle()

            val ricevuti = mutableListOf<Intent>()
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context,
                        intent: Intent,
                    ) {
                        ricevuti.add(intent)
                    }
                }
            val manager = LocalBroadcastManager.getInstance(ApplicationProvider.getApplicationContext())
            manager.registerReceiver(receiver, IntentFilter(SimplifiedDataLayerListenerService.ACTION_SCORE_UPDATE))

            `when`(mockDataEventBuffer.iterator()).thenAnswer { mutableListOf(mockDataEvent).iterator() }
            `when`(mockDataEvent.type).thenReturn(DataEvent.TYPE_CHANGED)
            `when`(mockDataEvent.dataItem).thenReturn(mockDataItem)
            `when`(mockDataItem.uri).thenReturn(mockUri)
            `when`(mockUri.path).thenReturn(WearConstants.PATH_SCORE)
            dataMapItemStatic.`when`<DataMapItem> { DataMapItem.fromDataItem(mockDataItem) }.thenReturn(mockDataMapItem)
            `when`(mockDataMapItem.dataMap).thenReturn(mockDataMap)
            `when`(mockDataMap.getInt(WearConstants.KEY_TEAM1_SCORE, 0)).thenReturn(3)
            `when`(mockDataMap.getInt(WearConstants.KEY_TEAM2_SCORE, 0)).thenReturn(2)

            try {
                `when`(mockUri.host).thenReturn("telefono-locale")
                service.onDataChanged(mockDataEventBuffer)
                shadowOf(Looper.getMainLooper()).idle()
                assertTrue("un DataItem del nodo locale non va inoltrato: ${ricevuti.size}", ricevuti.isEmpty())

                `when`(mockUri.host).thenReturn("orologio-remoto")
                service.onDataChanged(mockDataEventBuffer)
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals("quello dell'orologio si", 1, ricevuti.size)
                assertEquals(3, ricevuti[0].getIntExtra(WearConstants.KEY_TEAM1_SCORE, -1))
            } finally {
                manager.unregisterReceiver(receiver)
            }
        }
    }
}
