package it.vantaggi.scoreboardessential.wear

import android.content.Intent
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La selezione dello sport sul polso (passo 10): titolo a 14sp su una riga, voci a 15sp in righe da
 * almeno 52dp (le righe del menu a tutta larghezza, dalla revisione del 27 ottobre 2026), la spunta
 * e "in uso" in text-primary, il focus alla colonna per la corona.
 */
@RunWith(RobolectricTestRunner::class)
class SelezioneSportTest {
    private fun apri(): SportSelectionActivity {
        val intent =
            Intent(org.robolectric.RuntimeEnvironment.getApplication(), SportSelectionActivity::class.java).apply {
                putStringArrayListExtra(SportSelectionActivity.EXTRA_IDS, arrayListOf("football", "padel", "tennis"))
                putStringArrayListExtra(SportSelectionActivity.EXTRA_LABELS, arrayListOf("Calcio", "Padel", "Tennis"))
                putExtra(SportSelectionActivity.EXTRA_CURRENT, "Padel")
            }
        return Robolectric.buildActivity(SportSelectionActivity::class.java, intent).setup().get()
    }

    private fun sp(
        attivita: SportSelectionActivity,
        valore: Float,
    ): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, valore, attivita.resources.displayMetrics)

    private fun dp(
        attivita: SportSelectionActivity,
        valore: Float,
    ): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, valore, attivita.resources.displayMetrics)

    /** La riga numero [posizione] della colonna delle scelte. */
    private fun riga(
        attivita: SportSelectionActivity,
        posizione: Int,
    ): MaterialCardView = attivita.findViewById<LinearLayout>(R.id.sport_voci).getChildAt(posizione) as MaterialCardView

    @Test
    fun `il titolo e' a 14sp su una riga`() {
        val attivita = apri()
        val titolo = attivita.findViewById<TextView>(R.id.sport_title)

        assertEquals(sp(attivita, 14f), titolo.textSize, 0.01f)
        assertEquals(1, titolo.lineCount)
    }

    @Test
    fun `le voci sono a 15sp in righe da almeno 52dp`() {
        val attivita = apri()

        (0 until 3).forEach { posizione ->
            val card = riga(attivita, posizione)
            assertEquals(sp(attivita, 15f), card.findViewById<TextView>(R.id.sport_name).textSize, 0.01f)
            val contenuto = card.getChildAt(0) as LinearLayout
            assertTrue("riga ${contenuto.minimumHeight}px", contenuto.minimumHeight >= dp(attivita, 52f))
        }
        assertEquals("Calcio", riga(attivita, 0).findViewById<TextView>(R.id.sport_name).text.toString())
    }

    @Test
    fun `la riga dello sport in uso e' piena d'inchiostro con la spunta, le altre niente`() {
        val attivita = apri()

        val inUso = riga(attivita, 1).findViewById<TextView>(R.id.sport_current)
        assertEquals(View.VISIBLE, inUso.visibility)
        assertEquals(attivita.getString(R.string.wear_sport_current), inUso.text.toString())
        // La spunta e' un'icona (Material Symbols check, 16dp) e non un carattere nel testo.
        val spunta = inUso.compoundDrawablesRelative[0]
        assertTrue("manca la spunta come icona", spunta != null)
        assertEquals(dp(attivita, 16f).toInt(), spunta.bounds.width())
        assertTrue("il testo non deve portare il carattere della spunta", !inUso.text.contains("✓"))
        assertEquals(ContextCompat.getColor(attivita, R.color.on_accent), inUso.currentTextColor)

        fun fondo(i: Int) = (riga(attivita, i) as MaterialCardView).cardBackgroundColor.defaultColor
        assertEquals(ContextCompat.getColor(attivita, R.color.accent_default), fondo(1))
        listOf(0, 2).forEach { assertEquals(ContextCompat.getColor(attivita, R.color.background_surface), fondo(it)) }

        listOf(0, 2).forEach {
            assertEquals(View.GONE, riga(attivita, it).findViewById<TextView>(R.id.sport_current).visibility)
        }
    }

    @Test
    @Config(qualifiers = "it")
    fun `in italiano le parole sono in uso e la spunta e' l'icona`() {
        val attivita = apri()

        assertEquals("in uso", riga(attivita, 1).findViewById<TextView>(R.id.sport_current).text.toString())
    }

    @Test
    fun `la lista ha il focus, perche' la corona scorre cio' che ha il focus`() {
        val attivita = apri()
        val lista = attivita.findViewById<ScrollView>(R.id.sport_scroll)

        assertTrue("la lista non ha il focus", lista.hasFocus())
    }

    @Test
    fun `il sottotitolo del menu resta secondario e il colore della spunta e' solo della selezione sport`() {
        val menu = Robolectric.buildActivity(MenuActivity::class.java).create().get()
        val sottotitoli = menu.findViewById<LinearLayout>(R.id.menu_voci)

        (0 until sottotitoli.childCount).forEach {
            val sottotitolo = sottotitoli.getChildAt(it).findViewById<TextView>(R.id.sport_current)
            assertTrue(
                "\"${sottotitolo.text}\" ha il colore della spunta nel menu",
                sottotitolo.currentTextColor != ContextCompat.getColor(menu, R.color.text_primary),
            )
        }
    }
}
