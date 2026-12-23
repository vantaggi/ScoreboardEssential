package it.vantaggi.scoreboardessential.ui.statistics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rosso se una classifica di soli zeri si mostra invece dello stato vuoto (passo 6). */
class ClassificaTest {
    @Test
    fun `una classifica di soli zeri e' vuota`() {
        assertTrue(Classifica.eVuota(listOf(0, 0, 0)))
        assertTrue(Classifica.eVuota(emptyList()))
        assertFalse(Classifica.eVuota(listOf(0, 1)))
    }
}
