package it.vantaggi.scoreboardessential.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Il verso del cartello: lo decide quello che e' successo in partita, non solo il numero. */
class VersoDelFoglioTest {
    private fun versi(
        prima: TabelloneInParole,
        dopo: TabelloneInParole,
    ) = versoDelFoglio(1, prima, dopo) to versoDelFoglio(2, prima, dopo)

    private val avanti = VersoDelFoglio.AVANTI
    private val indietro = VersoDelFoglio.INDIETRO
    private val fermo = VersoDelFoglio.FERMO

    @Test
    fun `un punto fa girare avanti il suo lato e basta`() {
        assertEquals(avanti to fermo, versi(TabelloneInParole("0", "15"), TabelloneInParole("15", "15")))
        assertEquals(fermo to avanti, versi(TabelloneInParole("9", "9"), TabelloneInParole("9", "10")))
    }

    @Test
    fun `a fine game i due fogli girano avanti anche se il numero torna a zero`() {
        assertEquals(
            avanti to avanti,
            versi(TabelloneInParole("40", "0", "2-1"), TabelloneInParole("0", "0", "3-1")),
        )
        // Il primo game della partita: i game prima non c'erano.
        assertEquals(avanti to avanti, versi(TabelloneInParole("40", "30"), TabelloneInParole("0", "0", "1-0")))
    }

    @Test
    fun `un game tolto fa girare indietro i due fogli`() {
        assertEquals(
            indietro to indietro,
            versi(TabelloneInParole("0", "0", "6-4 · 1-0"), TabelloneInParole("40", "15", "6-4")),
        )
    }

    @Test
    fun `il vantaggio perso torna indietro e chi sta a 40 resta fermo`() {
        assertEquals(avanti to fermo, versi(TabelloneInParole("40", "40", "1-1"), TabelloneInParole("AV", "40", "1-1")))
        assertEquals(indietro to fermo, versi(TabelloneInParole("AV", "40", "1-1"), TabelloneInParole("40", "40", "1-1")))
    }

    @Test
    fun `lo stesso tabellone e un punteggio che non si legge restano fermi`() {
        val uguale = TabelloneInParole("30", "15", "3-2")
        assertEquals(fermo to fermo, versi(uguale, uguale))
        assertEquals(fermo to fermo, versi(TabelloneInParole("", ""), TabelloneInParole("0", "0")))
    }

    @Test
    fun `la partita nuova gira avanti e il primo punto annullato torna indietro`() {
        assertEquals(avanti to avanti, versi(TabelloneInParole("3", "2"), TabelloneInParole("0", "0")))
        assertEquals(avanti to fermo, versi(TabelloneInParole("30", "0"), TabelloneInParole("0", "0")))
        assertEquals(avanti to avanti, versi(TabelloneInParole("6", "4", "6-4"), TabelloneInParole("0", "0")))
        assertEquals(indietro to fermo, versi(TabelloneInParole("15", "0"), TabelloneInParole("0", "0")))
        assertEquals(fermo to indietro, versi(TabelloneInParole("0", "1"), TabelloneInParole("0", "0")))
    }

    @Test
    fun `il dettaglio di un lato conta i set vinti e i game del set in corso`() {
        assertEquals(DettaglioDelLato(null, 3, emptyList()), dettaglioDelLato("3-2", partitaFinita = false, aPiuSet = false))
        assertEquals(DettaglioDelLato(0, 0, emptyList()), dettaglioDelLato("0-0", partitaFinita = false, aPiuSet = true))
        assertEquals(
            DettaglioDelLato(1, 2, listOf(6, 3)),
            dettaglioDelLato("6-4 \u00B7 3-6 \u00B7 2-1", partitaFinita = false, aPiuSet = true),
        )
        assertEquals(
            DettaglioDelLato(2, null, listOf(6, 3, 7)),
            dettaglioDelLato("6-4 \u00B7 3-6 \u00B7 7-5", partitaFinita = true, aPiuSet = true),
        )
        assertEquals(null, dettaglioDelLato(null, partitaFinita = false, aPiuSet = false))
    }

    @Test
    fun `una partita vera, punto per punto, non gira mai indietro se non sul vantaggio perso`() {
        val regole = SportRegistry.byId(SportRegistry.PADEL)
        val motore = MatchEngine(regole)
        var prima = regole.display(motore.state)
        val casuale = kotlin.random.Random(7)
        repeat(400) {
            motore.apply(ScoringEvent.Point(side = casuale.nextInt(1, 3)))
            val dopo = regole.display(motore.state)
            for (lato in 1..2) {
                val verso =
                    versoDelFoglio(
                        lato,
                        TabelloneInParole(prima.side1Primary, prima.side2Primary, prima.side1Secondary),
                        TabelloneInParole(dopo.side1Primary, dopo.side2Primary, dopo.side1Secondary),
                    )
                if (verso == indietro) {
                    val era = if (lato == 1) prima.side1Primary else prima.side2Primary
                    assertTrue(era, era == "AV" || era == "PV")
                }
            }
            prima = dopo
        }
    }
}
