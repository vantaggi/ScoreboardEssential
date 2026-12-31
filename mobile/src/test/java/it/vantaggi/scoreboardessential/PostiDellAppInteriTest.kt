package it.vantaggi.scoreboardessential

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/**
 * Le mattonelle del gruppo App nel foglio Partita. Segnalato il 31 dicembre 2026 da un Pixel 6: «Impostazion-i».
 * Rosso se una parola si spezza a una qualunque combinazione di schermo, testo, grassetto e lingua.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w411dp-h923dp-xxhdpi")
class PostiDellAppInteriTest {
    private val posti = listOf(R.id.players_button, R.id.match_history_button, R.id.statistics_button, R.id.sheet_settings_button)

    @After
    fun tearDown() {
        FunzioniExtra.attive = true
    }

    private fun gonfia(
        larghezza: Int,
        scala: Float,
        lingua: String = "it",
        grassetto: Int = 0,
    ): View {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val configurazione =
            Configuration(app.resources.configuration).apply {
                fontScale = scala
                screenWidthDp = larghezza
                fontWeightAdjustment = grassetto
                setLocale(Locale.forLanguageTag(lingua))
            }
        val contesto = ContextThemeWrapper(app.createConfigurationContext(configurazione), R.style.Theme_ScoreboardEssential)
        val foglio = LayoutInflater.from(contesto).inflate(R.layout.content_scoreboard_details, null)
        mostraLeStatistiche(foglio.findViewById(R.id.app_places_card))
        foglio.measure(
            View.MeasureSpec.makeMeasureSpec((larghezza * foglio.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        foglio.layout(0, 0, foglio.measuredWidth, foglio.measuredHeight)
        return foglio
    }

    private fun spezzate(foglio: View): List<String> =
        posti
            .map { foglio.findViewById<ViewGroup>(it) }
            .filter { it.visibility == View.VISIBLE }
            .map { it.children.filterIsInstance<TextView>().single() }
            .filter { testo ->
                (0 until testo.layout.lineCount - 1).any { !testo.text[testo.layout.getLineEnd(it) - 1].isWhitespace() }
            }.map { it.text.toString() }

    @Test
    fun `nessuna parola si spezza`() {
        val rotte = mutableListOf<String>()
        for (extra in listOf(false, true)) {
            FunzioniExtra.attive = extra
            for (larghezza in listOf(320, 360, 411)) {
                for (scala in listOf(1f, 1.15f, 1.3f, 2f)) {
                    for ((lingua, grassetto) in listOf("it" to 0, "it" to 300, "en" to 0)) {
                        val parole = spezzate(gonfia(larghezza, scala, lingua, grassetto))
                        if (parole.isNotEmpty()) rotte += "extra=$extra ${larghezza}dp x$scala $lingua +$grassetto: $parole"
                    }
                }
            }
        }
        assertEquals("", rotte.joinToString("\n"))
    }

    /** Rosso se la correzione toglie la riga da tre dove le parole ci stanno: a testo normale la riga e' una sola. */
    @Test
    fun `dove ci stanno restano tre su una riga`() {
        FunzioniExtra.attive = false
        for (larghezza in listOf(360, 411)) {
            val foglio = gonfia(larghezza, 1f)
            val riga = foglio.findViewById<View>(R.id.players_button).parent
            assertEquals("a ${larghezza}dp", riga, foglio.findViewById<View>(R.id.sheet_settings_button).parent)
        }
    }
}
