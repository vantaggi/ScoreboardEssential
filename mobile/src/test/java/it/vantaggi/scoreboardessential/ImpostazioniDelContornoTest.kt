package it.vantaggi.scoreboardessential

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.core.TeamInk
import it.vantaggi.scoreboardessential.ui.MatchSettingsActivity
import it.vantaggi.scoreboardessential.ui.mostraIlFoglio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/**
 * Il contorno, schermate: la riga delle regole e l'anteprima del selettore del colore nelle
 * impostazioni, e il contorno delle etichette di squadra dal colore scuro.
 */
@RunWith(AndroidJUnit4::class)
class ImpostazioniDelContornoTest {
    private val base: Context get() = ApplicationProvider.getApplicationContext()
    private val tema: Context get() = ContextThemeWrapper(base, R.style.Theme_ScoreboardEssential)

    private val bluNotte = 0xFF1A237E.toInt()
    private val giallo = 0xFFFFD600.toInt()

    // Il selettore dello sport non diceva quali regole arbitra il motore: il primo 40–40 era una sorpresa.
    @Test
    @Config(qualifiers = "it")
    fun `in italiano la riga delle regole dice cosa arbitra il motore`() {
        assertEquals("Set unico · punto secco sul 40–40 · tie-break a\u00A07", sportRulesLine(base, SportRegistry.PADEL))
        assertEquals("Al meglio di 3 set · vantaggi · tie-break a\u00A07", sportRulesLine(base, SportRegistry.TENNIS))
        assertEquals("Cronometro · cambio portiere", sportRulesLine(base, SportRegistry.FOOTBALL))
    }

    @Test
    @Config(qualifiers = "en")
    fun `in inglese la riga delle regole e' inglese`() {
        assertEquals("Single set · golden point at 40–40 · tie-break to\u00A07", sportRulesLine(base, SportRegistry.PADEL))
        assertEquals("Best of 3 sets · advantage · tie-break to\u00A07", sportRulesLine(base, SportRegistry.TENNIS))
        assertEquals("Stopwatch · keeper change", sportRulesLine(base, SportRegistry.FOOTBALL))
    }

    // La riga e' composta dal registro: non puo' dire una regola diversa da quella che il motore applica.
    @Test
    @Config(qualifiers = "en")
    fun `la riga segue la configurazione del registro e non un testo per sport`() {
        val padel = SportRegistry.byId(SportRegistry.PADEL).config
        val tennis = SportRegistry.byId(SportRegistry.TENNIS).config
        assertTrue(sportRulesLine(base, SportRegistry.PADEL).contains("tie-break to\u00A0${padel.tieBreakTo}"))
        assertTrue(sportRulesLine(base, SportRegistry.TENNIS).contains("Best of ${tennis.sets} sets"))
    }

    /** Rosso se il foglio in mostra scrive il nome in un inchiostro che sul suo colore non si legge. */
    @Test
    fun `il foglio in mostra scrive il nome con l'inchiostro del colore`() {
        val chiaro = ContextThemeWrapper(base, R.style.Theme_ScoreboardEssential)
        chiaro.theme.applyStyle(R.style.ThemeOverlay_App_Chiaro, true)
        val foglio = LayoutInflater.from(chiaro).inflate(R.layout.view_foglio_squadra, null)
        val nome = foglio.findViewById<TextView>(R.id.foglio_nome)

        foglio.mostraIlFoglio("Rossi", giallo, 1)
        assertEquals("Rossi", nome.text.toString())
        assertEquals(TeamInk.NERO, nome.currentTextColor)

        foglio.mostraIlFoglio("Blu", bluNotte, 2)
        assertEquals(TeamInk.BIANCO, nome.currentTextColor)
        assertTrue(TeamInk.contrast(nome.currentTextColor, bluNotte) >= 4.5)
    }

    /** Rosso se le tre scelte dell'aspetto non dicono a TalkBack quale e' in uso, o se ce n'e' piu' d'una. */
    @Test
    fun `dell'aspetto ne e' in uso uno solo`() {
        val schermata = Robolectric.buildActivity(MatchSettingsActivity::class.java).setup().get()
        val caselle = listOf(R.id.appearance_light, R.id.appearance_dark, R.id.appearance_system)
        val inUso =
            caselle.map {
                val nodo = schermata.findViewById<View>(it).createAccessibilityNodeInfo()
                assertTrue(nodo.isCheckable)
                nodo.isChecked
            }
        assertEquals(listOf(true, false, false), inUso)
    }
}
