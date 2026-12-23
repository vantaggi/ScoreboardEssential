package it.vantaggi.scoreboardessential.wear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** La barra di squadra al pixel: intera per il lato 1, due tratti uguali col vuoto in mezzo per il lato 2. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BarraDiSquadraTest {
    /** I pixel della riga (o colonna) di mezzo: # se e' colorato, spazio se e' vuoto. */
    private fun disegna(
        largo: Int,
        alto: Int,
        spezzata: Boolean,
    ): String {
        val b = Bitmap.createBitmap(largo, alto, Bitmap.Config.ARGB_8888)
        BarraDiSquadra(Color.RED, spezzata, stacco = 4).apply { setBounds(0, 0, largo, alto) }.draw(Canvas(b))
        val distesa = largo >= alto
        return (0 until maxOf(largo, alto))
            .map { if (distesa) b.getPixel(it, alto / 2) else b.getPixel(largo / 2, it) }
            .joinToString("") { if (it == Color.RED) "#" else " " }
    }

    @Test
    fun `il lato 1 e' un tratto solo`() {
        assertEquals("#".repeat(20), disegna(20, 4, spezzata = false))
    }

    @Test
    fun `il lato 2 sono due tratti uguali, distesa e in piedi`() {
        val attesa = "########    ########"
        assertEquals(attesa, disegna(20, 4, spezzata = true))
        assertEquals(attesa, disegna(4, 20, spezzata = true))
    }

    @Test
    fun `con una misura dispari il pixel in piu' va al vuoto e i tratti restano uguali`() {
        assertEquals("########     ########", disegna(21, 4, spezzata = true))
    }
}
