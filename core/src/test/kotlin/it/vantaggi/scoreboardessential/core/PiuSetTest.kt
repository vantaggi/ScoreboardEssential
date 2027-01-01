package it.vantaggi.scoreboardessential.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.time.ZoneId

/** Il padel a piu' set: i formati, il super tie-break al posto del set decisivo e il file che ne esce. */
class PiuSetTest {
    private val serveOrder = listOf(11, 21, 12, 22)
    private val roster =
        listOf(MatchPlayer(11, "Anna", 1), MatchPlayer(12, "Bruno", 1), MatchPlayer(21, "Carla", 2), MatchPlayer(22, "Dario", 2))
    private val origin = ExportOrigin("3f0c1f5e-8f0b-4d0e-9a51-7c2b6a1d9e10", 1_767_300_000_000, ZoneId.of("Europe/Rome"), "1.1.0")

    @Test
    fun `senza scelta ogni sport tiene i suoi set`() {
        assertSame(SportRegistry.byId(SportRegistry.PADEL), SportRegistry.forMatch(SportRegistry.PADEL, setFormat = SetFormat.ONE))
        assertEquals(SetFormat.ONE, SetFormat.di(SportRegistry.byId(SportRegistry.PADEL).config))
        assertEquals(SetFormat.BEST_OF_3, SetFormat.di(SportRegistry.byId(SportRegistry.TENNIS).config))
        SetFormat.entries.forEach {
            assertEquals(it, SetFormat.di(SportRegistry.forMatch(SportRegistry.PADEL, setFormat = it).config))
        }
        assertNull(SetFormat.daNome(""))
        assertNull(SetFormat.daNome("BEST_OF_7"))
        assertSame(FootballRules, SportRegistry.forMatch(SportRegistry.FOOTBALL, setFormat = SetFormat.BEST_OF_5))
    }

    @Test
    fun `sull'uno pari si gioca il super tie-break, a dieci con scarto di due`() {
        val motore = partita(SetFormat.BEST_OF_3_SUPER, set(1) + set(2))
        assertEquals(SUPER_TIE_BREAK, motore.display().periodLabel)
        assertTrue(inizioDelSet(motore.display()))

        motore.punti(alternati(9)) // 9-9
        motore.punti(listOf(1))
        assertFalse("10-9 non basta", motore.display().matchOver)
        motore.punti(listOf(1))

        val stato = motore.state as RacketScore
        assertEquals(1, stato.wonBy)
        assertEquals(2 to 1, stato.headline())
        assertEquals(listOf(11, 9), stato.closedSets.last().score)
        assertEquals("6-0 · 0-6 · 11-9", motore.display().side1Secondary)
        assertEquals("0-6 · 6-0 · 9-11", motore.display().side2Secondary)
    }

    @Test
    fun `il terzo set normale resta un set, e il tie-break di un set non decisivo resta a sette`() {
        val terzo = partita(SetFormat.BEST_OF_3, set(1) + set(2))
        assertEquals("Set 3", terzo.display().periodLabel)

        val primo = partita(SetFormat.BEST_OF_3_SUPER, seiPari + List(7) { 1 })
        val stato = primo.state as RacketScore
        assertEquals(SetLine(listOf(7, 6), listOf(7, 0)), stato.closedSets.single())
        assertEquals("Set 2", primo.display().periodLabel)
    }

    @Test
    fun `il super tie-break lo apre chi aprirebbe il set, e il servizio gira come nel tie-break`() {
        val motore = partita(SetFormat.BEST_OF_3_SUPER, set(1) + set(2)) // 12 game: torna il primo
        val serve = mutableListOf(motore.display().servingPlayerId)
        repeat(5) {
            motore.punti(listOf(1))
            serve.add(motore.display().servingPlayerId)
        }
        assertEquals(listOf(11, 21, 21, 12, 12, 22), serve)
    }

    @Test
    fun `annullare l'ultimo punto riapre il super tie-break`() {
        val motore = partita(SetFormat.BEST_OF_3_SUPER, set(1) + set(2) + List(9) { 2 })
        val prima = motore.state
        motore.punti(listOf(2))
        assertEquals(2, motore.state.wonBy)
        motore.undo()
        assertEquals(prima, motore.state)
    }

    @Test
    fun `un set unico finito continua al meglio di tre come se fosse nato cosi'`() {
        val registro = partita(SetFormat.ONE, set(1)).log
        val continuata = motore(SetFormat.BEST_OF_3).also { it.restoreLog(registro) }
        assertNull(continuata.state.wonBy)
        assertEquals("Set 2", continuata.display().periodLabel)
        continuata.punti(set(1))
        assertEquals(2 to 0, continuata.state.headline())
    }

