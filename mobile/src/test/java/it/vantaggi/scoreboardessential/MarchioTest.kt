package it.vantaggi.scoreboardessential

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.hypot

/**
 * Nome e icona seguono l'id: la versione di Google Play e' "Scoreboard Essential" coi fogli "2 | 1", quella
 * personale "Martedì" con la M. Diventa rosso se una delle due porta il marchio dell'altra.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarchioTest {
    private val c = ApplicationProvider.getApplicationContext<Context>()
    private val marchio = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "marchio") }.first { it.isDirectory }

    @Test
    fun `il nome va con l'id`() {
        val atteso = if (BuildConfig.APPLICATION_ID == "it.vantaggi.tabellone") "Scoreboard Essential" else "Martedì"
        assertEquals(atteso, c.applicationInfo.loadLabel(c.packageManager).toString())
        assertEquals("Scoreboard Essential", nomeIn("pubblica"))
        assertEquals("Martedì", nomeIn("personale"))
    }

    @Test
    fun `le due versioni portano gli stessi file`() {
        fun file(versione: String) =
            File(marchio, "$versione/res")
                .walk()
                .filter { it.isFile }
                .map { it.relativeTo(File(marchio, versione)).path }
                .toSortedSet()
        assertEquals(file("pubblica"), file("personale"))
    }

    @Test
    fun `i lati dell'icona sono i colori di partenza delle squadre`() {
        assertEquals(ContextCompat.getColor(c, R.color.team_side_1), ContextCompat.getColor(c, R.color.icona_lato_1))
        assertEquals(ContextCompat.getColor(c, R.color.team_side_2), ContextCompat.getColor(c, R.color.icona_lato_2))
    }

    @Test
    fun `i colori dell'icona non seguono il tema, che il launcher non ha`() {
        val citati =
            File(marchio, ".")
                .walk()
                .filter { it.extension == "xml" }
                .flatMap {
                    Regex("@color/(\\w+)").findAll(it.readText()).map { m ->
                        m.groupValues[1]
                    }
                }.toSet()
        assertTrue("citati: $citati", citati.isNotEmpty() && citati.all { it.startsWith("icona_") })
    }

    /** Un launcher puo' tagliare tutto cio' che sta oltre 33 dal centro: il segno a un colore deve starci intero. */
    @Test
    fun `il segno a un colore sta nel cerchio sicuro e non e' un blocco pieno`() {
        val lato = 432
        val immagine = Bitmap.createBitmap(lato, lato, Bitmap.Config.ARGB_8888)
        ContextCompat.getDrawable(c, R.drawable.ic_launcher_monochrome_vs)!!.apply {
            setBounds(0, 0, lato, lato)
            draw(Canvas(immagine))
        }
        var piu = 0.0
        var pieni = 0
        for (x in 0 until lato) {
            for (y in 0 until lato) {
                if (immagine.getPixel(x, y) ushr 24 < 128) continue
                pieni++
                piu = maxOf(piu, hypot(x + 0.5 - lato / 2.0, y + 0.5 - lato / 2.0) * 108 / lato)
            }
        }
        assertTrue("arriva a $piu", piu in 20.0..33.0)
        // Fogli e asta senza buchi sarebbero circa 1.800 unita' quadre su 11.664: con le cifre bucate meno.
        val area = pieni * 11664.0 / (lato * lato)
        assertTrue("area $area: la cifra non e' bucata", area in 600.0..1600.0)
    }

    private fun nomeIn(versione: String) =
        Regex("name=\"app_name\"[^>]*>([^<]+)<").find(File(marchio, "$versione/res/values/nome.xml").readText())!!.groupValues[1]
}
