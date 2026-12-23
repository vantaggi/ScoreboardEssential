package it.vantaggi.scoreboardessential

import android.app.Application
import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import it.vantaggi.scoreboardessential.cartelli.Cartelli
import it.vantaggi.scoreboardessential.core.TeamInk
import it.vantaggi.scoreboardessential.repository.ColorRepository
import it.vantaggi.scoreboardessential.repository.MatchSettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Passo G-6: la schermata di gioco e il foglio PARTITA sui ruoli della UI Constitution. I colori
 * predefiniti delle squadre (arancio e celeste), il pallino del servizio e il divieto di maiuscolo forzato e di colori Street nei layout di gioco e foglio.
 * Ogni controllo che potrebbe passare per caso ha la sua falsificazione.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w411dp-h923dp-xxhdpi")
class GiocoG6Test {
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun contesto(): Context = ContextThemeWrapper(app, R.style.Theme_ScoreboardEssential)

    // --- Colori predefiniti delle squadre ---

    @Test
    fun `i predefiniti delle squadre sono arancio e celeste`() {
        val colori = ColorRepository(app)
        assertEquals(0xFFFF8A1F.toInt(), colori.getTeam1DefaultColor())
        assertEquals(0xFF86CDF2.toInt(), colori.getTeam2DefaultColor())
        // Falsificazione: non sono piu' il giallo e il verde di prima.
        assertNotEquals(0xFFFFD600.toInt(), colori.getTeam1DefaultColor())
        assertNotEquals(0xFF76FF03.toInt(), colori.getTeam2DefaultColor())
    }

    @Test
    fun `chi non ha mai scelto un colore passa ai nuovi, chi l'ha scelto tiene la sua scelta anche se era il vecchio predefinito`() {
        app
            .getSharedPreferences("match_settings_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        val deposito = MatchSettingsRepository(app, ColorRepository(app))
        runBlocking {
            assertEquals("senza scelta: arancio", 0xFFFF8A1F.toInt(), deposito.getTeam1Color())
            assertEquals("senza scelta: celeste", 0xFF86CDF2.toInt(), deposito.getTeam2Color())
            // Il vecchio giallo scelto di proposito resta giallo: il predefinito non viene mai scritto, la scelta si'.
            deposito.setTeam1Color(0xFFFFD600.toInt())
            assertEquals(0xFFFFD600.toInt(), deposito.getTeam1Color())
            assertEquals("il lato 2 non scelto segue il predefinito", 0xFF86CDF2.toInt(), deposito.getTeam2Color())
        }
        app
            .getSharedPreferences("match_settings_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `la zona del lato 1 parte arancio con l'inchiostro nero e quella del lato 2 celeste`() {
        val radice = LayoutInflater.from(contesto()).inflate(R.layout.content_scoreboard_live, null)
        val zona1 = radice.findViewById<com.google.android.material.card.MaterialCardView>(R.id.team1_add_button_card)
        val zona2 = radice.findViewById<com.google.android.material.card.MaterialCardView>(R.id.team2_add_button_card)
        assertEquals(0xFFFF8A1F.toInt(), zona1.cardBackgroundColor.defaultColor)
        assertEquals(0xFF86CDF2.toInt(), zona2.cardBackgroundColor.defaultColor)
        assertEquals(TeamInk.NERO, TeamInk.on(zona1.cardBackgroundColor.defaultColor))
        assertTrue(TeamInk.contrast(TeamInk.NERO, zona1.cardBackgroundColor.defaultColor) >= 4.5)
    }

    // --- Il pallino del servizio ---

    @Test
    fun `il pallino del servizio ha l'inchiostro della testata ed e' largo 12dp`() {
        val radice = LayoutInflater.from(contesto()).inflate(R.layout.content_scoreboard_live, null)
        val foglio = radice.findViewById<View>(R.id.team1_foglio)
        val cartelli = Cartelli(foglio.context)
        val arancio = 0xFFFF8A1F.toInt()
        dipingiIlFoglio(cartelli, foglio, 1, arancio, perso = false)
        val pallino = radice.findViewById<View>(R.id.team1_serve_dot)
        assertEquals(cartelli.inchiostroDellaTestata(arancio, 1), pallino.backgroundTintList!!.defaultColor)
        assertEquals(12f, pallino.layoutParams.width / contesto().resources.displayMetrics.density, 0.5f)
    }

    @Test
    fun `i numeri del gioco sono una regione live polite`() {
        val radice = LayoutInflater.from(contesto()).inflate(R.layout.content_scoreboard_live, null)
        for (id in listOf(R.id.team1_score_textview, R.id.team2_score_textview)) {
            assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, radice.findViewById<View>(id).accessibilityLiveRegion)
        }
    }

    // --- Niente maiuscolo forzato, niente colori Street, niente alias Street ---

    private val layoutDiGioco =
        listOf(
            "content_scoreboard_live",
            "content_scoreboard_details",
            "activity_main",
            "team_player_item",
            "match_event_item",
            "match_game_item",
        )

    private fun sorgente(nome: String) = File("src/main/res/layout/$nome.xml").readText()

    private val colorStreet =
        Regex(
            "@color/(concrete_gray|stencil_white|sidewalk_gray|graffiti_[a-z_]+|asphalt_[a-z]+|outline_gray|neon_cyan|team_spray_yellow|team_electric_green|error_red|error_text)",
        )

    private fun difetti(xml: String): List<String> {
        val trovati = mutableListOf<String>()
        if (xml.contains("textAllCaps=\"true\"")) trovati += "textAllCaps"
        if (xml.contains("textCapCharacters")) trovati += "textCapCharacters"
        colorStreet.findAll(xml).forEach { trovati += it.value }
        if (xml.contains("Street\"") || xml.contains(".Street")) trovati += "alias Street"
        if (xml.contains("selectableItemBackground")) trovati += "ripple di sistema"
        return trovati
    }

    @Test
    fun `i layout di gioco e del foglio non hanno maiuscolo forzato ne' colori Street ne' alias Street`() {
        for (nome in layoutDiGioco) {
            assertEquals("$nome: ${difetti(sorgente(nome))}", emptyList<String>(), difetti(sorgente(nome)))
        }
    }

    @Test
    fun `il controllo trova ogni difetto in un esempio sbagliato`() {
        assertTrue(difetti("""<TextView android:textAllCaps="true" />""").isNotEmpty())
        assertTrue(difetti("""<View android:background="@color/stencil_white" />""").isNotEmpty())
        assertTrue(difetti("""<View android:background="@color/error_red" />""").isNotEmpty())
        assertTrue(difetti("""<Button style="@style/Widget.App.Button.Street" />""").isNotEmpty())
        assertTrue(difetti("""<View android:foreground="?attr/selectableItemBackground" />""").isNotEmpty())
    }

    @Test
    fun `gli stili di testo del gioco non sono in maiuscolo e usano Inter nei tre pesi`() {
        val temi = File("src/main/res/values/themes.xml").readText()
        val blocco = temi.substring(temi.indexOf("TextAppearance.App.Game.Score"), temi.indexOf("TextAppearance.App.Button"))
        assertFalse("un testo di gioco e' in maiuscolo", blocco.contains("textAllCaps\">true"))
        assertFalse("il condensato e' uscito dal gioco", blocco.contains("sans-serif-condensed"))
        assertFalse("il grassetto di sistema e' uscito dal gioco", blocco.contains("textStyle"))
        val pesi = Regex("textFontWeight\">(\\d+)").findAll(blocco).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("400", "500", "600"), pesi)
    }

