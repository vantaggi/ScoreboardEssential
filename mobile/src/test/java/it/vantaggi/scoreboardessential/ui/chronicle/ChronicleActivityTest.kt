package it.vantaggi.scoreboardessential.ui.chronicle

import android.os.Looper
import android.text.Spanned
import android.text.style.SuperscriptSpan
import android.view.View
import android.view.ViewGroup
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import androidx.room.Room
import it.vantaggi.scoreboardessential.FunzioniExtra
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.cartelli.FondoDelFoglio
import it.vantaggi.scoreboardessential.core.LoggedEvent
import it.vantaggi.scoreboardessential.core.MatchLogCodec
import it.vantaggi.scoreboardessential.core.ScoringEvent
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.core.TeamInk
import it.vantaggi.scoreboardessential.database.AppDatabase
import it.vantaggi.scoreboardessential.database.Match
import it.vantaggi.scoreboardessential.database.MatchPlayerCrossRef
import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.database.Team
import it.vantaggi.scoreboardessential.ui.EmptyStateView
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * La Cronaca aperta su partite vere, lette dal database: ogni sezione dice cio' che la partita
 * sa; quando non lo sa la sezione sparisce e una riga in fondo dice che cosa manca (passo 5).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "it")
class ChronicleActivityTest {
    /** Il grigio dei testi di prima, il vecchio stencil_white, che non e' piu' un colore dell'app. */
    private val grigioDiPrima = 0xFFE0E0E0.toInt()

    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        // Come in AddEditPlayerActivityTest: un database in memoria al posto di quello vero.
        database =
            Room
                .inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        setDatabaseInstance(database)
        // Con -Pplay partono spente: qui si guarda la Cronaca intera, qualunque test sia passato prima.
        FunzioniExtra.attive = true
        runBlocking {
            database.teamDao().insertWithId(Team(id = 1, name = "Rossi", color = 0xFFFFD600.toInt(), logoUri = null))
            // Blu notte: sulla card sparirebbe, la Cronaca lo schiarisce come grafica.
            database.teamDao().insertWithId(Team(id = 2, name = "Blu", color = 0xFF1A237E.toInt(), logoUri = null))
            // I predefiniti del tabellone (G-6): lato 1 lime e lato 2 ciano, chart-1 e chart-2.
            database.teamDao().insertWithId(Team(id = 3, name = "Lime", color = 0xFFC8F135.toInt(), logoUri = null))
            database.teamDao().insertWithId(Team(id = 4, name = "Ciano", color = 0xFF00E5FF.toInt(), logoUri = null))
            listOf("Anna", "Bruno", "Carla", "Dario").forEachIndexed { i, nome ->
                database.playerDao().insert(Player(playerId = i + 1, playerName = nome, appearances = 0, goals = 0))
            }
        }
    }

    @After
    fun tearDown() {
        database.close()
        setDatabaseInstance(null)
    }

    private fun setDatabaseInstance(instance: AppDatabase?) {
        val field = AppDatabase::class.java.getDeclaredField("instance")
        field.isAccessible = true
        field.set(null, instance)
    }

    /** Un game di padel col punto secco: quattro punti di fila. */
    private fun game(side: Int) = List(4) { side }

    /**
     * Una partita chiusa: le squadre 1 e 2, Anna e Bruno col lato 1, Carla e Dario col lato 2.
     * [sides] e' chi ha vinto ogni punto; con [stepMs] ogni punto ha il suo tempo, senza no.
     */
    private fun salva(
        sides: List<Int>,
        serveOrder: String,
        stepMs: Long?,
        sportId: String = SportRegistry.PADEL,
        team1Id: Int = 1,
        team2Id: Int = 2,
    ): Int =
        runBlocking {
            val registro = sides.mapIndexed { i, side -> LoggedEvent(ScoringEvent.Point(side), stepMs?.let { i * it }) }
            val partita =
                Match(
                    team1Id = team1Id,
                    team2Id = team2Id,
                    team1Score = 1,
                    team2Score = 0,
                    timestamp = 1_790_193_000_000L,
                    sportId = sportId,
                    eventLog = MatchLogCodec.encode(registro),
                    serveOrder = serveOrder,
                    startedAt = if (stepMs == null) null else 1_790_190_240_000L,
                )
            val id = database.matchDao().insert(partita).toInt()
            database.matchDao().insertMatchPlayerCrossRefs(
                listOf(1 to 1, 2 to 1, 3 to 2, 4 to 2).map { (player, side) -> MatchPlayerCrossRef(id, player, side) },
            )
            id
        }

    /**
     * Apre la Cronaca e aspetta che abbia caricato. Le query sospese di Room girano su un
     * esecutore suo, non sul Main finto: si fa girare il looper finche' le sezioni compaiono.
     */
    private fun apri(matchId: Int): ChronicleActivity {
        val activity =
            Robolectric
                .buildActivity(ChronicleActivity::class.java, ChronicleActivity.intent(RuntimeEnvironment.getApplication(), matchId))
                .setup()
                .get()
        val limite = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < limite) {
            shadowOf(Looper.getMainLooper()).idle()
            val caricata =
                activity.findViewById<View>(R.id.chronicle_sections).visibility == View.VISIBLE ||
                    activity.findViewById<View>(R.id.chronicle_unavailable).visibility == View.VISIBLE
            if (caricata) return activity
            Thread.sleep(10)
        }
        throw AssertionError("la Cronaca non ha caricato la partita $matchId")
    }

    private fun testi(view: View): List<String> =
        when (view) {
            is TextView -> listOf(view.text.toString())
            is ViewGroup -> (0 until view.childCount).flatMap { testi(view.getChildAt(it)) }
            else -> emptyList()
        }

    private fun sezione(
        activity: ChronicleActivity,
        id: Int,
    ): List<String> = testi(activity.findViewById<View>(id).findViewById(R.id.section_body))

    private fun visibile(
        activity: ChronicleActivity,
        id: Int,
    ): Boolean = activity.findViewById<View>(id).visibility == View.VISIBLE

    private fun nonRegistrati(activity: ChronicleActivity): List<String> =
        listOf(R.id.chronicle_not_recorded, R.id.chronicle_not_recorded_reason)
            .map { activity.findViewById<TextView>(it) }
            .filter { it.visibility == View.VISIBLE }
            .map { it.text.toString() }

    /**
     * La prima versione di Google Play: restano tabellone, game e tempi. Rosso se una sezione delle funzioni extra
     * ricompare o se la riga in fondo parla del servizio, che li' non c'e'.
     */
    @Test
    fun `senza funzioni extra la Cronaca e' tabellone, game e tempi`() {
        val sides = (1..6).flatMap { game(1) }
        FunzioniExtra.attive = false
        try {
            val completa = apri(salva(sides, serveOrder = "1,3,2,4", stepMs = 30_000L))
            val visibili =
                listOf(
                    R.id.section_scoreboard,
                    R.id.section_momentum,
                    R.id.section_games,
                    R.id.section_serve,
                    R.id.section_times,
                    R.id.section_moments,
                ).filter { visibile(completa, it) }
            assertEquals(listOf(R.id.section_scoreboard, R.id.section_games, R.id.section_times), visibili)

            assertEquals(emptyList<String>(), nonRegistrati(apri(salva(sides, serveOrder = "", stepMs = 30_000L))))
        } finally {
            FunzioniExtra.attive = true
        }
    }

    /**
     * La richiesta del brief: senza ordine di servizio e senza tempi la Cronaca lo dice, invece
     * di mostrare una tabella vuota o una durata di zero minuti. Dal passo 5 lo dice una riga in
     * fondo, e le due sezioni non ci sono.
     */
    @Test
    fun `senza ordine di servizio e senza tempi le due sezioni spariscono e lo dice una riga in fondo`() {
        // 6-0: ventiquattro punti di fila per Rossi.
        val id = salva((1..6).flatMap { game(1) }, serveOrder = "", stepMs = null)

        val cronaca = apri(id)

        assertFalse(visibile(cronaca, R.id.section_serve))
        assertFalse(visibile(cronaca, R.id.section_times))
        // Che cosa manca, poi perche' e cosa fare: nell'app l'ordine di servizio nasce dalle rose e non si imposta a mano.
        assertEquals(
            listOf(
                "Non registrati in questa partita: servizio e tempi",
                "Con due giocatori per squadra nelle rose prima del primo punto, qui vedrai punti e game vinti al servizio da ciascuno. " +
                    "I punti di questa partita non hanno l'ora. Le partite nuove la registrano.",
            ),
            nonRegistrati(cronaca),
        )
        // Il resto si calcola lo stesso: il tabellone e la striscia non dipendono da chi serviva.
        assertTrue(sezione(cronaca, R.id.section_scoreboard).contains("Punti vinti 24 – 0 · Game 6 – 0"))
        assertEquals(listOf("24 punti di fila per Rossi nel 1° set"), sezione(cronaca, R.id.section_moments))
        // Senza servitore non si sa cos'e' un break: la legenda non ne parla.
        assertTrue(
            sezione(cronaca, R.id.section_games)
                .contains("Il colore dice chi ha vinto il game: Rossi o, con la riga in fondo, Blu."),
        )
    }

    /**
     * Con ordine e tempi le stesse sezioni si riempiono: il controllo che le frasi di prima
     * dipendano dal dato che manca e non siano scritte sempre.
     */
    @Test
    fun `con ordine di servizio e tempi servizio, tempi e tie-break ci sono`() {
        // Game alterni fino al 6-6, poi tie-break 7-5 per Rossi.
        val games = (1..6).flatMap { game(1) + game(2) }
        val tieBreak = List(5) { listOf(1, 2) }.flatten() + listOf(1, 1)
        // A1, B1, A2, B2: Anna, Carla, Bruno, Dario.
        val id = salva(games + tieBreak, serveOrder = "1,3,2,4", stepMs = 20_000L)

        val cronaca = apri(id)

        val servizio = sezione(cronaca, R.id.section_serve)
        assertTrue(servizio.containsAll(listOf("Al servizio", "Anna", "Bruno", "Carla", "Dario")))
        // Anna e Bruno prima: la tabella e' per coppia, poi nell'ordine di servizio.
        assertEquals(listOf("Anna", "Bruno", "Carla", "Dario"), servizio.filter { it in setOf("Anna", "Bruno", "Carla", "Dario") })

        val tempi = sezione(cronaca, R.id.section_times)
        assertTrue(tempi.contains("Durata"))
        assertTrue(visibile(cronaca, R.id.section_serve) && visibile(cronaca, R.id.section_times))
        assertEquals(emptyList<String>(), nonRegistrati(cronaca))

        assertTrue(sezione(cronaca, R.id.section_moments).contains("Tie-break del 1° set a Rossi, 7-5"))
        assertTrue(sezione(cronaca, R.id.section_games).contains("TB 7-5"))
    }

    /**
     * Nel singolare l'ordine di servizio non esiste e non serve: il servizio si legge per squadra,
     * senza la frase delle rose a due. Rossi serve il game 0 e lo perde, Blu serve il game 1 e lo
     * perde, Rossi tiene il game 2: 4 punti su 8 e 1 game su 2 per Rossi, 0 su 4 e 0 su 1 per Blu.
     */
    @Test
    fun `nel singolare il servizio e le palle break si leggono per squadra`() {
        val id = salva(game(2) + game(1) + game(1), serveOrder = "", stepMs = null, sportId = SportRegistry.TENNIS)

        val cronaca = apri(id)

        val servizio = sezione(cronaca, R.id.section_serve)
        assertEquals(
            listOf(
                "Al servizio",
                "Punti vinti",
                "Game tenuti",
                "Rossi",
                "50%",
                "1 su 2",
                "Blu",
                "0%",
                "0 su 1",
                "Rossi: palle break convertite 1 su 1",
                "Blu: palle break convertite 1 su 1",
            ),
            servizio,
        )
        assertTrue(sezione(cronaca, R.id.section_games).any { it.contains("B è un break") })
        // La B sta sui game vinti da chi riceveva: Blu vince il game 0 che serve Rossi e Rossi il game 1 che serve Blu.
        assertEquals(
            listOf("0-1" to true, "1-1" to true, "2-1" to false),
            cartelliniDei(cronaca).map {
                it.findViewById<TextView>(R.id.game_punteggio).text.toString() to
                    (it.findViewById<View>(R.id.game_break).visibility == View.VISIBLE)
            },
        )
    }

    /** Senza punti resta il tabellone, che dice che cosa manca e perche'; il resto non c'e', nemmeno la riga in fondo. */
    @Test
    fun `senza punti resta solo il tabellone che lo dice`() {
        val id = salva(emptyList(), serveOrder = "", stepMs = null, sportId = SportRegistry.TENNIS)

        val cronaca = apri(id)

        assertEquals(2, sezione(cronaca, R.id.section_scoreboard).size)
        assertEquals("Nessun punto registrato", sezione(cronaca, R.id.section_scoreboard).first())
        for (id2 in listOf(R.id.section_momentum, R.id.section_games, R.id.section_serve, R.id.section_times, R.id.section_moments)) {
            assertFalse("la sezione $id2 c'e' senza dati", visibile(cronaca, id2))
        }
        assertEquals(emptyList<String>(), nonRegistrati(cronaca))
    }

    /** L'andamento da tre punti in su: con due il tabellone dice gia' tutto. */
    @Test
    fun `l'andamento compare da tre punti`() {
        assertFalse(visibile(apri(salva(listOf(1, 2), serveOrder = "", stepMs = null)), R.id.section_momentum))
        assertTrue(visibile(apri(salva(listOf(1, 2, 1), serveOrder = "", stepMs = null)), R.id.section_momentum))
    }

    @Test
    fun `una partita che non c'e' piu' dice che la cronaca non e' disponibile`() {
        val cronaca = apri(matchId = 999)

        assertEquals(View.VISIBLE, cronaca.findViewById<View>(R.id.chronicle_unavailable).visibility)
        assertEquals(View.GONE, cronaca.findViewById<View>(R.id.chronicle_sections).visibility)
    }

    // --- G-5: l'aspetto sui ruoli della UI Constitution ---

    private fun tutteLeViste(view: View): List<View> =
        listOf(view) + ((view as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { tutteLeViste(g.getChildAt(it)) } } ?: emptyList())

    private fun testiDellaCronaca(activity: ChronicleActivity): List<TextView> =
        tutteLeViste(activity.findViewById(R.id.chronicle_sections)).filterIsInstance<TextView>()

    /** Le cifre dei cartelli: larghe come quelle del file di Anton, e di nessun altro carattere. */
    private fun inAnton(vista: TextView): Boolean {
        fun larghezza(carattere: android.graphics.Typeface?) =
            android.graphics
                .Paint()
                .apply {
                    textSize = 100f
                    typeface = carattere
                }.measureText("0123456789")
        val anton =
            androidx.core.content.res.ResourcesCompat
                .getFont(vista.context, it.vantaggi.scoreboardessential.shared.R.font.anton)
        return kotlin.math.abs(larghezza(vista.typeface) - larghezza(anton)) < 0.5f
    }

    /** Il testo in Inter con un numero ha `tnum`, cosi' i numeri stanno in fila; le cifre dei cartelli sono in Anton. */
    private fun cifreNonTabulari(testi: List<TextView>): List<String> =
        testi
            .filter { v -> v.text.any { it.isDigit() } && v.fontFeatureSettings?.contains("tnum") != true && !inAnton(v) }
            .map { it.text.toString() }

    /** Nessun maiuscolo forzato e nessun colore fuori dai due livelli di testo. */
    private fun testiFuoriRegola(
        testi: List<TextView>,
        ctx: android.content.Context,
    ): List<String> {
        val ammessi = setOf(ctx.getColor(R.color.text_primary), ctx.getColor(R.color.text_secondary))
        return testi
            .filter { it.isAllCaps || it.currentTextColor !in ammessi }
            .map { "${it.text} (maiuscolo=${it.isAllCaps}, colore=${Integer.toHexString(it.currentTextColor)})" }
    }

    private fun tieBreakDiRossi(): Int {
        val games = (1..6).flatMap { game(1) + game(2) }
        val tieBreak = List(5) { listOf(1, 2) }.flatten() + listOf(1, 1)
        return salva(games + tieBreak, serveOrder = "1,3,2,4", stepMs = 20_000L)
    }

    private fun cartelliniDei(activity: ChronicleActivity): List<View> =
        tutteLeViste(activity.findViewById(R.id.section_games)).filter {
            it.findViewById<View?>(R.id.game_punteggio) != null &&
                it.background is FondoDelFoglio
        }

    private fun graficoDi(activity: ChronicleActivity): MomentumView =
        tutteLeViste(activity.findViewById(R.id.section_momentum)).filterIsInstance<MomentumView>().single()

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun `i numeri della Cronaca sono tabulari e il testo e' sui due livelli senza maiuscolo`() {
        val cronaca = apri(tieBreakDiRossi())
        val testi = testiDellaCronaca(cronaca)

        assertTrue("pochi testi: ${testi.size}", testi.size > 40)
        assertEquals(emptyList<String>(), cifreNonTabulari(testi))
        // Nei cartellini dei game il testo e' nell'inchiostro del foglio (nero o bianco), fuori nei due livelli.
        val neiCartellini = cartelliniDei(cronaca).flatMap { tutteLeViste(it) }.filterIsInstance<TextView>()
        assertTrue("cartellini senza testo", neiCartellini.isNotEmpty())
        assertTrue(neiCartellini.all { !it.isAllCaps && it.currentTextColor in setOf(TeamInk.NERO, TeamInk.BIANCO) })
        assertEquals(emptyList<String>(), testiFuoriRegola(testi - neiCartellini.toSet(), cronaca))
        // Falsificazione: un testo con un numero senza `tnum`, o col grigio di prima, o in maiuscolo, viene trovato.
        val storto =
            TextView(cronaca).apply {
                text = "24"
                setTextColor(grigioDiPrima)
            }
        assertEquals(listOf("24"), cifreNonTabulari(listOf(storto)))
        assertEquals(1, testiFuoriRegola(listOf(storto), cronaca).size)
        val maiuscolo =
            TextView(cronaca).apply {
                isAllCaps = true
                setTextColor(cronaca.getColor(R.color.text_primary))
            }
        assertEquals(1, testiFuoriRegola(listOf(maiuscolo), cronaca).size)
    }

    @Test
    fun `le sei sezioni stanno sulla pagina nell'ordine della dashboard, e solo il servizio ha il fondo del gruppo`() {
        // Una partita con tutto: servizio, tempi, tie-break. Senza un dato la sua sezione non c'e'.
        val cronaca = apri(tieBreakDiRossi())
        val sezioni = cronaca.findViewById<ViewGroup>(R.id.chronicle_sections)
        val figli = (0 until sezioni.childCount).map { sezioni.getChildAt(it) }

        val titoli = figli.map { it.findViewById<TextView>(R.id.section_title) }
        assertEquals(
            listOf("Tabellone", "Andamento", "Game per game", "Servizio", "Tempi", "Momenti chiave"),
            titoli.map { it.text.toString() },
        )
        assertEquals("il tabellone non ripete il suo nome", View.GONE, titoli.first().visibility)
        assertEquals(
            listOf(R.id.section_serve),
            figli.filter { it.findViewById<View>(R.id.section_body).background != null }.map { it.id },
        )
    }

    /** Ogni game e' un cartellino nel colore di chi l'ha vinto; il lato 2 ha la riga in fondo, il lato 1 no. */
    @Test
    fun `i cartellini dei game hanno il colore del vincitore e il segno del lato 2`() {
        val cartellini = cartelliniDei(apri(salva(game(1) + game(2), serveOrder = "", stepMs = null)))
        val fondi = cartellini.map { it.background as FondoDelFoglio }
        assertEquals(listOf(0xFFFFD600.toInt(), 0xFF1A237E.toInt()), fondi.map { it.corpo })
        assertEquals(listOf(0, 1), fondi.map { it.fasce.size })
        assertEquals(listOf("1-0, game a Rossi", "1-1, game a Blu"), cartellini.map { it.contentDescription.toString() })
        // Il numero regge su qualunque colore scelto.
        cartellini.zip(fondi).forEach { (vista, fondo) ->
            assertTrue(TeamInk.contrast(vista.findViewById<TextView>(R.id.game_punteggio).currentTextColor, fondo.corpo) >= 4.5)
        }
    }

    /** Le righe della tabella del servizio: la linea sta fra una riga e l'altra, rientrata al testo, mai ai bordi. */
    @Test
    fun `fra le righe del servizio ci sono linee sottili rientrate e non prima ne' dopo`() {
        val cronaca = apri(tieBreakDiRossi())
        val densita = cronaca.resources.displayMetrics.density
        val sottile = cronaca.resources.getDimensionPixelSize(R.dimen.border_width)
        val tabella = tutteLeViste(cronaca.findViewById(R.id.section_serve)).filterIsInstance<TableLayout>().single()

        val figli = (0 until tabella.childCount).map { tabella.getChildAt(it) }
        assertTrue("righe e linee alternate: ${figli.size}", figli.size >= 5 && figli.size % 2 == 1)
        figli.forEachIndexed { i, v ->
            val linea = i % 2 == 1
            assertEquals("figlio $i", linea, v.layoutParams.height == sottile && v !is ViewGroup)
            if (linea) {
                assertEquals(16f, (v.layoutParams as ViewGroup.MarginLayoutParams).marginStart / densita, 0.5f)
            }
        }
    }

    @Test
    fun `cio' che manca dice che cosa e perche', senza punti esclamativi`() {
        val cronaca = apri(salva((1..6).flatMap { game(1) }, serveOrder = "", stepMs = null))

        val manca = nonRegistrati(cronaca)
        assertEquals("titolo e motivo: $manca", 2, manca.size)
        assertFalse(manca.any { it.contains("!") })
        assertFalse("il titolo non e' una frase chiusa dal punto: ${manca[0]}", manca[0].endsWith("."))
        // Con il solo servizio che manca la riga e' al singolare.
        val senzaServizio = apri(salva((1..6).flatMap { game(1) }, serveOrder = "", stepMs = 20_000L))
        assertEquals("Non registrato in questa partita: servizio", nonRegistrati(senzaServizio).first())
        // Senza nessun punto il tabellone dice che cosa manca e perche'.
        val senzaPunti = apri(salva(emptyList(), serveOrder = "", stepMs = null))
        assertEquals(2, sezione(senzaPunti, R.id.section_scoreboard).size)
        assertFalse(sezione(senzaPunti, R.id.section_scoreboard).any { it.contains("!") })
    }

    /** Nessun ritocco: il grafico e' nei colori con cui si e' giocato, e la forma la tiene la linea d'inchiostro. */
    @Test
    fun `l'andamento usa i colori con cui si e' giocato`() {
        val punti = (1..3).flatMap { game(1) } + (1..2).flatMap { game(2) }
        assertEquals(0xFFFFD600.toInt() to 0xFF1A237E.toInt(), graficoDi(apri(salva(punti, serveOrder = "", stepMs = null))).sideColors)
    }

    @Test
    fun `dalla cronaca che non si legge si torna allo storico`() {
        val cronaca = apri(matchId = 999)
        cronaca.findViewById<EmptyStateView>(R.id.chronicle_unavailable).actionButton.performClick()
        assertTrue(cronaca.isFinishing)
    }

    @Test
    fun `il tie-break ha l'apice nel tabellone e il grafico nomina i due lati`() {
        val cronaca = apri(tieBreakDiRossi())

        val conApice =
            testiDellaCronaca(cronaca).filter { v ->
                (v.text as? Spanned)?.getSpans(0, v.text.length, SuperscriptSpan::class.java)?.isNotEmpty() == true
            }
        // Un apice per lato nel set del tie-break: 7 con 7 in apice e 6 con 5 in apice.
        assertEquals(listOf("77", "65"), conApice.map { it.text.toString() })
        // Il grafico nomina i due lati: il secondo segno oltre al colore.
        assertEquals(listOf("Rossi", "Blu"), graficoDi(cronaca).labels.map { it.substringBefore(" +") })
    }

    /**
     * Col testo al 200% un nome lungo restava su una riga e allargava la tabella del tabellone oltre il
     * bordo destro del gruppo (giro di prove del 28-10, Fase 4: «Sangiorgese» tagliato). Ora la colonna
     * dei nomi si stringe e il nome va a capo. Rosso se la colonna torna a non stringersi.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `al 200 per cento il nome lungo resta dentro il tabellone`() {
        runBlocking {
            database.teamDao().insertWithId(Team(id = 5, name = "Polisportiva Sangiorgese", color = 0xFF00E5FF.toInt(), logoUri = null))
        }
        RuntimeEnvironment.setFontScale(2f)
        val punti = (1..3).flatMap { game(1) } + (1..2).flatMap { game(2) }
        val cronaca = apri(salva(punti, serveOrder = "", stepMs = null, team2Id = 5))

        val tabella =
            tutteLeViste(cronaca.findViewById(R.id.section_scoreboard)).filterIsInstance<TableLayout>().single()
        val righe = tutteLeViste(tabella).filterIsInstance<TableRow>()
        assertTrue("il tabellone ha le righe dei lati", righe.size >= 2)
        righe.forEach { riga ->
            val ultima = riga.getChildAt(riga.childCount - 1)
            assertTrue("una cella finisce a ${ultima.right} oltre la tabella larga ${tabella.width}", ultima.right <= tabella.width)
        }
        val nome = testiDellaCronaca(cronaca).single { it.text.toString() == "Polisportiva Sangiorgese" }
        assertTrue("il nome lungo e' largo ${nome.width}, piu' della tabella", nome.width <= tabella.width)
    }
}
