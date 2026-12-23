package it.vantaggi.scoreboardessential

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import it.vantaggi.scoreboardessential.core.TeamInk
import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.database.Role
import it.vantaggi.scoreboardessential.domain.model.PlayerStatsDTO
import it.vantaggi.scoreboardessential.ui.statistics.StatisticsAdapter
import it.vantaggi.scoreboardessential.utils.setRoles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Il contorno, schermate: statistiche, gestione giocatori e report PDF. Una squadra #1A237E (e
 * ogni altro colore) deve restare leggibile dove il colore e' calcolato: le prove sono sui
 * rapporti WCAG fra l'inchiostro scritto e il riempimento, non su colori fissi.
 */
@RunWith(AndroidJUnit4::class)
class GiocatoriEStatisticheDelContornoTest {
    private val base: Context get() = ApplicationProvider.getApplicationContext()
    private val tema: Context get() = ContextThemeWrapper(base, R.style.Theme_ScoreboardEssential)

    private val bluNotte = 0xFF1A237E.toInt()
    private val giallo = 0xFFFFD600.toInt()

    /** AA per il testo normale: almeno 4,5:1. */
    private fun leggibile(
        cosa: String,
        inchiostro: Int,
        sfondo: Int,
    ) {
        val rapporto = TeamInk.contrast(inchiostro, sfondo)
        assertTrue("$cosa a %.2f:1".format(rapporto), rapporto >= 4.5)
    }

    private fun giocatore(nome: String) = PlayerWithRoles(Player(playerName = nome, appearances = 3, goals = 2), emptyList())

    // Il primo si riconosce dal posto e dal numero, non da un colore: la riga e' come le altre.
    @Test
    fun `il primo della classifica e' una riga come le altre, coi gol grandi`() {
        val vista = LayoutInflater.from(tema).inflate(R.layout.item_player_stat, FrameLayout(tema), false)
        val riga = StatisticsAdapter.ViewHolder(vista)
        riga.bind(PlayerStatsDTO(playerId = 1, playerName = "Mario", goals = 12, appearances = 15, winRate = 0.6f), 0)

        val inchiostro = base.getColor(R.color.text_primary)
        assertEquals(inchiostro, vista.findViewById<TextView>(R.id.text_goals).currentTextColor)
        val fondoDelGruppo = base.getColor(R.color.background_surface)
        leggibile("gol del primo", inchiostro, fondoDelGruppo)
        leggibile("nome", vista.findViewById<TextView>(R.id.text_player_name).currentTextColor, fondoDelGruppo)
        assertEquals("12", vista.findViewById<TextView>(R.id.text_goals).text.toString())
    }

    @Test
    fun `fuori dal primo posto i gol sono in testo primario`() {
        val vista = LayoutInflater.from(tema).inflate(R.layout.item_player_stat, FrameLayout(tema), false)
        StatisticsAdapter.ViewHolder(vista).bind(PlayerStatsDTO(2, "Luca", 4, 10, 0.5f), 1)

        assertEquals(base.getColor(R.color.text_primary), vista.findViewById<TextView>(R.id.text_goals).currentTextColor)
    }

    // Rango e presenze non sono a vista: TalkBack le sente nella descrizione della riga.
    @Test
    fun `la riga della classifica dice rango nome gol e presenze a TalkBack`() {
        val vista = LayoutInflater.from(tema).inflate(R.layout.item_player_stat, FrameLayout(tema), false)
        StatisticsAdapter.ViewHolder(vista).bind(PlayerStatsDTO(2, "Luca", 4, 10, 0.5f), 1)

        assertEquals("2. Luca, 4 goals, 10 appearances", vista.contentDescription.toString())
    }

