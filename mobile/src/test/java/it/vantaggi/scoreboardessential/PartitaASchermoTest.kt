package it.vantaggi.scoreboardessential

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.graphics.Insets
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.bottomsheet.BottomSheetBehavior
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.database.AppDatabase
import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.database.Role
import it.vantaggi.scoreboardessential.domain.models.MatchEventType
import it.vantaggi.scoreboardessential.padelelite.PadelEliteConfig
import it.vantaggi.scoreboardessential.service.MatchTimerService
import it.vantaggi.scoreboardessential.shared.cartelli.FoglioCheGira
import it.vantaggi.scoreboardessential.shared.communication.OptimizedWearDataSync
import it.vantaggi.scoreboardessential.ui.scegliDaElenco
import it.vantaggi.scoreboardessential.utils.LocaleHelper
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mockingDetails
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.Duration

/** La schermata della partita aperta davvero, com'e' nella versione pubblica: senza Padel Elite. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "it-w411dp-h923dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PartitaASchermoTest {
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        istanza(db)
        preferenze("app_prefs").edit().putBoolean("onboarding_completed", true).commit()
        runBlocking {
            db.playerDao().insert(Player(playerId = 1, playerName = "Anna", appearances = 0, goals = 0))
            db.playerDao().insert(Player(playerId = 2, playerName = "Bruno", appearances = 0, goals = 0))
        }
    }

    @After
    fun tearDown() {
        db.close()
        istanza(null)
    }

    private fun preferenze(nome: String) = RuntimeEnvironment.getApplication().getSharedPreferences(nome, Context.MODE_PRIVATE)

    private fun istanza(valore: AppDatabase?) {
        val campo = AppDatabase::class.java.getDeclaredField("instance")
        campo.isAccessible = true
        campo.set(null, valore)
    }

    private fun attendi(
        cosa: String,
        condizione: () -> Boolean,
    ) {
        val fine = System.currentTimeMillis() + 5_000
        while (!condizione()) {
            check(System.currentTimeMillis() < fine) { "troppo tardi: $cosa" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    private fun partitaDiCalcio(): Pair<MainActivity, MainViewModel> {
        preferenze("match_settings_prefs").edit().putString("active_sport", SportRegistry.FOOTBALL).commit()
        val servizio = Robolectric.buildService(MatchTimerService::class.java).create().get()
        shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(
            ComponentName(servizio, MatchTimerService::class.java),
            servizio.onBind(null),
        )
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val viewModel = (RuntimeEnvironment.getApplication() as ScoreboardEssentialApplication).motore()
        attendi("i giocatori non sono arrivati") { viewModel.allPlayers.value?.size == 2 }
        return activity to viewModel
    }

    /**
     * Rosso se l'elenco esclude solo chi e' gia' nella stessa squadra: lo stesso giocatore finiva da tutte e due le parti,
     * e la partita salvata, che tiene un lato per giocatore, ne perdeva uno.
     */
    @Test
    fun `chi e' gia' nella squadra 1 non si offre per la squadra 2`() {
        val (activity, viewModel) = partitaDiCalcio()
        viewModel.addPlayerToTeam(PlayerWithRoles(Player(1, "Anna", 0, 0), emptyList()), 1)
        attendi("Anna non e' entrata") { viewModel.team1Players.value?.size == 1 }

        // Prima del primo punto si apre la pagina dei nomi (PreparazioneDellaPartitaTest); a partita iniziata l'elenco.
        viewModel.addScore(1)
        activity.findViewById<View>(R.id.add_team2_player_button).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val elenco = (ShadowDialog.getLatestDialog() as AlertDialog).listView.adapter
        assertEquals(listOf("Bruno"), (0 until elenco.count).map { elenco.getItem(it).toString() })
    }

    /** Rosso se il portiere fermo dice «00:00»: prima del primo conto mostrava lo zero del servizio e non la durata. */
    @Test
    fun `il portiere fermo mostra la durata da cui partira'`() {
        val (activity, _) = partitaDiCalcio()

        assertEquals("05:00", activity.findViewById<TextView>(R.id.keeper_timer_textview).text.toString())
    }

    /** Rosso se un comando della partita si tocca su meno di 48dp: i due −1 erano alti 40. */
    @Test
    fun `ogni comando della partita si tocca su almeno 48dp`() {
        val (activity, _) = partitaDiCalcio()
        // La barra prende le sue larghezze dopo la prima misura: si guarda a schermata ferma.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        val densita = activity.resources.displayMetrics.density

        fun piccoli(vista: View): List<String> {
            if (!vista.isShown) return emptyList()
            val dentro = (vista as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { piccoli(g.getChildAt(it)) } }.orEmpty()
            val piccola = vista.isClickable && minOf(vista.width, vista.height) < 47.5f * densita
            return if (piccola) dentro + "${vista.id.let(vista.resources::getResourceEntryName)} ${vista.width}x${vista.height}" else dentro
        }
        assertEquals(emptyList<String>(), piccoli(activity.findViewById(R.id.main_root)))
    }

    /** Rosso se la versione senza Padel Elite mostra nelle impostazioni del telefono le notifiche di una funzione che non ha. */
    @Test
    fun `il canale della diretta c'e' solo dove c'e' Padel Elite`() {
        val canali =
            (RuntimeEnvironment.getApplication().getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .notificationChannels
                .map { it.id }
        assertTrue("i canali dell'app ci sono", canali.size >= 4)
        assertEquals(PadelEliteConfig.fromBuildConfig().isConfigured, ScoreboardEssentialApplication.CHANNEL_ID_DIRETTA in canali)
    }

    /** Rosso se la riga usa le sigle: «Anna entra in ANN» era il nome della squadra gia' rifatto con chi era appena entrato. */
    @Test
    fun `chi entra entra nella squadra, col nome scelto se c'e'`() {
        val (_, viewModel) = partitaDiCalcio()
        val righe = {
            viewModel.matchEvents.value
                .orEmpty()
                .map { it.event }
        }

        viewModel.addPlayerToTeam(PlayerWithRoles(Player(1, "Anna", 0, 0), emptyList()), 1)
        attendi("Anna entra in Squadra 1, non ${righe()}") { "Anna entra in Squadra 1" in righe() }

        viewModel.setTeam2Name("Rondine")
        viewModel.addPlayerToTeam(PlayerWithRoles(Player(2, "Bruno", 0, 0), emptyList()), 2)
        attendi("Bruno entra in Rondine, non ${righe()}") { "Bruno entra in Rondine" in righe() }
    }

    /** Rosso se il foglio della rosa dice «Squadra 1» anche quando la squadra ha un nome. */
    @Test
    fun `la rosa porta il nome scelto`() {
        val (activity, viewModel) = partitaDiCalcio()
        val titolo = { activity.findViewById<TextView>(R.id.team1_roster_label).text.toString() }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Squadra 1", titolo())

        viewModel.setTeam1Name("Rondine")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Rondine", titolo())
    }

    /** Rosso se il campo mostra «Team 1», il nome interno, a chi ha l'app in italiano. */
    @Test
    fun `il dialogo del nome parte dal predefinito nella lingua dell'app`() {
        val (activity, _) = partitaDiCalcio()
        activity.findViewById<View>(R.id.team1_name_container).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val campo = ShadowDialog.getLatestDialog().findViewById<TextView>(R.id.team_name_input)
        assertEquals("Squadra 1", campo.text.toString())
    }

    /** Rosso se le voci tornano nel grigio del testo secondario: sembravano spente. */
    @Test
    fun `le voci dei dialoghi a elenco sono in testo primario`() {
        val (activity, viewModel) = partitaDiCalcio()
        viewModel.addScore(1)
        activity.findViewById<View>(R.id.add_team1_player_button).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val semplice = (ShadowDialog.getLatestDialog() as AlertDialog).listView
        activity.scegliDaElenco("Sport", listOf("Calcio", "Padel"), 0) {}
        shadowOf(Looper.getMainLooper()).idle()
        val conSpunta = (ShadowDialog.getLatestDialog() as AlertDialog).listView

        listOf(semplice, conSpunta).forEach { elenco ->
            val voce = elenco.adapter.getView(0, null, elenco) as TextView
            assertEquals(activity.getColor(R.color.text_primary), voce.currentTextColor)
        }
    }

    /** Rosso se chi gira in porta vede ruoli o modulo, se col portiere fisso mancano, o se un ruolo mancante inventa il modulo. */
    @Test
    fun `ruoli e modulo stanno nelle squadre solo col portiere fisso`() {
        val (activity, viewModel) = partitaDiCalcio()
        val adapter = activity.findViewById<RecyclerView>(R.id.team1_roster_recyclerview).adapter as TeamRosterAdapter
        val modulo = activity.findViewById<TextView>(R.id.team1_formation)

        fun conRuolo(
            id: Int,
            nome: String,
            ruolo: Role?,
        ) = PlayerWithRoles(Player(id, nome, 0, 0), listOfNotNull(ruolo))

        fun righe(): List<String> =
            (0 until adapter.itemCount).map { posto ->
                val riga = adapter.onCreateViewHolder(FrameLayout(activity), 0)
                adapter.onBindViewHolder(riga, posto)
                val nome = riga.itemView.findViewById<TextView>(R.id.player_name)
                nome.text.toString().replace('\u00A0', ' ')
            }
        viewModel.addPlayerToTeam(conRuolo(1, "Elia", Role(14, "Centravanti", "ATTACCO")), 1)
        viewModel.addPlayerToTeam(conRuolo(2, "Anna", Role(1, "Portiere", "PORTA")), 1)
        attendi("la rosa") { adapter.itemCount == 2 }
        assertEquals("si gira in porta", listOf("Elia", "Anna"), righe())
        assertEquals(View.GONE, modulo.visibility)

        viewModel.accendiIlCambioPortiere(false)
        attendi("i ruoli") { righe() == listOf("Anna · POR", "Elia · ATT") }
        assertEquals("0-0-1", modulo.text.toString())
        assertEquals(View.VISIBLE, modulo.visibility)

        viewModel.addPlayerToTeam(conRuolo(3, "Bruno", null), 1)
        attendi("Bruno") { adapter.itemCount == 3 }
        assertEquals("chi non ha un ruolo sta in fondo", "Bruno", righe().last())
        assertEquals("il modulo sarebbe inventato", View.GONE, modulo.visibility)
    }

    /** Rosso se chi e' gia' in squadra resta col nome o col ruolo di quando e' entrato fino al riavvio, o cambia posto. */
    @Test
    fun `nome e ruolo cambiati in Giocatori arrivano a chi e' gia' in squadra`() {
        val (_, viewModel) = partitaDiCalcio()
        val attacco = Role(14, "Centravanti", "ATTACCO")
        runBlocking { db.playerDao().insertRole(attacco) }
        viewModel.allPlayers.value
            .orEmpty()
            .sortedBy { it.player.playerId }
            .forEach { viewModel.addPlayerToTeam(it, 1) }
        attendi("la rosa") { viewModel.team1Players.value?.size == 2 }

        runBlocking { db.playerDao().updatePlayerWithRoles(Player(1, "Annalisa", 0, 0), listOf(attacco.roleId)) }
        attendi("il nome nuovo") { viewModel.team1Players.value?.map { it.player.playerName } == listOf("Annalisa", "Bruno") }
        attendi("il ruolo") {
            viewModel.team1Players.value
                ?.first()
                ?.roles == listOf(attacco)
        }
    }

    /** Rosso se annullando un −1 il dialogo parla di un gol e di un punteggio che scende: invece risale. */
    @Test
    fun `il dialogo di Annulla dice se toglie un gol o una correzione`() {
        val (activity, viewModel) = partitaDiCalcio()
        viewModel.addScore(1)
        viewModel.addScore(1)

        fun titoloDelDialogo(): String {
            shadowOf(Looper.getMainLooper()).idle()
            activity.findViewById<View>(R.id.undo_goal_button).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val dialogo = ShadowDialog.getLatestDialog() as AlertDialog
            val testi =
                listOf(
                    dialogo.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.text,
                    dialogo.getButton(AlertDialog.BUTTON_POSITIVE).text,
                    dialogo.getButton(AlertDialog.BUTTON_NEGATIVE).text,
                )
            dialogo.dismiss()
            return testi.joinToString(" | ")
        }
        assertEquals("Annullare il gol appena segnato? | Annulla il gol | Tieni il gol", titoloDelDialogo())

        viewModel.subtractScore(1)
        assertEquals("Annullare la correzione? | Annulla la correzione | Tieni la correzione", titoloDelDialogo())
    }

    /** Rosso se scorrendo il foglio i testi passano sotto l'ora e le icone di sistema. */
    @Test
    fun `scorrendo il foglio i testi si fermano sotto la barra di stato`() {
        val (activity, _) = partitaDiCalcio()
        val foglio = activity.findViewById<androidx.core.widget.NestedScrollView>(R.id.match_sheet)
        val barra = 90
        val insets =
            WindowInsetsCompat
                .Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, barra, 0, 0))
                .build()
        ViewCompat.dispatchApplyWindowInsets(activity.findViewById(R.id.main_root), insets)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("il contenuto comincia sotto la barra", barra, foglio.paddingTop)
        assertTrue("e ci resta anche scorrendo", foglio.clipToPadding)
    }

    /**
     * Rosso se il foglio aperto e' alto quanto il contenuto: con poco dentro si fermava sotto la cima e dietro restava
     * in vista una striscia della partita, o sopra il bordo basso.
     */
    @Test
    fun `il foglio Partita aperto copre sempre tutto lo schermo`() {
        val (activity, _) = partitaDiCalcio()
        val radice = activity.findViewById<View>(R.id.main_root)
        val foglio = activity.findViewById<View>(R.id.match_sheet)
        val dettaglio = activity.findViewById<View>(R.id.scoreboard_details)
        val looper = shadowOf(Looper.getMainLooper())
        val barra = 142
        val insets =
            WindowInsetsCompat
                .Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, barra, 0, 0))
                .build()
        activity.findViewById<View>(R.id.match_sheet_button).performClick()

        // Le tre misure: gli mancano 100 px come sull'emulatore, piu' della barra di stato, e un contenuto che scorre.
        listOf(100, barra + 20, -300).forEach { manca ->
            dettaglio.minimumHeight = radice.height - barra - manca
            looper.idleFor(Duration.ofSeconds(1))
            // La finestra finta rimette la barra a zero a ogni giro del looper: barra e misura si danno a mano.
            ViewCompat.dispatchApplyWindowInsets(radice, insets)
            radice.measure(
                View.MeasureSpec.makeMeasureSpec(radice.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(radice.height, View.MeasureSpec.EXACTLY),
            )
            radice.layout(0, 0, radice.width, radice.height)
            assertEquals("la barra di stato", barra, foglio.paddingTop)
            assertEquals("il fondo, quando mancano $manca px", radice.height, foglio.bottom)
            assertEquals("la cima, quando mancano $manca px", 0, foglio.top)
        }
    }

    private fun fogli(activity: MainActivity) =
        activity.findViewById<FoglioCheGira>(R.id.team1_foglio) to activity.findViewById<FoglioCheGira>(R.id.team2_foglio)

    /**
     * Rosso se un punto gira il foglio sbagliato o tutti e due, se il nome fa girare un foglio, se si gira
     * rientrando nell'app o se uscendo resta un giro a meta'.
     */
    @Test
    fun `un punto gira solo il suo foglio, e aprire o rinominare non gira niente`() {
        val (activity, viewModel) = partitaDiCalcio()
        val (uno, due) = fogli(activity)
        val looper = shadowOf(Looper.getMainLooper())
        assertEquals("aprendo la partita non gira niente", 0 to 0, uno.giriPartiti to due.giriPartiti)
        InstrumentationRegistry.getInstrumentation().callActivityOnStop(activity)
        InstrumentationRegistry.getInstrumentation().callActivityOnStart(activity)
        viewModel.addScore(1)
        looper.idle()
        assertEquals("nel primo mezzo secondo no", 0, uno.giriPartiti)
        looper.idleFor(Duration.ofSeconds(1))

        viewModel.addScore(1)
        looper.idle()
        assertEquals(1 to 0, uno.giriPartiti to due.giriPartiti)
        viewModel.addScore(2)
        looper.idle()
        assertEquals(1 to 1, uno.giriPartiti to due.giriPartiti)
        activity.findViewById<View>(R.id.team2_subtract_button_card).performClick()
        looper.idle()
        assertEquals("il -1 gira il suo", 1 to 2, uno.giriPartiti to due.giriPartiti)
        viewModel.setTeam1Name("Leoni")
        looper.idle()
        assertEquals("il nome non e' un punto", 1 to 2, uno.giriPartiti to due.giriPartiti)
        assertEquals("2", activity.findViewById<TextView>(R.id.team1_score_textview).text.toString())
        assertEquals("0", activity.findViewById<TextView>(R.id.team2_score_textview).text.toString())
    }

    /** Rosso se un punto riscrive anche la cifra dell'altro lato: TalkBack leggerebbe tutti e due i punteggi. */
    @Test
    fun `un punto riscrive solo la cifra del suo lato`() {
        val (activity, viewModel) = partitaDiCalcio()
        var riscritte = 0
        activity.findViewById<TextView>(R.id.team2_score_textview).doAfterTextChanged { riscritte++ }
        viewModel.addScore(1)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("1", activity.findViewById<TextView>(R.id.team1_score_textview).text.toString())
        assertEquals(0, riscritte)
    }

    /** Rosso se "Vince ..." tiene il nome vecchio, o se il doppio tocco sull'ultimo punto apre il dialogo di fine. */
    @Test
    fun `a partita finita il nome nuovo arriva anche a chi ha vinto, e il bottone aspetta`() {
        val (activity, viewModel) = partitaDiCalcio()
        assertTrue(viewModel.selectSport(SportRegistry.PADEL))
        val looper = shadowOf(Looper.getMainLooper())
        looper.idleFor(Duration.ofSeconds(1))
        repeat(24) { viewModel.addScore(1) }
        val titolo = activity.findViewById<TextView>(R.id.esito_titolo)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.esito).visibility)

        // Prima di ogni idle(): i fotogrammi delle animazioni portano avanti l'orologio finto di circa 450ms, e la guardia
        // ne dura 500. Qualche fotogramma in piu' e il doppio tocco non era piu' un doppio tocco.
        val nuova = activity.findViewById<View>(R.id.new_match_button)
        ShadowDialog.reset()
        nuova.performClick()
        assertNull("il doppio tocco ha aperto il dialogo", ShadowDialog.getLatestDialog())

        viewModel.setTeam1Name("Leoni")
        looper.idle()
        assertEquals("Vince Leoni", titolo.text.toString())

        looper.idleFor(Duration.ofSeconds(1))
        nuova.performClick()
        assertNotNull(ShadowDialog.getLatestDialog())
    }

    /**
     * Rosso se il tabellone tiene i nomi predefiniti nella lingua di prima: il modello vive piu' della schermata, e diceva
     * "Team 1" con le impostazioni che dicevano "Squadra 1". Non prova la lingua dell'applicazione fino ad Android 12
     * (`testo` nel ViewModel): in Robolectric schermata e applicazione hanno le stesse risorse.
     */
    @Test
    @Config(sdk = [30], qualifiers = "en-w411dp-h923dp-xxhdpi")
    fun `cambiata la lingua nell'app il tabellone dice Squadra 1`() {
        val (activity, viewModel) = partitaDiCalcio()
        assertEquals("Team 1", viewModel.team1Name.value)
        try {
            LocaleHelper.apply("it")
            shadowOf(Looper.getMainLooper()).idle()
            val riaperta = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals("Squadra 1", viewModel.team1Name.value)
            assertEquals("Squadra 1", riaperta.findViewById<TextView>(R.id.team1_name_textview).text.toString())
        } finally {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
            activity.finish()
        }
    }

    private fun cambiaIlNome(
        activity: MainActivity,
        nome: String,
    ) {
        activity.findViewById<View>(R.id.team1_name_container).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialogo = ShadowDialog.getLatestDialog() as AlertDialog
        dialogo.findViewById<TextView>(R.id.team_name_input)!!.text = nome
        dialogo.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    /**
     * Rosso se il nome scelto dal tabellone resta solo nella partita: alla prima impostazione che cambia (anche il colore
     * scelto nello stesso dialogo) tornava quello di prima.
     */
    @Test
    fun `il nome cambiato dal tabellone resta quando cambia un'impostazione`() {
        val (activity, viewModel) = partitaDiCalcio()
        val impostazioni = (RuntimeEnvironment.getApplication() as ScoreboardEssentialApplication).matchSettingsRepository

        cambiaIlNome(activity, "Leoni")
        attendi("il nome non e' cambiato") { viewModel.team1Name.value == "Leoni" }
        runBlocking { impostazioni.setTeam1Color(0xFF123456.toInt()) }
        attendi("il colore non e' arrivato") { viewModel.team1Color.value == 0xFF123456.toInt() }

        assertEquals("Leoni", viewModel.team1Name.value)
        assertEquals("alla prossima apertura", "Leoni", runBlocking { impostazioni.getTeam1Name() })
    }

    /**
     * Rosso se le righe del punteggio tengono il nome che la squadra aveva allora: la striscia e la partita ripristinata
     * dicono quello di adesso, e lo stesso gol aveva due nomi. Chi e' entrato in squadra resta com'era scritto.
     */
    @Test
    fun `cambiato il nome della squadra lo prendono anche i suoi gol nel registro`() {
        val (activity, viewModel) = partitaDiCalcio()
        val anna = PlayerWithRoles(Player(1, "Anna", 0, 0), emptyList())
        viewModel.addPlayerToTeam(anna, 1)
        repeat(3) { viewModel.addScore(1) }
        viewModel.addScore(2)
        assertTrue(viewModel.attributeScorer(0, anna))
        viewModel.subtractScore(1)

        cambiaIlNome(activity, "Gufi")
        attendi("il nome non e' cambiato") { viewModel.team1Name.value == "Gufi" }
        cambiaIlNome(activity, "Leoni")
        attendi("il nome non e' cambiato di nuovo") { viewModel.team1Name.value == "Leoni" }
        shadowOf(Looper.getMainLooper()).idle()

        val righe = viewModel.registroDelFoglio.value!!
        assertEquals(
            listOf("Leoni", "Leoni", "Anna"),
            righe.filter { it.type == MatchEventType.SCORE && it.team == 1 }.map { it.player },
        )
        assertEquals("Squadra 2", righe.single { it.type == MatchEventType.SCORE && it.team == 2 }.player)
        assertTrue(righe.any { it.event == "Correzione per Leoni" })
        assertTrue(righe.any { it.event == "Anna entra in Squadra 1" })
    }

    /** Rosso se salvare il dialogo senza toccare il nome fissa "Squadra 1": in inglese il nome non cambierebbe piu'. */
    @Test
    fun `salvare il nome predefinito non lo fa diventare un nome scelto`() {
        val (activity, viewModel) = partitaDiCalcio()
        val impostazioni = (RuntimeEnvironment.getApplication() as ScoreboardEssentialApplication).matchSettingsRepository

        cambiaIlNome(activity, "Leoni")
        attendi("il nome non e' cambiato") { viewModel.team1Name.value == "Leoni" }
        cambiaIlNome(activity, "Squadra 1")
        attendi("il nome non e' tornato") { viewModel.team1Name.value == "Squadra 1" }

        assertEquals("Team 1", runBlocking { impostazioni.getTeam1Name() })
    }

    private fun cambiaInItaliano(controlla: () -> Unit) =
        try {
            LocaleHelper.apply("it")
            shadowOf(Looper.getMainLooper()).idle()
            Robolectric.buildActivity(MainActivity::class.java).setup().get()
            shadowOf(Looper.getMainLooper()).idle()
            controlla()
        } finally {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
        }

    /** Rosso se le righe gia' scritte nel registro restano nella lingua di prima, coi nomi predefiniti e i ruoli dentro. */
    @Test
    @Config(sdk = [30], qualifiers = "en-w411dp-h923dp-xxhdpi")
    fun `cambiata la lingua si riscrive anche il registro del calcio`() {
        val (activity, viewModel) = partitaDiCalcio()
        val anna = PlayerWithRoles(Player(1, "Anna", 0, 0), listOf(Role(1, "Portiere", "PORTA")))
        viewModel.addPlayerToTeam(anna, 1)
        viewModel.addScore(1)
        viewModel.addScore(2)
        assertTrue(viewModel.attributeScorer(0, anna))
        viewModel.subtractScore(2)
        shadowOf(Looper.getMainLooper()).idle()

        fun righe() = viewModel.registroDelFoglio.value!!
        assertTrue(righe().any { it.event == "Anna added to Team 1" })
        assertTrue(righe().any { it.event == "Score correction for Team 2" })
        val quante = righe().size

        cambiaInItaliano {
            val testi = righe().map { it.event }
            assertEquals("nessuna riga in piu' o in meno", quante, testi.size)
            assertTrue(
                testi.toString(),
                testi.containsAll(listOf("Nuova partita pronta", "Anna entra in Squadra 1", "Correzione per Squadra 2")),
            )
            val gol = righe().first { it.playerId == 1 }
            assertEquals("Anna" to "Portiere", gol.player to gol.playerRole)
            assertEquals("Squadra 2", righe().first { it.type == MatchEventType.SCORE && it.playerId == null }.player)
        }
        activity.finish()
    }

    private fun iconeScure(activity: MainActivity) =
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).isAppearanceLightStatusBars

    private fun portaIlFoglio(
        activity: MainActivity,
        stato: Int,
    ) {
        BottomSheetBehavior.from(activity.findViewById<View>(R.id.match_sheet)).state = stato
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
    }

    /** Rosso se col tema chiaro ora e batteria restano bianche sul foglio Partita aperto, o scure sul nero della partita. */
    @Test
    fun `le icone di stato diventano scure sul foglio chiaro e tornano chiare`() {
        val (activity, _) = partitaDiCalcio()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertFalse(iconeScure(activity))

        portaIlFoglio(activity, BottomSheetBehavior.STATE_EXPANDED)
        val foglio = activity.findViewById<View>(R.id.match_sheet)
        assertEquals("anche con le rose vuote il foglio arriva in cima", 0, foglio.top)
        assertTrue(iconeScure(activity))

        portaIlFoglio(activity, BottomSheetBehavior.STATE_HIDDEN)
        assertFalse(iconeScure(activity))
    }

    /** Rosso se le icone diventano scure anche sul foglio nero del tema scuro. */
    @Test
    fun `sul foglio scuro le icone di stato restano chiare`() {
        preferenze("user_preferences").edit().putString("appearance", "dark").commit()
        val (activity, _) = partitaDiCalcio()

        portaIlFoglio(activity, BottomSheetBehavior.STATE_EXPANDED)

        assertFalse(iconeScure(activity))
    }

    private fun righeASchermo(activity: MainActivity): Int {
        repeat(5) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        }
        return activity.findViewById<RecyclerView>(R.id.match_log_recyclerview).childCount
    }

    /** Rosso se il registro mostra ogni riga da subito: dopo 17-18 «Fine partita» stava in fondo a oltre 50 righe. */
    @Test
    fun `il registro lungo parte dalle ultime cinque righe e si apre e si chiude dal titolo`() {
        val (activity, viewModel) = partitaDiCalcio()
        val comando = activity.findViewById<TextView>(R.id.match_log_toggle)
        val foglio = BottomSheetBehavior.from(activity.findViewById<View>(R.id.match_sheet))
        foglio.state = BottomSheetBehavior.STATE_EXPANDED

        repeat(RIGHE_SENZA_COMANDO - 1) { viewModel.addScore(1) }
        assertEquals("con la riga di inizio partita ci stanno tutte", RIGHE_SENZA_COMANDO, righeASchermo(activity))
        assertFalse(comando.isShown)

        repeat(20) { viewModel.addScore(2) }
        assertEquals(RIGHE_RECENTI, righeASchermo(activity))
        assertEquals("Mostra tutto (26)", comando.text.toString())

        comando.performClick()
        assertEquals(26, righeASchermo(activity))
        assertEquals("Mostra meno", comando.text.toString())
        viewModel.addScore(1)
        assertEquals("aperto resta aperto anche col gol dopo", 27, righeASchermo(activity))

        comando.performClick()
        assertEquals(RIGHE_RECENTI, righeASchermo(activity))

        // Aperto e lasciato cosi': chiuso il foglio, la volta dopo riparte corto.
        comando.performClick()
        assertEquals(27, righeASchermo(activity))
        foglio.state = BottomSheetBehavior.STATE_HIDDEN
        assertEquals(RIGHE_RECENTI, righeASchermo(activity))
    }

    /** Rosso se le correzioni di fila riempiono le cinque righe del registro chiuso: una riga sola, col numero. */
    @Test
    fun `sei correzioni di fila sono una riga nel registro`() {
        val (activity, viewModel) = partitaDiCalcio()
        repeat(6) { viewModel.addScore(1) }
        repeat(6) { viewModel.subtractScore(1) }
        assertEquals(RIGHE_RECENTI, righeASchermo(activity))

        val prima = activity.findViewById<RecyclerView>(R.id.match_log_recyclerview).getChildAt(0)
        assertEquals("Correzione per Squadra 1 × 6", prima.findViewById<TextView>(R.id.event_description).text.toString())
        assertEquals("0", prima.findViewById<TextView>(R.id.cartellino_1).text.toString())
    }

    /** Rosso se un cambio di tema o di lingua richiude il registro sotto gli occhi di chi lo leggeva. */
    @Test
    fun `il registro aperto resta aperto quando la schermata si ricrea`() {
        val (activity, viewModel) = partitaDiCalcio()
        repeat(10) { viewModel.addScore(1) }
        BottomSheetBehavior.from(activity.findViewById<View>(R.id.match_sheet)).state = BottomSheetBehavior.STATE_EXPANDED
        righeASchermo(activity)
        activity.findViewById<View>(R.id.match_log_toggle).performClick()
        val stato = android.os.Bundle()
        InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(activity, stato)

        val nuova = Robolectric.buildActivity(MainActivity::class.java).setup(stato).get()

        assertEquals(11, righeASchermo(nuova))
    }

    /**
     * Rosso senza il ricontrollo periodico: caduto il Bluetooth col tabellone davanti, l'icona restava "collegato".
     * E rosso se continua a controllare con la schermata dietro.
     */
    @Test
    fun `a schermo davanti l'orologio si ricontrolla da solo, dietro no`() {
        val (activity, viewModel) = partitaDiCalcio()
        val connessione = mock<OptimizedWearDataSync>()
        val campo = MainViewModel::class.java.getDeclaredField("connectionManager")
        campo.isAccessible = true
        campo.set(viewModel, connessione)
        // Nella schermata vera la parola accanto a Chiudi c'e', intera.
        val parola = activity.findViewById<TextView>(R.id.watch_status_text)
        assertEquals("Scollegato", parola.text.toString())
        assertTrue("la parola non si vede intera", parola.isShown && parola.width >= parola.paint.measureText("Scollegato"))

        fun controlli() = mockingDetails(connessione).invocations.count { it.method.name == "refreshConnection" }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3 * INTERVALLO_VERIFICA_OROLOGIO_MS))
        assertTrue("controlli in 45 secondi: ${controlli()}", controlli() >= 3)

        InstrumentationRegistry.getInstrumentation().callActivityOnPause(activity)
        val prima = controlli()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3 * INTERVALLO_VERIFICA_OROLOGIO_MS))
        assertEquals("ha controllato anche dietro", prima, controlli())
    }

    /**
     * Rosso se la richiesta vive nell'Activity: una pausa la interrompeva a meta', e una richiesta interrotta vale
     * "scollegato". Rosso anche senza il limite di tempo: una richiesta senza risposta fermava tutte le altre.
     */
    @Test
    fun `la pausa non interrompe la verifica dell'orologio, il tempo scaduto si'`() {
        val (activity, viewModel) = partitaDiCalcio()
        val connessione = mock<OptimizedWearDataSync>()
        var interrotte = 0
        connessione.stub {
            onBlocking { refreshConnection() } doSuspendableAnswer {
                try {
                    awaitCancellation()
                } finally {
                    interrotte++
                }
            }
        }
        val campo = MainViewModel::class.java.getDeclaredField("connectionManager")
        campo.isAccessible = true
        campo.set(viewModel, connessione)
        val orologio = shadowOf(Looper.getMainLooper())
        while (mockingDetails(connessione).invocations.isEmpty()) orologio.idleFor(Duration.ofMillis(100))

        InstrumentationRegistry.getInstrumentation().callActivityOnPause(activity)
        orologio.idle()
        assertEquals("la pausa ha interrotto la verifica", 0, interrotte)
        orologio.idleFor(Duration.ofMillis(TIMEOUT_VERIFICA_OROLOGIO_MS))
        assertEquals("la verifica senza risposta non scade", 1, interrotte)
    }
}
