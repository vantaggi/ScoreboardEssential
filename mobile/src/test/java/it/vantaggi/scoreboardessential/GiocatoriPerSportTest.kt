package it.vantaggi.scoreboardessential

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.PopupMenu
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import com.google.android.material.textfield.TextInputEditText
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.database.AppDatabase
import it.vantaggi.scoreboardessential.database.Match
import it.vantaggi.scoreboardessential.database.MatchPlayerCrossRef
import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.database.PlayerRoleCrossRef
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.database.Role
import it.vantaggi.scoreboardessential.database.Team
import kotlinx.coroutines.flow.first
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

/**
 * I Giocatori seguono lo sport in uso (passo 6b della revisione dei menu). Nel padel la riga e' il
 * nome e le partite, senza gol ne' ruoli, e non ci sono i filtri per ruolo ne' l'ordine "Per gol";
 * nel calcio ci sono tutti. La ricerca e' un campo nella pagina e ignora maiuscole e accenti.
 * Le partite in riga sono quelle dello sport in uso, contate dallo storico: chi gioca a piu' sport non
 * vede nel calcio le partite di padel.
 * Rosso se nel padel tornano gol, ruoli o "Per gol", se il calcio li perde, se l'ordine in uso non
 * ha la spunta, se la ricerca distingue «Nicolò» da «nicolo», o se una riga somma gli sport.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "it")
class GiocatoriPerSportTest {
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        istanza(db)
        runBlocking {
            db.teamDao().insertWithId(Team(id = 1, name = "Rossi", color = 0, logoUri = null))
            db.teamDao().insertWithId(Team(id = 2, name = "Blu", color = 0, logoUri = null))
            db.playerDao().insertRole(Role(roleId = 1, name = "Portiere", category = "PORTA"))
            // Il totale della colonna somma gli sport e qui non conta: le righe leggono lo storico.
            db.playerDao().insert(Player(playerId = 1, playerName = "Nicolò", appearances = 9, goals = 2))
            db.playerDao().insert(Player(playerId = 2, playerName = "Bruno", appearances = 9, goals = 0))
            db.playerDao().addRoleToPlayer(PlayerRoleCrossRef(playerId = 1, roleId = 1))
        }
    }

    @After
    fun tearDown() {
        db.close()
        istanza(null)
    }

    private fun istanza(valore: AppDatabase?) {
        val campo = AppDatabase::class.java.getDeclaredField("instance")
        campo.isAccessible = true
        campo.set(null, valore)
    }

    /** Una partita chiusa di [sport] con i [giocatori] sul lato 1. */
    private fun partita(
        sport: String,
        vararg giocatori: Int,
    ) = runBlocking {
        val match = Match(team1Id = 1, team2Id = 2, team1Score = 1, team2Score = 0, timestamp = 1L, sportId = sport)
        val id = db.matchDao().insert(match).toInt()
        db.matchDao().insertMatchPlayerCrossRefs(giocatori.map { MatchPlayerCrossRef(id, it, teamNumber = 1) })
    }

    private fun sport(id: String) {
        RuntimeEnvironment
            .getApplication()
            .getSharedPreferences("match_settings_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("active_sport", id)
            .commit()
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

    private fun valori(lista: RecyclerView): List<String> {
        lista.measure(0, 0)
        lista.layout(0, 0, 1080, 2000)
        return (0 until lista.childCount).map { i ->
            val riga = lista.getChildAt(i)
            val gol = riga.findViewById<TextView>(R.id.player_value)
            val partite = riga.findViewById<TextView>(R.id.player_matches)
            assertEquals(
                "il numero grande e la sua descrizione",
                partite.text.toString(),
                partite.contentDescription.toString().substringBefore(' '),
            )
            "${riga.findViewById<TextView>(R.id.player_name).text}: ${partite.contentDescription}" +
                if (gol.visibility == View.VISIBLE) " · ${gol.text}" else ""
        }
    }

    /** Il menu della barra, preparato dalla schermata come lo vedrebbe chi lo apre. */
    private fun menuDi(giocatori: PlayersManagementActivity): android.view.Menu {
        val menu = PopupMenu(giocatori, giocatori.findViewById(R.id.toolbar)).menu
        giocatori.menuInflater.inflate(R.menu.menu_players_management, menu)
        giocatori.onPrepareOptionsMenu(menu)
        return menu
    }

    @Test
    fun `nel padel la riga e' il nome e le partite, senza ruoli ne' Per gol`() {
        sport(SportRegistry.PADEL)
        repeat(3) { partita(SportRegistry.PADEL, 2) }
        partita(SportRegistry.PADEL, 1)
        // Le partite di calcio non si sommano a quelle di padel.
        partita(SportRegistry.FOOTBALL, 1, 2)
        val giocatori = Robolectric.buildActivity(PlayersManagementActivity::class.java).setup().get()
        val lista = giocatori.findViewById<RecyclerView>(R.id.players_recyclerview)
        attendi("le righe del padel non sono arrivate") { valori(lista) == listOf("Bruno: 3 partite", "Nicolò: 1 partita") }

        assertEquals(View.GONE, giocatori.findViewById<View>(R.id.roles_filter_scrollview).visibility)
        val menu = menuDi(giocatori)
        assertFalse("Per gol nel padel", menu.findItem(R.id.action_sort_goals).isVisible)
        assertTrue("l'ordine in uso non ha la spunta", menu.findItem(R.id.action_sort_name).isChecked)
    }

    @Test
    fun `nel calcio ci sono i gol, i ruoli e Per gol`() {
        sport(SportRegistry.FOOTBALL)
        repeat(3) { partita(SportRegistry.FOOTBALL, 2) }
        partita(SportRegistry.FOOTBALL, 1)
        // Le partite di padel non si sommano a quelle di calcio.
        repeat(2) { partita(SportRegistry.PADEL, 1, 2) }
        val giocatori = Robolectric.buildActivity(PlayersManagementActivity::class.java).setup().get()
        val lista = giocatori.findViewById<RecyclerView>(R.id.players_recyclerview)
        attendi("le righe del calcio non sono arrivate") {
            valori(lista) == listOf("Bruno: 3 partite", "Nicolò: 1 partita · 2 gol")
        }

        attendi("i filtri per ruolo non sono comparsi") {
            giocatori.findViewById<View>(R.id.roles_filter_scrollview).visibility == View.VISIBLE
        }
        assertTrue(menuDi(giocatori).findItem(R.id.action_sort_goals).isVisible)
    }

    @Test
    fun `la ricerca e' un campo nella pagina e ignora gli accenti`() {
        sport(SportRegistry.PADEL)
        partita(SportRegistry.PADEL, 1, 2)
        val giocatori = Robolectric.buildActivity(PlayersManagementActivity::class.java).setup().get()
        val lista = giocatori.findViewById<RecyclerView>(R.id.players_recyclerview)
        attendi("le righe non sono arrivate") { valori(lista).size == 2 }

        giocatori.findViewById<TextInputEditText>(R.id.players_search_edit).setText("NICOLO")

        attendi("la ricerca non ha filtrato") { valori(lista) == listOf("Nicolò: 1 partita") }
        // La lente nella barra che apriva un campo invisibile non c'e' piu'.
        assertEquals(0, giocatori.resources.getIdentifier("action_search", "id", giocatori.packageName))
    }

    private fun conRuolo(
        nome: String,
        ruolo: String,
    ) = PlayerWithRoles(Player(playerName = nome, appearances = 0, goals = 0), listOf(Role(1, ruolo, "PORTA")))

    @Test
    fun `la ricerca guarda i ruoli solo dove i ruoli contano`() {
        val elenco = listOf(conRuolo("Anna", "Portiere"), conRuolo("Bruno", "Ala"))

        assertEquals(listOf("Anna"), PlayersManagementViewModel.cerca(elenco, "porti", conRuoli = true).map { it.player.playerName })
        assertEquals(emptyList<String>(), PlayersManagementViewModel.cerca(elenco, "porti", conRuoli = false).map { it.player.playerName })
        assertEquals(elenco, PlayersManagementViewModel.cerca(elenco, "  ", conRuoli = false))
    }

    // --- Controllo prima di Google Play (23 dicembre 2026) ---

    /**
     * Rosso se un nome che non va chiude di nuovo il dialogo: si perdevano nome e ruoli, e un nome di 40 lettere passava
     * da qui mentre Modifica giocatore ne accetta 30.
     */
    @Test
    fun `un nome troppo lungo resta nel dialogo con l'errore sotto il campo`() {
        sport(SportRegistry.FOOTBALL)
        val giocatori = Robolectric.buildActivity(PlayersManagementActivity::class.java).setup().get()
        CreatePlayerDialogFragment().show(giocatori.supportFragmentManager, "CreatePlayerDialog")
        shadowOf(Looper.getMainLooper()).idle()
        val dialogo =
            org.robolectric.shadows.ShadowDialog
                .getLatestDialog() as androidx.appcompat.app.AlertDialog
        val nome = dialogo.findViewById<TextInputEditText>(R.id.player_name_input)!!
        val campo = dialogo.findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.player_name_layout)!!
        val salva = dialogo.getButton(android.content.DialogInterface.BUTTON_POSITIVE)

        salva.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(dialogo.isShowing)
        assertEquals("un nome vuoto lo dice sotto il campo", giocatori.getString(R.string.player_name_empty), campo.error)

        nome.setText("a".repeat(31))
        salva.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(dialogo.isShowing)
        assertEquals("Il nome è troppo lungo: al massimo 30 caratteri.", campo.error)

        nome.setText("  Carla   Verdi ")
        salva.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(dialogo.isShowing)
        attendi("Carla non e' stata salvata") {
            runBlocking { db.playerDao().getAllPlayers().first() }.any { it.player.playerName == "Carla Verdi" }
        }
    }

    /** Rosso se la scelta torna indietro da un ascoltatore: dopo una rotazione il dialogo dei ruoli non la diceva a nessuno. */
    @Test
    fun `i ruoli scelti arrivano al nuovo giocatore anche se il telefono ruota a dialogo aperto`() {
        sport(SportRegistry.FOOTBALL)
        val controller = Robolectric.buildActivity(PlayersManagementActivity::class.java).setup()
        CreatePlayerDialogFragment().show(controller.get().supportFragmentManager, "CreatePlayerDialog")
        shadowOf(Looper.getMainLooper()).idle()
        RoleSelectionDialogFragment.newInstance(listOf(1)).show(controller.get().supportFragmentManager, "RoleSelectionDialog")
        shadowOf(Looper.getMainLooper()).idle()

        controller.recreate()

        val pagina = controller.get().supportFragmentManager

        fun dialogo(tag: String) =
            (pagina.findFragmentByTag(tag) as androidx.fragment.app.DialogFragment).dialog as androidx.appcompat.app.AlertDialog
        val ruoli = dialogo("RoleSelectionDialog").findViewById<RecyclerView>(R.id.roles_recycler_view)!!
        attendi("i ruoli non sono arrivati") { ruoli.adapter!!.itemCount > 0 }
        dialogo("RoleSelectionDialog").getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()

        val scelti = dialogo("CreatePlayerDialog").findViewById<TextView>(R.id.selected_roles_textview)!!
        attendi("il ruolo scelto non e' arrivato: ${scelti.text}") { scelti.text.toString() == "Portiere" }
    }

    /** Rosso se eliminare torna possibile solo scorrendo la riga, che con TalkBack non si puo' fare (WCAG 2.5.1). */
    @Test
    fun `la riga ha l'azione Elimina per TalkBack, una sola e del giocatore che mostra`() {
        sport(SportRegistry.FOOTBALL)
        val eliminati = mutableListOf<String>()
        val adapter = PlayersManagementAdapter(onPlayerClick = {}, onElimina = { eliminati += it.player.playerName })
        val righe = listOf("Anna", "Bruno").mapIndexed { i, nome -> PlayerWithRoles(Player(i + 1, nome, 0, 0), emptyList()) }
        adapter.submitList(righe)
        shadowOf(Looper.getMainLooper()).idle()
        val tema = android.view.ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_ScoreboardEssential)
        val riga = adapter.onCreateViewHolder(android.widget.FrameLayout(tema), 0)
        adapter.onBindViewHolder(riga, 0)
        // La stessa vista mostra un altro giocatore: l'azione di prima non deve restare.
        adapter.onBindViewHolder(riga, 1)

        val nodo = riga.itemView.createAccessibilityNodeInfo()
        val azioni = nodo.actionList.filter { it.label == "Elimina" }
        assertEquals(1, azioni.size)
        riga.itemView.performAccessibilityAction(azioni.single().id, null)
        assertEquals(listOf("Bruno"), eliminati)
    }

    /** Rosso se dopo la rotazione l'elenco e' filtrato ma la spunta sta su «Tutti». */
    @Test
    fun `dopo una rotazione il filtro per ruolo tiene la sua spunta`() {
        sport(SportRegistry.FOOTBALL)
        val controller = Robolectric.buildActivity(PlayersManagementActivity::class.java).setup()

        fun chip() = controller.get().findViewById<com.google.android.material.chip.ChipGroup>(R.id.roles_filter_chip_group)

        fun spuntati() =
            (0 until chip().childCount)
                .map { chip().getChildAt(it) as com.google.android.material.chip.Chip }
                .filter { it.isChecked }
                .map { it.text.toString() }
        attendi("i filtri non sono arrivati") { chip().childCount == 2 }
        chip().getChildAt(1).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("Portiere"), spuntati())

        controller.recreate()

        attendi("i filtri non sono tornati") { chip().childCount == 2 }
        assertEquals(listOf("Portiere"), spuntati())
        val lista = controller.get().findViewById<RecyclerView>(R.id.players_recyclerview)
        attendi("l'elenco non e' filtrato") { valori(lista).size == 1 }
    }
}
