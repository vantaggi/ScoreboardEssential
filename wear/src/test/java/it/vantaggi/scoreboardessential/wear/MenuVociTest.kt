package it.vantaggi.scoreboardessential.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * I blocchi del menu partita, a tabella: JVM puro, nessun Android.
 *
 * Il caso base e' un telefono raggiungibile, nessun punto in coda, padel a partita non cominciata:
 * ogni test cambia UNA cosa, cosi' il blocco che scatta e' quello che il nome dice. SPORT e FINE
 * PARTITA sono accese insieme solo nello 0-0 a tempo avviato (lo sport si cambia a registro vuoto, la
 * partita si chiude a registro pieno o col cronometro partito): i test di FINE PARTITA partono da
 * `partitaIniziata = true`.
 */
class MenuVociTest {
    private fun input(
        inCoda: Int = 0,
        collegato: Boolean = true,
        partitaIniziata: Boolean = false,
        haElencoSport: Boolean = true,
        sport: String = "Padel",
        risultato: String = "3–2",
        tempoAvviato: Boolean = false,
    ) = InputMenu(inCoda, collegato, partitaIniziata, haElencoSport, sport, risultato, tempoAvviato = tempoAvviato)

    private fun voce(
        id: IdVoce,
        input: InputMenu,
    ) = MenuVoci.calcola(input).first { it.id == id }

    @Test
    fun `senza blocchi ogni voce e' attiva e dice sport o risultato`() {
        val aRegistroVuoto = MenuVoci.calcola(input())
        assertEquals(listOf(IdVoce.SPORT, IdVoce.FINE_PARTITA), aRegistroVuoto.map { it.id })
        assertTrue(aRegistroVuoto[0].attiva)
        assertEquals(SottotitoloVoce.SportInUso("Padel"), aRegistroVuoto[0].sottotitolo)

        val aPartitaCominciata = MenuVoci.calcola(input(partitaIniziata = true))
        assertTrue(aPartitaCominciata[1].attiva)
        assertEquals(SottotitoloVoce.SalvaRisultato("3–2"), aPartitaCominciata[1].sottotitolo)
    }

    @Test
    fun `senza l'app sul telefono la prima voce invita a installarla, da collegati mai`() {
        val senza = MenuVoci.calcola(input(collegato = false).copy(appTelefonoManca = true)).first()
        assertEquals(IdVoce.APP_TELEFONO, senza.id)
        assertTrue(senza.attiva)
        assertEquals(SottotitoloVoce.AppDaInstallare(EsitoInvito.DA_TOCCARE), senza.sottotitolo)

        assertFalse(MenuVoci.calcola(input(collegato = false)).any { it.id == IdVoce.APP_TELEFONO })
        assertFalse(MenuVoci.calcola(input().copy(appTelefonoManca = true)).any { it.id == IdVoce.APP_TELEFONO })
    }

    @Test
    fun `con la coda piena FINE PARTITA e' disattivata e dice quanti punti`() {
        val fine = voce(IdVoce.FINE_PARTITA, input(inCoda = 2))

        assertFalse(fine.attiva)
        assertEquals(SottotitoloVoce.PrimaConsegna(2), fine.sottotitolo)
    }

    @Test
    fun `da scollegati FINE PARTITA e' disattivata e chiede il telefono`() {
        val fine = voce(IdVoce.FINE_PARTITA, input(collegato = false, partitaIniziata = true))

        assertFalse(fine.attiva)
        assertEquals(SottotitoloVoce.ServeIlTelefono, fine.sottotitolo)
    }

    @Test
    fun `la coda vince sul telefono assente`() {
        // Il caso tipico: scollegati con dei punti in coda. Il numero e' piu' utile del motivo generico.
        assertEquals(
            SottotitoloVoce.PrimaConsegna(3),
            voce(IdVoce.FINE_PARTITA, input(inCoda = 3, collegato = false, partitaIniziata = true)).sottotitolo,
        )
        assertEquals(
            SottotitoloVoce.ServeIlTelefono,
            voce(IdVoce.FINE_PARTITA, input(collegato = false, partitaIniziata = true)).sottotitolo,
        )
    }

    @Test
    fun `con la partita cominciata SPORT e' disattivata`() {
        val sport = voce(IdVoce.SPORT, input(partitaIniziata = true))

        assertFalse(sport.attiva)
        assertEquals(SottotitoloVoce.PartitaInCorso, sport.sottotitolo)
    }

