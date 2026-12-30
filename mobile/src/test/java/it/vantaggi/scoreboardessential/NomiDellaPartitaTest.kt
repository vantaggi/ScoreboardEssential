package it.vantaggi.scoreboardessential

import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import org.junit.Assert.assertEquals
import org.junit.Test

/** Dai nomi scritti in "Chi gioca?" ai giocatori: chi si riusa, chi nasce, chi e' scritto due volte. */
class NomiDellaPartitaTest {
    private fun giocatore(
        id: Int,
        nome: String,
    ) = PlayerWithRoles(Player(id, nome, 0, 0), emptyList())

    private val inApp = listOf(giocatore(1, "Marco"), giocatore(2, "Luca"), giocatore(3, "Marco"))

    private fun chi(vararg squadre: List<NomeScritto>) =
        giocatoriPer(squadre.toList(), inApp).map { rosa -> rosa.map { (nome, g) -> nome to g?.player?.playerId } }

    /** Rosso se un omonimo crea un doppione, se il nome nuovo si perde o se un campo vuoto diventa un giocatore. */
    @Test
    fun `chi c'e' gia' si riusa, chi manca e' da creare e il vuoto resta vuoto`() {
        assertEquals(
            listOf(listOf("luca" to 2, "Giulia" to null), listOf("Marco" to 1)),
            chi(listOf(NomeScritto(" luca "), NomeScritto("Giulia")), listOf(NomeScritto(""), NomeScritto("Marco"))),
        )
    }

    /** Rosso se salvando senza toccare niente il secondo Marco diventa il primo: gli toglierebbe le presenze. */
    @Test
    fun `un nome non toccato resta lo stesso giocatore anche con un omonimo`() {
        assertEquals(
            listOf(listOf("Marco" to 3), listOf("Marco" to 1)),
            chi(listOf(NomeScritto("Marco", originale = 3)), listOf(NomeScritto("Marco"))),
        )
        assertEquals("cambiato il nome e' un altro", listOf(listOf("Luca" to 2)), chi(listOf(NomeScritto("Luca", originale = 3))))
    }

    /** Rosso se lo stesso nome entra in due posti, o se due omonimi veri gia' in campo bloccano il salvataggio. */
    @Test
    fun `un nome scritto due volte si segnala, due omonimi di prima no`() {
        val scritti = listOf(listOf(NomeScritto("Anna"), NomeScritto("")), listOf(NomeScritto("Bea"), NomeScritto(" anna")))
        assertEquals(listOf(1 to 1), nomiRipetuti(scritti, inApp))
        val omonimi = listOf(listOf(NomeScritto("Marco", originale = 1)), listOf(NomeScritto("Marco", originale = 3)))
        assertEquals(emptyList<Pair<Int, Int>>(), nomiRipetuti(omonimi, inApp))
    }
}
