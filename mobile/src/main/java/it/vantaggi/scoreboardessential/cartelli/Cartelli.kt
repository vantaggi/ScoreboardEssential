package it.vantaggi.scoreboardessential.cartelli

import android.content.Context
import android.util.TypedValue
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.annotation.DimenRes
import androidx.core.content.ContextCompat
import com.google.android.material.color.MaterialColors
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.core.TeamInk

/**
 * I colori e i disegni dei cartelli in un tema (DESIGN.md, "I cartelli"). I fogli sono PIENI del colore della
 * squadra nel tema chiaro e NERI con la testata colorata nello scuro; nell'alto contrasto sono neri col contorno
 * bianco. Il lato 2 ha sempre una fascia in piu': chi non distingue i colori riconosce la squadra dal segno.
 *
 * Tutto legge il tema di [context]: per la schermata di gioco va passato il contesto di una sua vista, che ha
 * sopra l'overlay del gioco, e non quello dell'activity.
 */
class Cartelli(
    private val context: Context,
) {
    val pieni: Boolean = attributo(R.attr.cartelliPieni).data != 0
    private val foglioNero = colore(R.attr.colorFoglio)
    private val ferro = context.getColor(R.color.ferro)
    private val nero = context.getColor(R.color.fascia)
    private val bianco = TeamInk.BIANCO

    /** Alto contrasto: ogni foglio ha il suo contorno. */
    private val bordoDelTema: Float =
        TypedValue.complexToDimension(attributo(R.attr.bordoDelFoglio).data, context.resources.displayMetrics)
    private val coloreDelBordo = colore(R.attr.colorTextPrimary)

    private fun attributo(
        @AttrRes id: Int,
    ) = TypedValue().also { context.theme.resolveAttribute(id, it, true) }

    private fun colore(
        @AttrRes id: Int,
    ) = MaterialColors.getColor(context, id, 0)

    private fun misura(
        @DimenRes id: Int,
    ) = context.resources.getDimension(id)

    /** Un colore sotto 3:1 col nero sparisce sul nero e sulla fascia: il foglio prende un filo di ferro. */
    private fun buio(squadra: Int) = TeamInk.contrast(squadra, TeamInk.NERO) < CONTRASTO_SUL_NERO

    /** Il filo attorno al colore di una squadra: quello del tema, o il ferro se il colore sparisce; null se non serve. */
    fun contorno(squadra: Int): Pair<Int?, Float> =
        when {
            bordoDelTema > 0f -> coloreDelBordo to bordoDelTema
            buio(squadra) -> ferro to misura(R.dimen.foglio_filo)
            else -> null to 0f
        }

    /**
     * Lo stesso filo fuori dalla schermata di gioco, dove dietro c'e' il fondo della pagina: serve ai colori chiari
     * (bianco) sul fondo chiaro e a quelli scuri (blu notte) su quello scuro.
     */
    private fun contornoSullaPagina(squadra: Int): Pair<Int?, Float> =
        when {
            bordoDelTema > 0f -> coloreDelBordo to bordoDelTema
            TeamInk.contrast(squadra, colore(R.attr.colorBackgroundCanvas)) < CONTRASTO_SULLA_PAGINA -> ferro to misura(R.dimen.foglio_filo)
            !pieni && buio(squadra) -> ferro to misura(R.dimen.foglio_filo)
            else -> null to 0f
        }

    /** Il foglio di un lato nella schermata di gioco. [perso] e' il foglio di chi ha perso, a partita finita. */
    fun foglioDiGioco(
        squadra: Int,
        lato: Int,
        perso: Boolean = false,
    ): FondoDelFoglio {
        val testata = misura(R.dimen.foglio_testata)
        val striscia = misura(R.dimen.foglio_striscia)
        val spento = pieni && perso
        val fasce =
            when {
                spento -> listOf(Fascia(0f, striscia, squadra))
                pieni && lato == 2 -> listOf(Fascia(0f, testata, nero), Fascia(0f, striscia, squadra))
                pieni -> emptyList()
                lato == 2 -> listOf(Fascia(0f, testata, squadra), Fascia(striscia, misura(R.dimen.foglio_fascia_testata), nero))
                else -> listOf(Fascia(0f, testata, squadra))
            }
        val (colore, spessore) = contorno(squadra)
        return FondoDelFoglio(
            corpo = if (pieni && !spento) squadra else foglioNero,
            fasce = fasce,
            raggioInAlto = misura(R.dimen.foglio_raggio_alto),
            contorno = colore,
            spessoreDelContorno = spessore,
            fori = fori(ContextCompat.getColor(context, R.color.background_watch)),
        )
    }

    /** L'inchiostro della testata: il nome, il pallino di chi serve e il −1. */
    fun inchiostroDellaTestata(
        squadra: Int,
        lato: Int,
        perso: Boolean = false,
    ): Int =
        when {
            pieni && perso -> context.getColor(R.color.cifra_di_chi_ha_perso)
            pieni && lato == 2 -> bianco
            else -> TeamInk.on(squadra)
        }

    /** L'inchiostro della cifra grande: sul foglio pieno la soglia e' quella delle cifre giganti ([TeamInk.onDigits]). */
    fun inchiostroDellaCifra(
        squadra: Int,
        perso: Boolean = false,
    ): Int =
        when {
            perso -> context.getColor(R.color.cifra_di_chi_ha_perso)
            pieni -> TeamInk.onDigits(squadra)
            else -> bianco
        }

    /** L'inchiostro dei testi piccoli sul foglio (game, set, i nomi delle rose). */
    fun inchiostroDelTesto(
        squadra: Int,
        perso: Boolean = false,
    ): Int =
        when {
            pieni && perso -> context.getColor(R.color.cifra_di_chi_ha_perso)
            pieni -> TeamInk.on(squadra)
            else -> bianco
        }

    /**
     * Un foglio fuori dal gioco (rose, coppie, nome della squadra): stesso segno, meno alto. Senza asta niente fori.
     * [scala] rimpicciolisce il disegno (testata, fascia, angoli) con il foglio: le miniature delle Impostazioni.
     */
    fun foglioAppeso(
        squadra: Int,
        lato: Int,
        appeso: Boolean = true,
        scala: Float = 1f,
    ): FondoDelFoglio {
        val inFondo = misura(R.dimen.foglio_fascia_dal_basso) * scala
        val fascia = misura(R.dimen.foglio_fascia) * scala
        val fasce =
            buildList {
                if (!pieni) add(Fascia(0f, misura(R.dimen.foglio_testata_appeso) * scala, squadra))
                if (lato == 2) add(Fascia(inFondo, fascia, if (pieni) TeamInk.on(squadra) else segno(squadra), dalBasso = true))
            }
        val (colore, spessore) = contornoSullaPagina(squadra)
        return FondoDelFoglio(
            corpo = if (pieni) squadra else foglioNero,
            fasce = fasce,
            raggioInAlto = misura(R.dimen.foglio_raggio_alto) * scala,
            raggioInBasso = misura(R.dimen.foglio_raggio_basso) * scala,
            contorno = colore,
            spessoreDelContorno = spessore,
            fori = if (appeso) fori(colore(R.attr.colorBackgroundCanvas)) else null,
        )
    }

    /** Un foglio appeso senza colore: lo storico vuoto. */
    fun foglioSenzaSquadra(): FondoDelFoglio =
        FondoDelFoglio(
            corpo = colore(R.attr.colorBackgroundElevated),
            raggioInAlto = misura(R.dimen.foglio_raggio_alto),
            raggioInBasso = misura(R.dimen.foglio_raggio_basso),
            contorno = if (bordoDelTema > 0f) coloreDelBordo else colore(R.attr.colorBorderSubtle),
            spessoreDelContorno = maxOf(bordoDelTema, misura(R.dimen.border_width)),
            fori = fori(colore(R.attr.colorBackgroundCanvas)),
        )

    /** Un cartellino con un numero (storico, registro, sport, Cronaca): pieno del colore in ogni tema. */
    fun cartellino(
        squadra: Int,
        lato: Int,
    ): FondoDelFoglio {
        val (colore, spessore) = contornoSullaPagina(squadra)
        return FondoDelFoglio(
            corpo = squadra,
            fasce =
                if (lato == 2) {
                    listOf(
                        Fascia(
                            misura(R.dimen.cartellino_fascia_dal_basso),
                            misura(R.dimen.cartellino_fascia),
                            TeamInk.on(squadra),
                            dalBasso = true,
                        ),
                    )
                } else {
                    emptyList()
                },
            raggioInAlto = misura(R.dimen.cartellino_raggio),
            raggioInBasso = misura(R.dimen.foglio_raggio_alto),
            contorno = colore,
            spessoreDelContorno = spessore / 2,
        )
    }

    /** La barra col colore di una squadra davanti a una riga: spezzata per il lato 2. */
    fun barra(
        squadra: Int,
        lato: Int,
    ): BarraDiSquadra {
        val (colore, spessore) = contornoSullaPagina(squadra)
        val filo = minOf(spessore, misura(R.dimen.border_width))
        return BarraDiSquadra(squadra, spezzata = lato == 2, misura(R.dimen.cartellino_fascia), colore, filo)
    }

    /** La testata di un foglio da sola, in cima a un dialogo: il colore della squadra e il segno del lato 2. */
    fun testata(
        squadra: Int,
        lato: Int,
    ): FondoDelFoglio {
        val segno =
            Fascia(misura(R.dimen.cartellino_fascia_dal_basso), misura(R.dimen.cartellino_fascia), TeamInk.on(squadra), dalBasso = true)
        val (colore, spessore) = contornoSullaPagina(squadra)
        return FondoDelFoglio(
            squadra,
            if (lato ==
                2
            ) {
                listOf(segno)
            } else {
                emptyList()
            },
            raggioInAlto = misura(R.dimen.radius_overlay),
            contorno = colore,
            spessoreDelContorno = spessore,
        )
    }

    /** Il cartellino di chi non ha vinto, o di chi non e' ancora successo niente: neutro. */
    fun cartellinoSpento(): FondoDelFoglio =
        FondoDelFoglio(
            corpo = colore(R.attr.colorBackgroundSurface),
            raggioInAlto = misura(R.dimen.cartellino_raggio),
            raggioInBasso = misura(R.dimen.foglio_raggio_alto),
            contorno = coloreDelBordo.takeIf { bordoDelTema > 0f },
            spessoreDelContorno = bordoDelTema / 2,
        )

    private fun segno(squadra: Int) = if (buio(squadra)) ferro else squadra

    private fun fori(dietro: Int) = FondoDelFoglio.Fori(misura(R.dimen.foro_raggio), misura(R.dimen.foro_dall_alto), dietro)

    private companion object {
        const val CONTRASTO_SUL_NERO = 3.0
        const val CONTRASTO_SULLA_PAGINA = 1.3
    }
}

/** Una cifra su un cartellino: pieno del colore della squadra, o neutro se quel lato non ha vinto ([spento]). */
fun TextView.vesti(
    cartelli: Cartelli,
    squadra: Int,
    lato: Int,
    spento: Boolean,
) {
    background = if (spento) cartelli.cartellinoSpento() else cartelli.cartellino(squadra, lato)
    setTextColor(if (spento) context.getColor(R.color.text_primary) else TeamInk.on(squadra))
}
