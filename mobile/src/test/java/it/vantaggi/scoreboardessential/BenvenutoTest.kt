package it.vantaggi.scoreboardessential

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.ui.elencaGliSport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La prima schermata di chi installa l'app: due fogli appesi, il titolo e una frase. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "it-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BenvenutoTest {
    private val passi =
        listOf(
            R.string.onboarding_score_title to R.string.onboarding_score_description,
            R.string.onboarding_timers_title to R.string.onboarding_timers_description,
            R.string.onboarding_wear_title to R.string.onboarding_wear_description,
        )

    private fun pagina(
        larghezza: Int,
        altezza: Int,
        scala: Float,
        passo: Pair<Int, Int>,
    ): View {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val configurazione = Configuration(app.resources.configuration).apply { fontScale = scala }
        val contesto = ContextThemeWrapper(app.createConfigurationContext(configurazione), R.style.Theme_ScoreboardEssential)
        val vista = LayoutInflater.from(contesto).inflate(R.layout.fragment_onboarding_step, null)
        vista.findViewById<TextView>(R.id.onboarding_title).setText(passo.first)
        vista.findViewById<TextView>(R.id.onboarding_description).setText(passo.second)
        val densita = vista.resources.displayMetrics.density
        // La pagina occupa l'85% dello schermo: sotto stanno Salta e Avanti.
        val w = (larghezza * densita).toInt()
        val h = (altezza * densita * 0.85f).toInt()
        vista.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        vista.layout(0, 0, w, h)
        return vista
    }

    /** Rosso se i fogli si rimpiccioliscono anche quando c'e' posto, o se il testo non parte sotto di loro. */
    @Test
    fun `i fogli prendono meta' della pagina e il testo sta sotto`() {
        val vista = pagina(411, 923, 1f, passi[0])
        val fogli = vista.findViewById<View>(R.id.onboarding_fogli)
        val titolo = vista.findViewById<View>(R.id.onboarding_title)

        assertTrue("fogli alti ${fogli.height} su ${vista.height}", fogli.height >= vista.height * 0.45f)
        assertEquals(vista.width, fogli.width)
        assertTrue(titolo.top >= fogli.bottom)
    }

    /**
     * Rosso se a carattere grande la pagina non ci sta e non scorre: i fogli scendono fino al minimo e, se non basta,
     * il testo si raggiunge scorrendo.
     */
    @Test
    fun `a carattere grande e schermo piccolo il testo si raggiunge tutto`() {
        for ((larghezza, altezza) in listOf(360 to 640, 320 to 568)) {
            passi.forEach { passo ->
                val vista = pagina(larghezza, altezza, 2f, passo) as ViewGroup
                val testo = vista.findViewById<View>(R.id.onboarding_description)
                val contenuto = vista.getChildAt(0)
                assertTrue(testo.bottom <= contenuto.height)
                if (contenuto.height > vista.height) assertTrue("non scorre", vista.canScrollVertically(1))
            }
        }
    }

    /** Rosso se la domanda dello sport a carattere grande si taglia invece di scorrere. */
    @Test
    fun `la scelta dello sport si raggiunge tutta a 320dp e carattere doppio`() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val configurazione = Configuration(app.resources.configuration).apply { fontScale = 2f }
        val contesto = ContextThemeWrapper(app.createConfigurationContext(configurazione), R.style.Theme_ScoreboardEssential)
        val vista = LayoutInflater.from(contesto).inflate(R.layout.fragment_scelta_sport, null) as ViewGroup
        val elenco = vista.findViewById<LinearLayout>(R.id.scelta_sport_elenco)
        elenco.elencaGliSport(SportRegistry.selectable().map { it.id }, null, { null }, { null }) {}
        val densita = vista.resources.displayMetrics.density
        vista.measure(
            View.MeasureSpec.makeMeasureSpec((320 * densita).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((480 * densita).toInt(), View.MeasureSpec.EXACTLY),
        )
        vista.layout(0, 0, vista.measuredWidth, vista.measuredHeight)
        val padel = elenco.findViewWithTag<View>(SportRegistry.PADEL)
        assertTrue("non scorre", vista.canScrollVertically(1))
        assertTrue(elenco.getChildAt(elenco.childCount - 1).bottom <= elenco.height)
        assertTrue(
            "si gioca il killer point, non il punto secco",
            padel.findViewById<TextView>(R.id.scelta_descrizione).text.contains("un vantaggio, poi punto secco"),
        )
    }
}