    @Test
    fun `con la coda piena SPORT e' disattivata e dice quanti punti`() {
        // L'arretrato non dice di che sport e': cambiarlo dal polso lo mescolerebbe con un altro.
        val sport = voce(IdVoce.SPORT, input(inCoda = 1))

        assertFalse(sport.attiva)
        assertEquals(SottotitoloVoce.PrimaConsegna(1), sport.sottotitolo)
    }

    @Test
    fun `da scollegati SPORT e' disattivata e chiede il telefono`() {
        // Decisione del proprietario: la richiesta di cambio sport senza telefono non arriverebbe.
        val sport = voce(IdVoce.SPORT, input(collegato = false))

        assertFalse(sport.attiva)
        assertEquals(SottotitoloVoce.ServeIlTelefono, sport.sottotitolo)
    }

    @Test
    fun `SPORT segue l'ordine di FINE PARTITA, coda poi partita poi telefono`() {
        assertEquals(
            SottotitoloVoce.PrimaConsegna(2),
            voce(IdVoce.SPORT, input(inCoda = 2, partitaIniziata = true, collegato = false)).sottotitolo,
        )
        assertEquals(
            SottotitoloVoce.PartitaInCorso,
            voce(IdVoce.SPORT, input(partitaIniziata = true, collegato = false)).sottotitolo,
        )
    }

    @Test
    fun `a partita non cominciata FINE PARTITA e' disattivata e dice che non c'e' niente da salvare`() {
        // Il telefono non salva un registro vuoto: promettere "Salva 0–0" e poi tacere era la bugia.
        val fine = voce(IdVoce.FINE_PARTITA, input(partitaIniziata = false))

        assertFalse(fine.attiva)
        assertEquals(SottotitoloVoce.NienteDaSalvare, fine.sottotitolo)
    }

    /**
     * Uno 0-0 giocato a tempo: registro vuoto ma cronometro partito. Il telefono lo salva (endMatch guarda
     * registro e cronometro), quindi la voce e' accesa e promette lo 0-0. Rosso se il blocco torna a
     * guardare solo il registro: era il difetto segnalato da Cioti il 28 ottobre 2026.
     */
    @Test
    fun `a registro vuoto col tempo avviato FINE PARTITA e' attiva e salva lo 0-0`() {
        val fine = voce(IdVoce.FINE_PARTITA, input(tempoAvviato = true, risultato = "0–0"))

        assertTrue(fine.attiva)
        assertEquals(SottotitoloVoce.SalvaRisultato("0–0"), fine.sottotitolo)
        // I blocchi di prima restano: la coda e il telefono assente vincono anche sul tempo.
        assertEquals(SottotitoloVoce.PrimaConsegna(1), voce(IdVoce.FINE_PARTITA, input(tempoAvviato = true, inCoda = 1)).sottotitolo)
        assertEquals(SottotitoloVoce.ServeIlTelefono, voce(IdVoce.FINE_PARTITA, input(tempoAvviato = true, collegato = false)).sottotitolo)
    }

    @Test
    fun `a partita cominciata, anche finita, FINE PARTITA e' attiva`() {
        // A partita finita il registro non e' vuoto, ed e' proprio il momento di chiuderla.
        assertTrue(voce(IdVoce.FINE_PARTITA, input(partitaIniziata = true)).attiva)
    }

    @Test
    fun `niente da salvare vince su telefono assente, ma non sulla coda`() {
        assertEquals(
            SottotitoloVoce.NienteDaSalvare,
            voce(IdVoce.FINE_PARTITA, input(collegato = false)).sottotitolo,
        )
        assertEquals(SottotitoloVoce.PrimaConsegna(1), voce(IdVoce.FINE_PARTITA, input(inCoda = 1)).sottotitolo)
    }

    @Test
    fun `senza un elenco di sport la voce SPORT non compare`() {
        val voci = MenuVoci.calcola(input(haElencoSport = false))

        assertEquals(listOf(IdVoce.FINE_PARTITA), voci.map { it.id })
    }

    // --- La conferma sul posto ---

    @Test
    fun `il primo tocco arma, e non chiude niente`() {
        val conferma = ConfermaSulPosto()

        assertEquals(ConfermaSulPosto.Esito.ARMATA, conferma.tocca(1_000))
        assertTrue(conferma.armata)
    }

