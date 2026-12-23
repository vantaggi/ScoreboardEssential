package it.vantaggi.scoreboardessential

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La prima schermata di chi installa l'app: icona grande e testo al centro, scelta di Cioti (23 dicembre 2026). */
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

    /** Rosso se il blocco torna in alto, o se l'icona torna piccola. */
    @Test
    fun `icona grande e blocco a meta' della pagina`() {
        val vista = pagina(411, 923, 1f, passi[0])
        val icona = vista.findViewById<View>(R.id.onboarding_icon)
        val testo = vista.findViewById<View>(R.id.onboarding_description)

        assertEquals(64 * vista.resources.displayMetrics.density, icona.height.toFloat(), 0.5f)
        val centro = (icona.top + testo.bottom) / 2f / vista.height
        assertTrue("il blocco sta al $centro della pagina", centro in 0.4f..0.55f)
    }

    /** Rosso se a carattere grande il blocco centrato esce dalla pagina: sopra l'icona, sotto il testo. */
    @Test
    fun `a carattere grande e schermo piccolo resta tutto dentro`() {
        for ((larghezza, altezza) in listOf(360 to 640, 320 to 568)) {
            passi.forEach { passo ->
                val vista = pagina(larghezza, altezza, 2f, passo)
                val icona = vista.findViewById<View>(R.id.onboarding_icon)
                val testo = vista.findViewById<View>(R.id.onboarding_description)
                assertTrue(
                    "a ${larghezza}dp: icona ${icona.top}, testo ${testo.bottom} su ${vista.height}",
                    icona.top >= 0 && testo.bottom <= vista.height,
                )
            }
        }
    }
}
