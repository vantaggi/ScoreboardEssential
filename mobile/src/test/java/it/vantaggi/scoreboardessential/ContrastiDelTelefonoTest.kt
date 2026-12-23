package it.vantaggi.scoreboardessential

import android.content.Context
import android.view.ContextThemeWrapper
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.color.MaterialColors
import it.vantaggi.scoreboardessential.cartelli.Cartelli
import it.vantaggi.scoreboardessential.cartelli.vesti
import it.vantaggi.scoreboardessential.core.TeamInk
import it.vantaggi.scoreboardessential.ui.TavolozzaDiSquadra
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * I contrasti di L11 che si possono provare senza un emulatore: il tema, i pulsanti colore delle
 * impostazioni e le etichette di squadra di rose e formazioni.
 */
@RunWith(AndroidJUnit4::class)
class ContrastiDelTelefonoTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_ScoreboardEssential)
    }

    private fun attributo(id: Int) = MaterialColors.getColor(context, id, "manca")

    // Il pulsante pieno del tema e' lime (G-0): col testo bianco farebbe 1,3:1, col fondo scuro 14,9:1.
    // Prima il bianco sporco sul rosa faceva 3,17:1 e sul ciano 1,17:1 (icona del FAB giocatori).
    @Test
    fun `sopra primario e secondario del tema il testo passa AA`() {
        // colorPrimary non sta piu' in R.attr di Material 1.13: si prende da appcompat.
        val primario = attributo(androidx.appcompat.R.attr.colorPrimary)
        val suPrimario = attributo(com.google.android.material.R.attr.colorOnPrimary)
        val secondario = attributo(com.google.android.material.R.attr.colorSecondary)
        val suSecondario = attributo(com.google.android.material.R.attr.colorOnSecondary)

        assertTrue("sul primario %.2f".format(TeamInk.contrast(suPrimario, primario)), TeamInk.contrast(suPrimario, primario) >= 4.5)
        assertTrue(
            "sul secondario %.2f".format(TeamInk.contrast(suSecondario, secondario)),
            TeamInk.contrast(suSecondario, secondario) >= 4.5,
        )
    }

    // Le caselle del colore: sul giallo e sul verde predefiniti la scritta era a 1,07 e 1,01.
    @Test
    fun `il cartellino scrive nero sul giallo e bianco sul blu notte`() {
        val cartelli = Cartelli(context)
        val bluNotte = 0xFF1A237E.toInt()
        val colori = TavolozzaDiSquadra.colori.map { context.getColor(it) } + bluNotte

        for (colore in colori) {
            val cartellino = TextView(context).apply { vesti(cartelli, colore, 1, spento = false) }
            assertTrue(TeamInk.contrast(cartellino.currentTextColor, colore) >= 4.5)
        }
        assertEquals(TeamInk.BIANCO, TextView(context).apply { vesti(cartelli, bluNotte, 1, spento = false) }.currentTextColor)
    }
}