    // Una riga dei giocatori e' il nome, il valore che conta e, nel calcio, i ruoli: niente avatar
    // colorato. Le partite sono il numero grande in testa, i gol stanno sotto il nome.
    @Test
    fun `la riga dei giocatori ha nome, partite e gol e ruoli nel calcio`() {
        val vista = LayoutInflater.from(tema).inflate(R.layout.item_player_management, FrameLayout(tema), false)
        PlayersManagementAdapter.PlayerViewHolder(vista, {}).bind(
            PlayerWithRoles(Player(playerName = "Mario Rossi", appearances = 3, goals = 2), listOf(Role(1, "Portiere", "PORTA"))),
            contaIGol = true,
        )

        assertEquals("Mario Rossi", vista.findViewById<TextView>(R.id.player_name).text.toString())
        assertEquals("3", vista.findViewById<TextView>(R.id.player_matches).text.toString())
        assertEquals("3 matches", vista.findViewById<TextView>(R.id.player_matches).contentDescription.toString())
        assertEquals("2 goals", vista.findViewById<TextView>(R.id.player_value).text.toString())
        val ruoli = vista.findViewById<ChipGroup>(R.id.player_roles_group)
        assertEquals(1, ruoli.childCount)
        assertEquals("GK", (ruoli.getChildAt(0) as Chip).text.toString())
        assertEquals("Goalkeeper", ruoli.getChildAt(0).contentDescription.toString())
        assertEquals(0, vista.resources.getIdentifier("player_avatar", "id", base.packageName))
    }

    // Nel padel i ruoli da calcio e i gol non vogliono dire niente: la riga e' il nome e le partite.
    @Test
    fun `fuori dal calcio la riga e' il nome e le partite`() {
        val vista = LayoutInflater.from(tema).inflate(R.layout.item_player_management, FrameLayout(tema), false)
        PlayersManagementAdapter.PlayerViewHolder(vista, {}).bind(
            PlayerWithRoles(Player(playerName = "Mario Rossi", appearances = 1, goals = 2), listOf(Role(1, "Portiere", "PORTA"))),
            contaIGol = false,
        )

        assertEquals("1 match", vista.findViewById<TextView>(R.id.player_matches).contentDescription.toString())
        assertEquals(View.GONE, vista.findViewById<View>(R.id.player_value).visibility)
        val ruoli = vista.findViewById<ChipGroup>(R.id.player_roles_group)
        assertEquals(0, ruoli.childCount)
        assertEquals(View.GONE, ruoli.visibility)
    }

    // Un giocatore senza ruoli e' il nome e basta: niente chip "N/A".
    @Test
    fun `senza ruoli non c'e' nessun chip`() {
        val gruppo = ChipGroup(tema)
        gruppo.setRoles(emptyList())
        assertEquals(0, gruppo.childCount)
    }

    // I chip dei ruoli: solo bordo e testo, lo stesso per ogni categoria. Prima rosa, ciano, giallo e verde.
    @Test
    fun `i chip dei ruoli sono neutri e si leggono su ogni categoria`() {
        val gruppo = ChipGroup(tema)
        gruppo.setRoles(
            listOf(
                Role(1, "Centravanti", "ATTACCO"),
                Role(2, "Mediano", "CENTROCAMPO"),
                Role(3, "Libero", "DIFESA"),
                Role(4, "Portiere", "PORTA"),
            ),
        )
        assertEquals(4, gruppo.childCount)
        val sfondo = base.getColor(R.color.background_surface)
        val testi = mutableSetOf<Int>()
        for (i in 0 until gruppo.childCount) {
            val chip = gruppo.getChildAt(i) as Chip
            testi.add(chip.currentTextColor)
            leggibile("chip $i", chip.currentTextColor, sfondo)
            assertEquals("il chip non e' dipinto", 0, chip.chipBackgroundColor!!.defaultColor ushr 24)
        }
        assertEquals("tutte le categorie hanno lo stesso colore di testo", 1, testi.size)
    }

    // Aggiungi giocatore e' scritto in chiaro sull'inchiostro: l'unico primario dell'elenco.
    @Test
    fun `la scritta di Aggiungi giocatore passa AA sull'inchiostro`() {
        val schermo = LayoutInflater.from(tema).inflate(R.layout.activity_players_management, FrameLayout(tema), false)
        val fab = schermo.findViewById<ExtendedFloatingActionButton>(R.id.add_player_fab)

        val scritta = fab.currentTextColor
        val fondo = fab.backgroundTintList!!.defaultColor
        leggibile("Aggiungi giocatore", scritta, fondo)
    }
}