    @Test
    fun `un secondo tocco prima di 600 ms non conta e non riarma`() {
        val conferma = ConfermaSulPosto()
        conferma.tocca(1_000)

        assertEquals(ConfermaSulPosto.Esito.IGNORATO, conferma.tocca(1_599))
        // Non e' ripartita la finestra: a 600 ms dal PRIMO tocco il secondo vale.
        assertEquals(ConfermaSulPosto.Esito.CONFERMATA, conferma.tocca(1_600))
    }

    @Test
    fun `il secondo tocco vale fra 600 ms e 5 secondi, estremi compresi`() {
        listOf(600L, 2_000L, 5_000L).forEach { dopo ->
            val conferma = ConfermaSulPosto()
            conferma.tocca(10_000)
            assertEquals("a $dopo ms", ConfermaSulPosto.Esito.CONFERMATA, conferma.tocca(10_000 + dopo))
            assertFalse(conferma.armata)
        }
    }

    @Test
    fun `dopo 5 secondi la card e' tornata com'era e il tocco e' di nuovo il primo`() {
        val conferma = ConfermaSulPosto()
        conferma.tocca(10_000)

        assertEquals(ConfermaSulPosto.Esito.ARMATA, conferma.tocca(15_001))
        // E si riparte da li': un secondo tocco subito dopo e' ancora troppo presto.
        assertEquals(ConfermaSulPosto.Esito.IGNORATO, conferma.tocca(15_100))
    }

    /** L5: la coda che il telefono ha rifiutato si scarta dal menu, e finche' non lo si fa le altre voci dicono perche' sono spente. */
    @Test
    fun `con la coda rifiutata compare SCARTA e le altre voci dicono perche' sono spente`() {
        val voci = MenuVoci.calcola(input(inCoda = 2, partitaIniziata = true).copy(rifiutati = 2))

        assertEquals(listOf(IdVoce.SPORT, IdVoce.FINE_PARTITA, IdVoce.SCARTA_CODA), voci.map { it.id })
        assertTrue(voci.last().attiva)
        assertEquals(SottotitoloVoce.CodaRifiutata(2), voci.last().sottotitolo)
        assertFalse(voci[0].attiva)
        assertFalse(voci[1].attiva)
        assertEquals("non \"prima consegna\": la coda non partira' piu'", SottotitoloVoce.CodaRifiutata(2), voci[1].sottotitolo)
    }

    @Test
    fun `senza coda rifiutata SCARTA non compare`() {
        assertFalse(MenuVoci.calcola(input(inCoda = 2, partitaIniziata = true)).any { it.id == IdVoce.SCARTA_CODA })
    }

    /**
     * "Correggi chi serve" c'e' solo dove c'e' servizio, fra lo sport e la fine, accesa a partita in
     * corso e spenta come le altre da coda e telefono assente. Rosso se compare nel calcio, se si spegne
     * a partita cominciata o se non dice chi serve.
     */
    @Test
    fun `correggi chi serve c'e' dove c'e' servizio e si spegne solo per coda e telefono`() {
        assertFalse(MenuVoci.calcola(input(partitaIniziata = true)).any { it.id == IdVoce.CHI_SERVE })
        val conServizio = input(partitaIniziata = true).copy(chiServe = "Serve ROS")
        assertEquals(listOf(IdVoce.SPORT, IdVoce.CHI_SERVE, IdVoce.FINE_PARTITA), MenuVoci.calcola(conServizio).map { it.id })
        val accesa = voce(IdVoce.CHI_SERVE, conServizio)
        assertTrue(accesa.attiva)
        assertEquals(SottotitoloVoce.Valore("Serve ROS"), accesa.sottotitolo)
        assertEquals(
            SottotitoloVoce.ValoreBloccato("Serve ROS", SottotitoloVoce.PrimaConsegna(2)),
            voce(IdVoce.CHI_SERVE, conServizio.copy(inCoda = 2)).sottotitolo,
        )
        assertFalse(voce(IdVoce.CHI_SERVE, conServizio.copy(collegato = false)).attiva)
    }

    @Test
    fun `disarma riporta al primo tocco`() {
        val conferma = ConfermaSulPosto()
        conferma.tocca(0)
        conferma.disarma()

        assertFalse(conferma.armata)
        assertEquals(ConfermaSulPosto.Esito.ARMATA, conferma.tocca(2_000))
    }
}