    @Test
    fun `statistiche, righe e riassunto contano il super tie-break come un game e lo dicono a punti`() {
        val motore = partita(SetFormat.BEST_OF_3_SUPER, set(1) + set(2) + alternati(8) + listOf(1, 1))
        val stats = MatchStats.of(motore)!!
        assertEquals(listOf(7, 6), stats.gamesWon)
        assertEquals(SetStat(2, listOf(10, 8), null, 1, superTieBreak = true), stats.sets.last())
        assertTrue(KeyMoment.TieBreakWon(2, 1, listOf(10, 8), superTieBreak = true) in stats.moments)
        val riga = MatchNarrative.of(motore)!!.games.last()
        assertEquals(GameOutcome.SUPER_TIE_BREAK, riga.outcome)
        assertEquals(listOf(10, 8), riga.gamesAfter)
        assertEquals(SetSummary(listOf(10, 8)), MatchSummarizer.summarize(motore, roster).sets.last())
        assertEquals(Risultato(7, 6), Risultato.da(motore.state))

        val interrotta = partita(SetFormat.BEST_OF_3_SUPER, set(1) + set(2) + alternati(3))
        assertNull(MatchSummarizer.summarize(interrotta, roster).currentSet)
    }

    @Test
    fun `una partita interrotta vale i set chiusi, e il file si ferma li'`() {
        val motore = partita(SetFormat.BEST_OF_3, set(1) + gioco(2) + listOf(1, 1))
        val file = pronto(MatchExporter.build(motore, roster, origin))
        assertEquals(1, file.scoreTeam1)
        assertEquals(0, file.scoreTeam2)
        assertNull(file.winnerTeam)
        assertEquals(set(1).size, file.timeline.size)
        // La diretta racconta anche il set in corso.
        assertEquals(motore.log.size, pronto(MatchExporter.buildPartial(motore, roster, origin)).timeline.size)
        // Senza set chiusi, e a set unico, non si taglia niente.
        val unico = partita(SetFormat.ONE, gioco(2))
        assertEquals(4, pronto(MatchExporter.build(unico, roster, origin)).timeline.size)
        val primo = partita(SetFormat.BEST_OF_3, gioco(2))
        assertEquals(4, pronto(MatchExporter.build(primo, roster, origin)).timeline.size)
    }

    /**
     * Il file condiviso con la dashboard, che lo rigioca col suo motore (`tests/test_match_log.spec.js`).
     * Se non coincide il test lo riscrive e fallisce, come `export-v2-sample.json`.
     */
    @Test
    fun `il file col super tie-break condiviso con la dashboard`() {
        val sequenza =
            setDa(vinti = 6, persi = 4, vince = 1) + setDa(vinti = 6, persi = 3, vince = 2) + alternati(8) + listOf(1, 1)
        val motore = motore(SetFormat.BEST_OF_3_SUPER)
        sequenza.forEachIndexed { i, lato -> motore.apply(ScoringEvent.Point(lato), i * 21_000L) }
        val export = pronto(MatchExporter.build(motore, roster, origin))
        assertEquals(listOf(listOf(6, 4), listOf(3, 6), listOf(10, 8)), export.setScores)
        val json = MatchExporter.toJson(export)
        assertTrue(json.contains("\"tieBreakTo\":7,\"finalTieBreakTo\":10,"))
        val normale = pronto(MatchExporter.build(partita(SetFormat.BEST_OF_3, set(1)), roster, origin))
        assertFalse(MatchExporter.toJson(normale).contains("finalTieBreakTo"))

        val file = File("src/test/resources/export-v2-super-tie-break.json")
        val committato = if (file.exists()) file.readText(Charsets.UTF_8).trimEnd() else null
        if (committato != json) {
            file.writeText(json + "\n", Charsets.UTF_8)
            fail("export-v2-super-tie-break.json era diverso da quello prodotto ed e' stato riscritto: controllalo e committalo")
        }
    }

    // --- utilita' ---------------------------------------------------------------------------

    private fun motore(formato: SetFormat) = MatchEngine(SportRegistry.forMatch(SportRegistry.PADEL, serveOrder, setFormat = formato))

    private fun partita(
        formato: SetFormat,
        lati: List<Int>,
    ) = motore(formato).also { it.punti(lati) }

    private fun MatchEngine.punti(lati: List<Int>) = lati.forEach { apply(ScoringEvent.Point(it)) }

    private fun MatchEngine.display() = rules.display(state)

    private fun gioco(lato: Int) = List(4) { lato }

    private fun set(lato: Int) = List(24) { lato }

    /** Un set vinto da [vince]: i game persi si alternano ai primi vinti. */
    private fun setDa(
        vinti: Int,
        persi: Int,
        vince: Int,
    ) = (1..persi).flatMap { gioco(vince) + gioco(3 - vince) } + List(vinti - persi) { gioco(vince) }.flatten()

    private fun alternati(perParte: Int) = List(perParte * 2) { it % 2 + 1 }

    private val seiPari = (1..6).flatMap { gioco(1) + gioco(2) }

    private fun pronto(esito: ExportResult) = (esito as ExportResult.Ready).export
}
