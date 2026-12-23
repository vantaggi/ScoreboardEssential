package it.vantaggi.scoreboardessential.shared.communication

import org.junit.Assert.assertEquals
import org.junit.Test

class RitardoDelMessaggioTest {
    private val ora = 1_700_000_000_000L
    private val minuto = 60_000L

    @Test
    fun `il cronometro che corre recupera il viaggio, quello fermo no`() {
        assertEquals(22 * minuto, RitardoDelMessaggio.cronometro(20 * minuto, true, ora - 2 * minuto, ora))
        assertEquals(20 * minuto, RitardoDelMessaggio.cronometro(20 * minuto, false, ora - 2 * minuto, ora))
    }

    @Test
    fun `il portiere che corre perde il viaggio e non va sotto zero`() {
        assertEquals(3 * minuto, RitardoDelMessaggio.portiere(5 * minuto, true, ora - 2 * minuto, ora))
        assertEquals(0L, RitardoDelMessaggio.portiere(5 * minuto, true, ora - 6 * minuto, ora))
        assertEquals("fermo resta dov'era", 5 * minuto, RitardoDelMessaggio.portiere(5 * minuto, false, ora - 6 * minuto, ora))
    }

    @Test
    fun `senza ora o con un orologio avanti il ritardo e' zero`() {
        assertEquals(5 * minuto, RitardoDelMessaggio.portiere(5 * minuto, true, 0L, ora))
        assertEquals(5 * minuto, RitardoDelMessaggio.portiere(5 * minuto, true, ora + minuto, ora))
        assertEquals(minuto, RitardoDelMessaggio.cronometro(minuto, true, ora + minuto, ora))
    }

    @Test
    fun `di ieri il cronometro resta com'era e il portiere e' finito`() {
        val ieri = ora - 24 * 60 * minuto
        assertEquals(12 * minuto, RitardoDelMessaggio.cronometro(12 * minuto, true, ieri, ora))
        assertEquals(0L, RitardoDelMessaggio.portiere(5 * minuto, true, ieri, ora))
    }
}
