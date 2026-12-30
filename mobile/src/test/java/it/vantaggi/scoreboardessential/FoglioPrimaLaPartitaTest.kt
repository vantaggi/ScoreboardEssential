package it.vantaggi.scoreboardessential

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.button.MaterialButton
import it.vantaggi.scoreboardessential.core.SportRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il foglio PARTITA dopo la revisione dei menu (passo 3a): in fondo prima i comandi di questa
 * partita, con Fine partita unico primario, poi i posti dell'app come mattonelle. Rosso se torna la griglia di sei bottoni uguali (Storico, Statistiche, Giocatori o
 * Impostazioni di nuovo bottoni) o se i posti dell'app risalgono sopra Fine partita.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "it-w411dp-h923dp-xxhdpi")
class FoglioPrimaLaPartitaTest {
    private val app: Context get() = ApplicationProvider.getApplicationContext()

    private val posti =
        listOf(
            R.id.match_history_button to "Storico",
            R.id.statistics_button to "Statistiche",
            R.id.players_button to "Giocatori",
            R.id.sheet_settings_button to "Impostazioni",
        )

    private fun gonfiaIlFoglio(): View {
        val contesto = ContextThemeWrapper(app, R.style.Theme_ScoreboardEssential)
        return LayoutInflater.from(contesto).inflate(R.layout.content_scoreboard_details, null)
    }

    private fun testi(vista: View): List<String> =
        when (vista) {
            is TextView -> listOf(vista.text.toString())
            is ViewGroup -> (0 until vista.childCount).flatMap { testi(vista.getChildAt(it)) }
            else -> emptyList()
        }

    @Test
    fun `i posti dell'app sono mattonelle del gruppo App, non bottoni`() {
        val foglio = gonfiaIlFoglio()
        val gruppo = foglio.findViewById<ViewGroup>(R.id.app_places_card)

        posti.forEach { (id, nome) ->
            val riga = foglio.findViewById<View>(id)
            assertFalse("$nome e' ancora un bottone", riga is MaterialButton)
            assertTrue("$nome non si tocca", riga.isClickable && riga.isFocusable)
            var genitore = riga.parent
            while (genitore != null && genitore !== gruppo) genitore = genitore.parent
            assertTrue("$nome non sta nel gruppo App", genitore === gruppo)
            assertEquals(listOf(nome), testi(riga))
        }
    }

    /** "Esporta partita" c'e' anche nella versione pubblica, solo nel padel; il PDF no. Rosso se torna fra le funzioni extra. */
    @Test
    fun `senza funzioni extra nel padel si condivide il testo o il file, negli altri sport il testo`() {
        FunzioniExtra.attive = false
        try {
            assertEquals(listOf(R.string.share_as_text, R.string.export_match), modiDiCondividere(SportRegistry.PADEL))
            assertEquals(listOf(R.string.share_as_text), modiDiCondividere(SportRegistry.TENNIS))
            assertEquals(listOf(R.string.share_as_text), modiDiCondividere(SportRegistry.FOOTBALL))
        } finally {
            FunzioniExtra.attive = true
        }
        assertEquals(
            listOf(R.string.share_as_text, R.string.share_as_pdf, R.string.export_match),
            modiDiCondividere(SportRegistry.PADEL),
        )
    }

    /** La prima versione di Google Play non ha le Statistiche: sparisce la mattonella e le altre tre stanno su una riga. */
    @Test
    fun `senza funzioni extra la mattonella Statistiche non c'e'`() {
        val foglio = gonfiaIlFoglio()
        FunzioniExtra.attive = false
        try {
            mostraLeStatistiche(foglio.findViewById(R.id.app_places_card))
        } finally {
            FunzioniExtra.attive = true
        }
        assertEquals(View.GONE, foglio.findViewById<View>(R.id.statistics_button).visibility)
        val riga = foglio.findViewById<View>(R.id.players_button).parent as ViewGroup
        assertEquals(
            listOf(R.id.players_button, R.id.match_history_button, R.id.sheet_settings_button),
            (0 until riga.childCount).map { riga.getChildAt(it).id },
        )

        val completo = gonfiaIlFoglio()
        mostraLeStatistiche(completo.findViewById(R.id.app_places_card))
        assertEquals(View.VISIBLE, completo.findViewById<View>(R.id.statistics_button).visibility)
    }

    @Test
    fun `fine partita e' l'unico primario e sta in fondo, dopo i posti dell'app`() {
        val foglio = gonfiaIlFoglio()
        val azioni = foglio.findViewById<ViewGroup>(R.id.scoreboard_details)
        val ordine = (0 until azioni.childCount).map { azioni.getChildAt(it).id }

        val fine = ordine.indexOf(R.id.reset_scores_button)
        val gruppo = ordine.indexOf(R.id.app_places_card)
        assertTrue("Fine partita non e' fra le azioni", fine >= 0)
        assertTrue("i posti dell'app devono stare sopra Fine partita", gruppo in 0 until fine)
        assertEquals("Fine partita e' l'ultima voce", ordine.lastIndex, fine)
        // Il primario e' uno solo fra i bottoni che si vedono: "Vai al tabellone" c'e' solo prima del primo punto.
        val primari = mutableListOf<Int>()
        val pieno = foglio.findViewById<MaterialButton>(R.id.reset_scores_button).backgroundTintList?.defaultColor

        fun cerca(v: View) {
            if (v is MaterialButton && v.visibility == View.VISIBLE && v.backgroundTintList?.defaultColor == pieno) primari += v.id
            if (v is ViewGroup) (0 until v.childCount).forEach { cerca(v.getChildAt(it)) }
        }

        cerca(foglio)
        assertEquals(listOf(R.id.reset_scores_button), primari)
    }
}