    @Test
    fun `gli alias Street dei bottoni e delle forme non esistono piu'`() {
        for (nome in listOf("themes.xml", "styles.xml")) {
            val testo = File("src/main/res/values/$nome").readText()
            assertFalse(
                "$nome ha ancora Widget.App.Button...Street",
                Regex("""Widget\.App\.Button\.[A-Za-z.]*Street""").containsMatchIn(testo),
            )
            assertFalse(
                "$nome ha ancora ShapeAppearance.App.StreetButton o StreetBadge",
                Regex("""ShapeAppearance\.App\.Street(Button|Badge)""").containsMatchIn(testo),
            )
        }
    }

    @Test
    fun `le etichette del foglio e i nomi delle squadre non sono in maiuscolo`() {
        val c = contesto()
        listOf(
            R.string.label_match_history,
            R.string.label_end_match,
            R.string.label_team_rosters,
            R.string.label_match_log,
            R.string.label_formations,
            R.string.label_match_sheet,
            R.string.label_close_sheet,
            R.string.label_statistics,
            R.string.label_players,
            R.string.label_settings,
            R.string.label_reset_match_time,
        ).forEach { id ->
            val testo = c.getString(id)
            assertNotEquals("${c.resources.getResourceEntryName(id)} e' tutto maiuscolo: $testo", testo, testo.uppercase())
        }
        val radice = LayoutInflater.from(c).inflate(R.layout.content_scoreboard_live, null)
        val nome = radice.findViewById<TextView>(R.id.team1_name_textview)
        mostraNomeSquadra(radice.findViewById(R.id.team1_name_container), nome, "Lupi Rossi")
        assertEquals("Lupi Rossi", nome.text.toString())
        assertFalse(nome.transformationMethod != null && nome.isAllCaps)
    }

    @Test
    fun `la pressione delle zone e' lo StateListAnimator condiviso e non una scala a mano`() {
        val radice = LayoutInflater.from(contesto()).inflate(R.layout.content_scoreboard_live, null)
        for (id in listOf(R.id.team1_add_button_card, R.id.team2_add_button_card)) {
            assertTrue("la zona non ha la pressione condivisa", radice.findViewById<View>(id).stateListAnimator != null)
        }
        val sorgenteKotlin = File("src/main/java/it/vantaggi/scoreboardessential/MainActivity.kt").readText()
        assertFalse(sorgenteKotlin.contains("animateZoneTap"))
        assertFalse(sorgenteKotlin.contains("animateScoreNumber"))
    }
}
