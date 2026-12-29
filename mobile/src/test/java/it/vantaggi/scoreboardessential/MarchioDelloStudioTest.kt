package it.vantaggi.scoreboardessential

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.test.core.app.ApplicationProvider
import it.vantaggi.scoreboardessential.ui.MatchSettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Il marchio "Mad Town Apps" in fondo alle Impostazioni, con le regole del suo kit. Rosso se le lettere prendono
 * il colore sbagliato per il tema, se cambia un colore del kit, se il disegno si deforma o scende sotto i 90dp, o
 * se spariscono il nome per TalkBack e la firma.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarchioDelloStudioTest {
    /** Il disegno a 423 x 355, cioe' un pixel per ogni unita' del kit. */
    private fun disegno(overlay: Int?): Bitmap {
        val tema = ContextThemeWrapper(ApplicationProvider.getApplicationContext<Context>(), R.style.Theme_ScoreboardEssential)
        overlay?.let { tema.theme.applyStyle(it, true) }
        val marchio = AppCompatResources.getDrawable(tema, R.drawable.marchio_mad_town_apps)!!
        return Bitmap.createBitmap(423, 355, Bitmap.Config.ARGB_8888).also {
            marchio.setBounds(0, 0, it.width, it.height)
            marchio.draw(Canvas(it))
        }
    }

    private fun controllaIColori(
        overlay: Int?,
        lettere: String,
    ) {
        val d = disegno(overlay)
        assertEquals("le lettere", Color.parseColor(lettere), d.getPixel(28, 148))
        assertEquals("la O", Color.parseColor("#12A866"), d.getPixel(110, 241))
        assertEquals("il segno nella O", Color.parseColor("#16161D"), d.getPixel(158, 232))
        assertEquals("la fascia", Color.parseColor("#12A866"), d.getPixel(23, 330))
        assertEquals("il fondo resta trasparente", 0, Color.alpha(d.getPixel(380, 20)))
    }

    @Test
    fun `sul chiaro le lettere sono d'inchiostro`() = controllaIColori(R.style.ThemeOverlay_App_Chiaro, "#16161D")

    @Test
    fun `sullo scuro le lettere sono bianche`() = controllaIColori(null, "#FFFFFF")

    @Test
    fun `nell'alto contrasto le lettere sono bianche`() = controllaIColori(R.style.ThemeOverlay_App_AltoContrasto, "#FFFFFF")

    private fun impostazioni(): MatchSettingsActivity = Robolectric.buildActivity(MatchSettingsActivity::class.java).setup().get()

    @Test
    fun `non e' deformato e non scende sotto i 90dp`() {
        val schermata = impostazioni()
        val marchio = schermata.findViewById<ImageView>(R.id.studioMark).drawable
        val larghezzaInDp = marchio.intrinsicWidth / schermata.resources.displayMetrics.density

        assertTrue("$larghezzaInDp dp: il sottotitolo non si legge", larghezzaInDp >= 90f)
        assertEquals(423 / 354.77, marchio.intrinsicWidth.toDouble() / marchio.intrinsicHeight, 0.02)
    }

    private fun controllaLeParole(firma: String) {
        val schermata = impostazioni()
        assertEquals("Mad Town Apps", schermata.findViewById<ImageView>(R.id.studioMark).contentDescription)
        assertEquals(firma, schermata.findViewById<TextView>(R.id.studioSignature).text.toString())
    }

    @Test
    @Config(qualifiers = "it")
    fun `la firma in italiano`() = controllaLeParole("un'app di Cioti")

    @Test
    @Config(qualifiers = "en")
    fun `la firma in inglese`() = controllaLeParole("an app by Cioti")
}
