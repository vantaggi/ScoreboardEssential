package it.vantaggi.scoreboardessential

import android.content.Context
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import it.vantaggi.scoreboardessential.core.TeamInk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Passo G-0 della pista "Coerenza con Padel Elite": i token del contorno hanno i valori della
 * dashboard (tema Navy scuro) e i loro contrasti reggono quello che le regole di Padel Elite gli
 * fanno fare. I rapporti si leggono dalle risorse vere, non da esadecimali copiati nel test: se un
 * valore in `colors.xml` cambia, cambia l'esito.
 */
@RunWith(AndroidJUnit4::class)
class TokenEliteTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    private fun token(id: Int) = context.getColor(id)

    private fun contrasto(
        primo: Int,
        secondo: Int,
    ) = TeamInk.contrast(token(primo), token(secondo))

    private fun assertAlmeno(
        minimo: Double,
        primo: Int,
        secondo: Int,
        nome: String,
    ) {
        val valore = contrasto(primo, secondo)
        assertTrue("$nome vale %.2f, ne servono %.1f".format(valore, minimo), valore >= minimo)
    }

    // I valori dei cartelli (DESIGN.md): neri caldi, inchiostro bianco. Se uno cambia, qui lo si vede e si decide.
    @Test
    fun `i token hanno i valori dei cartelli`() {
        val attesi =
            mapOf(
                R.color.background_canvas to 0xFF0F0D0C,
                R.color.background_surface to 0xFF1F1B19,
                R.color.background_elevated to 0xFF2A2522,
                R.color.state_hover to 0xFF3A332F,
                R.color.border_group to 0xFF2E2926,
                R.color.border_subtle to 0xFF3A332F,
                R.color.text_primary to 0xFFFFFFFF,
                R.color.text_secondary to 0xFFABA39C,
                R.color.accent_default_standard to 0xFFFFFFFF,
                R.color.on_accent to 0xFF0F0D0C,
                R.color.chart_2 to 0xFF86CDF2,
                R.color.status_warning to 0xFFE09A35,
                R.color.status_error to 0xFFF2736B,
            )

        for ((id, valore) in attesi) {
            assertEquals(context.resources.getResourceEntryName(id), valore.toInt(), token(id))
        }
    }

    // Da quando l'accento e' l'inchiostro il successo ha un verde suo; il velo e' nero all'85%.
    @Test
    fun `il successo ha un verde suo, il velo e' nero all'85 per cento`() {
        assertEquals(0xFF5FCB86.toInt(), token(R.color.status_success))

        val velo = token(R.color.scrim)
        assertEquals(0, Color.red(velo) + Color.green(velo) + Color.blue(velo))
        assertEquals(217, Color.alpha(velo)) // 0,85 x 255 = 216,75
    }

    // Testo: primario e secondario >= 4,5 su fondo e superfici di pagina; il terziario solo dove la
    // dashboard lo mette (fondo e superficie).
    @Test
    fun `il testo primario e secondario passa AA su fondo e superfici`() {
        val fondi =
            mapOf(
                "fondo" to R.color.background_canvas,
                "superficie" to R.color.background_surface,
                "rialzata" to R.color.background_elevated,
            )

        for ((nome, fondo) in fondi) {
            assertAlmeno(4.5, R.color.text_primary, fondo, "testo primario su $nome")
            assertAlmeno(4.5, R.color.text_secondary, fondo, "testo secondario su $nome")
        }
        assertAlmeno(4.5, R.color.text_primary, R.color.state_hover, "testo primario su hover")
    }

    // L'accento e' l'inchiostro: si legge su ogni fondo e il testo sopra e' il fondo scuro.
    @Test
    fun `l'accento si vede sui fondi e il testo sopra passa AA`() {
        assertAlmeno(4.5, R.color.on_accent, R.color.accent_default_standard, "testo sull'accento")
        for (fondo in listOf(R.color.background_canvas, R.color.background_surface, R.color.background_elevated)) {
            assertAlmeno(
                4.5,
                R.color.accent_default_standard,
                fondo,
                "accento come testo su ${context.resources.getResourceEntryName(fondo)}",
            )
        }
    }

    // Stati: avviso ed errore leggibili come testo su fondo e superficie; celeste come grafica.
    @Test
    fun `avviso, errore e celeste reggono come testo o come grafica`() {
        for (fondo in listOf(R.color.background_canvas, R.color.background_surface)) {
            val nome = context.resources.getResourceEntryName(fondo)
            assertAlmeno(4.5, R.color.status_error, fondo, "errore su $nome")
            assertAlmeno(4.5, R.color.status_warning, fondo, "avviso su $nome")
            assertAlmeno(3.0, R.color.chart_2, fondo, "celeste su $nome")
        }
        assertAlmeno(4.5, R.color.status_warning, R.color.background_elevated, "avviso su rialzata")
        assertAlmeno(3.0, R.color.chart_2, R.color.background_elevated, "celeste su rialzata")
    }

    // Il contorno dei comandi e dei campi (WCAG 1.4.11): 3:1 contro ogni fondo su cui sta.
    @Test
    fun `il contorno dei comandi ha 3 a 1 su fondo e superfici`() {
        for (fondo in listOf(R.color.background_canvas, R.color.background_surface, R.color.background_elevated)) {
            assertAlmeno(3.0, R.color.border_strong, fondo, "contorno su ${context.resources.getResourceEntryName(fondo)}")
        }
    }

    // FALSIFICAZIONE. Queste asserzioni dicono dove i token NON bastano, e perche'
    // i comandi hanno border_strong e il testo sull'accento e' scuro. Se una cambia, e' la prova che
    // un valore e' stato toccato: si ricalcola e si aggiorna DESIGN.md.
    @Test
    fun `i limiti noti dei token restano tali`() {
        // Il bordo sottile non e' un contorno di comando: e' una separazione.
        assertTrue(contrasto(R.color.border_subtle, R.color.background_canvas) < 3.0)
        assertTrue(contrasto(R.color.border_subtle, R.color.background_elevated) < 3.0)
        assertTrue(contrasto(R.color.border_group, R.color.background_surface) < 3.0)
        // Il testo secondario sull'accento non passa: sul pulsante primario non si usa.
        assertTrue(contrasto(R.color.text_secondary, R.color.accent_default_standard) < 4.5)
        // Il bordo sottile non basta neanche al 3:1 di un campo.
        assertTrue(contrasto(R.color.border_group, R.color.background_elevated) < 3.0)
    }

    // G-2: ogni ruolo aggiunto dalla UI Constitution risolve al valore dichiarato in DESIGN.md.
    @Test
    fun `i ruoli aggiunti da G-2 hanno i valori della tabella dei ruoli`() {
        val attesi =
            mapOf(
                R.color.text_disabled to 0xFF7D756F,
                R.color.status_info to 0xFF7FBDEA,
                R.color.status_success_subtle to 0xFF16291D,
                R.color.status_warning_subtle to 0xFF2E2410,
                R.color.status_error_subtle to 0xFF331917,
                R.color.status_info_subtle to 0xFF14262F,
                R.color.state_pressed to 0x1FFFFFFF,
                R.color.chart_3 to 0xFFF0A36B,
                R.color.chart_4 to 0xFFD79BDB,
                R.color.chart_5 to 0xFFA4A9B0,
            )

        for ((id, valore) in attesi) {
            assertEquals(context.resources.getResourceEntryName(id), valore.toInt(), token(id))
        }
    }

    // Spaziature, raggi, bersaglio e durate: i ruoli numerici di DESIGN.md.
    @Test
    fun `spaziature, raggi, bersaglio e durate hanno i valori della tabella dei ruoli`() {
        val r = context.resources
        val densita = r.displayMetrics.density

        fun dp(id: Int) = r.getDimension(id) / densita

        val spazi =
            listOf(
                R.dimen.space_4,
                R.dimen.space_8,
                R.dimen.space_12,
                R.dimen.space_16,
                R.dimen.space_24,
                R.dimen.space_32,
                R.dimen.space_48,
                R.dimen.space_64,
            )
        assertEquals(listOf(4f, 8f, 12f, 16f, 24f, 32f, 48f, 64f), spazi.map { dp(it) })

        assertEquals(8f, dp(R.dimen.radius_control))
        assertEquals(14f, dp(R.dimen.radius_surface))
        assertEquals(14f, dp(R.dimen.radius_overlay))
        assertEquals(6f, dp(R.dimen.radius_badge))
        assertEquals(48f, dp(R.dimen.control_touch))

        assertEquals(100, r.getInteger(R.integer.duration_instant))
        assertEquals(160, r.getInteger(R.integer.duration_fast))
        assertEquals(240, r.getInteger(R.integer.duration_standard))
    }

    // Contrasti dei ruoli nuovi (tabella "Contrasti" di DESIGN.md): il testo primario sui fondi
    // subtle, il colore di stato come etichetta sul proprio subtle, info sulle superfici, i grafici.
    @Test
    fun `i fondi subtle, info e i colori dei grafici passano i contrasti dei ruoli`() {
        val subtle =
            mapOf(
                "successo" to (R.color.status_success_subtle to R.color.status_success),
                "avviso" to (R.color.status_warning_subtle to R.color.status_warning),
                "errore" to (R.color.status_error_subtle to R.color.status_error),
                "info" to (R.color.status_info_subtle to R.color.status_info),
            )
        for ((nome, coppia) in subtle) {
            val (fondo, stato) = coppia
            assertAlmeno(4.5, R.color.text_primary, fondo, "testo primario su subtle $nome")
            assertAlmeno(4.5, stato, fondo, "etichetta $nome sul proprio subtle")
        }

        for (fondo in listOf(R.color.background_canvas, R.color.background_surface, R.color.background_elevated)) {
            val nome = context.resources.getResourceEntryName(fondo)
            assertAlmeno(4.5, R.color.status_info, fondo, "info su $nome")
        }
        for (fondo in listOf(R.color.background_canvas, R.color.background_surface)) {
            for (grafico in listOf(R.color.chart_3, R.color.chart_4, R.color.chart_5)) {
                assertAlmeno(3.0, grafico, fondo, "grafico ${context.resources.getResourceEntryName(grafico)}")
            }
        }
        // L'accento premuto (opacita' 0,85 sul fondo) tiene il testo scuro a 4,5.
        val premuto =
            ColorUtils.compositeColors(
                ColorUtils.setAlphaComponent(token(R.color.accent_default_standard), 217),
                token(R.color.background_canvas),
            )
        assertTrue(TeamInk.contrast(token(R.color.on_accent), premuto) >= 4.5)
    }

    // FALSIFICAZIONE: il disattivo e' sotto 4,5 per scelta (solo etichette), quindi un testo che
    // dovesse restare leggibile non puo' usare questo ruolo.
    @Test
    fun `i limiti noti dei ruoli nuovi restano tali`() {
        assertTrue(contrasto(R.color.text_disabled, R.color.background_surface) < 4.5)
        assertTrue(contrasto(R.color.text_disabled, R.color.background_surface) >= 3.0)
    }
}
