package it.vantaggi.scoreboardessential

import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.view.ContextThemeWrapper
import androidx.constraintlayout.helper.widget.Flow
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.test.core.app.ApplicationProvider
import it.vantaggi.scoreboardessential.ui.TavolozzaDiSquadra
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Prova a schermo del 28 ottobre 2026 sul telefono, a 360dp e al 200%: il dialogo del colore mostrava due
 * colori su otto e lo Storico perdeva il cestino. Le due strutture restano a pesi o a capo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LayoutAStrettoTest {
    private val contesto =
        ApplicationProvider.getApplicationContext<android.content.Context>().let {
            androidx.appcompat.view.ContextThemeWrapper(it, R.style.Theme_ScoreboardEssential)
        }

    /** Rosso se le otto caselle non stanno in righe da quattro (due col testo grande) di pari larghezza. */
    @Test
    fun `i colori stanno in caselle di pari larghezza, quattro per riga e due col testo grande`() {
        for ((scala, perRiga) in listOf(1f to 4, 2f to 2)) {
            val app = ApplicationProvider.getApplicationContext<android.content.Context>()
            val configurazione = Configuration(app.resources.configuration).apply { fontScale = scala }
            val stretto = ContextThemeWrapper(app.createConfigurationContext(configurazione), R.style.Theme_ScoreboardEssential)
            val tavolozza = TavolozzaDiSquadra(stretto)

            assertEquals(8 / perRiga, tavolozza.childCount)
            TavolozzaDiSquadra.caselle.forEach { id ->
                val casella = tavolozza.findViewById<View>(id)
                assertEquals(perRiga, (casella.parent as ViewGroup).childCount)
                assertEquals(1f, (casella.layoutParams as LinearLayout.LayoutParams).weight, 0f)
            }
        }
    }

    @Test
    fun `i comandi della scheda vanno a capo e il cestino ne fa parte`() {
        val scheda = LayoutInflater.from(contesto).inflate(R.layout.match_item, null)
        val cestino = scheda.findViewById<View>(R.id.delete_match_button)
        val contenitore = cestino.parent as ConstraintLayout

        val flow = (0 until contenitore.childCount).map { contenitore.getChildAt(it) }.filterIsInstance<Flow>().single()
        assertTrue(
            "il cestino non e' tra i comandi che vanno a capo",
            flow.referencedIds.contains(R.id.delete_match_button),
        )
        assertTrue(flow.referencedIds.contains(R.id.export_match_button))
    }
}
