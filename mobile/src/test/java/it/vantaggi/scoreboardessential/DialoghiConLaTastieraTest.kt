package it.vantaggi.scoreboardessential

import android.content.ComponentName
import android.content.DialogInterface
import android.graphics.Rect
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.WRAP_CONTENT
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import it.vantaggi.scoreboardessential.service.MatchTimerService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * I dialoghi con un campo di testo quando la tastiera e' aperta: la finestra si accorcia e i due comandi restano sopra.
 * Prima si spostava senza accorciarsi (adjustPan, dal tema di AppCompat) e la tastiera copriva «Salva» e «Annulla».
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DialoghiConLaTastieraTest {
    private fun dialoghi(): Map<String, Pair<AlertDialog, Int>> {
        val servizio = Robolectric.buildService(MatchTimerService::class.java).create().get()
        shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(
            ComponentName(servizio, MatchTimerService::class.java),
            servizio.onBind(null),
        )
        val activity = Robolectric.buildActivity(PlayersManagementActivity::class.java).setup().get()

        fun aperto(frammento: DialogFragment): AlertDialog {
            frammento.showNow(activity.supportFragmentManager, null)
            shadowOf(Looper.getMainLooper()).idle()
            return frammento.requireDialog() as AlertDialog
        }
        return mapOf(
            "nome squadra" to (aperto(TeamNameDialogFragment.newInstance(1, "TEAM 1")) to R.id.team_name_input),
            "nuovo giocatore" to (aperto(CreatePlayerDialogFragment()) to R.id.player_name_input),
            "ospite" to (
                MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.serata_add_guest)
                    .setView(R.layout.dialog_serata_guest)
                    .setPositiveButton(R.string.save, null)
                    .setNegativeButton(R.string.cancel, null)
                    .show() to R.id.serata_guest_input
            ),
        )
    }

    /** La parte di [vista] che si vede nella finestra accorciata, in px. */
    private fun inVista(
        radice: ViewGroup,
        vista: View,
    ): Int {
        val rett = Rect(0, 0, vista.width, vista.height)
        var dentro: View = vista
        while (dentro !== radice) {
            val padre = dentro.parent as ViewGroup
            rett.offset(dentro.left - padre.scrollX, dentro.top - padre.scrollY)
            if (!rett.intersect(0, 0, padre.width, padre.height)) return 0
            dentro = padre
        }
        return rett.height()
    }

    /**
     * [sopraLaTastiera] e' l'altezza in dp fra la barra di stato e la tastiera. In orizzontale lo spazio basta ai due
     * comandi e non a tutto il campo ([campoIntero] falso), che pero' scorre: li' di solito la tastiera scrive a tutto
     * schermo.
     */
    private fun controlla(
        sopraLaTastiera: Int,
        campoIntero: Boolean,
    ) {
        dialoghi().forEach { (nome, coppia) ->
            val (dialogo, campo) = coppia
            val finestra = dialogo.window!!
            assertEquals(
                "$nome: la finestra si accorcia",
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
                finestra.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST,
            )
            val densita = dialogo.context.resources.displayMetrics.density
            val radice = finestra.decorView as ViewGroup
            val scritto = dialogo.findViewById<View>(campo)!!
            scritto.requestFocus()
            shadowOf(Looper.getMainLooper()).idle()
            val altezza = (sopraLaTastiera * densita).toInt()
            repeat(2) {
                radice.measure(
                    View.MeasureSpec.makeMeasureSpec(radice.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(altezza, View.MeasureSpec.AT_MOST),
                )
                radice.layout(0, 0, radice.measuredWidth, radice.measuredHeight)
            }
            // Come fa il campo quando si scrive: senza animazione, per leggere la posizione finale.
            scritto.requestRectangleOnScreen(Rect(0, 0, scritto.width, scritto.height), true)
            listOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE).map(dialogo::getButton).forEach {
                assertTrue("$nome: ${it.text} ha un'altezza", it.height > 0)
                assertEquals("$nome: ${it.text} si vede tutto", it.height, inVista(radice, it))
            }
            val visto = inVista(radice, scritto)
            if (campoIntero) assertEquals("$nome: il campo si vede tutto", scritto.height, visto)
            assertTrue("$nome: il campo non si schiaccia", scritto.height >= 48 * densita)
        }
    }

    /**
     * Rosso se il titolo resta piu' piccolo dopo una misura stretta: il titolo di AppCompat che non ci sta si
     * rimpicciolisce e non torna piu' grande. Rosso anche se un titolo lungo si tronca.
     */
    @Test
    @Config(qualifiers = "it-w411dp-h923dp-port-xxhdpi")
    fun `il titolo non cambia misura e va a capo se e' lungo`() {
        val dialogo = dialoghi().getValue("ospite").first
        val radice = dialogo.window!!.decorView
        val titolo = dialogo.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!
        shadowOf(Looper.getMainLooper()).idle()

        fun misura(larghezza: Int): Pair<Float, Int> {
            radice.measure(
                View.MeasureSpec.makeMeasureSpec(larghezza, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(radice.height, View.MeasureSpec.AT_MOST),
            )
            // Una misura gia' vista esce dalla cache senza passare dai figli: e' la disposizione a rimisurarli.
            radice.layout(0, 0, radice.measuredWidth, radice.measuredHeight)
            return titolo.textSize to titolo.height
        }
        val intera = radice.width
        val prima = misura(intera)
        misura(intera / 3)
        assertEquals(prima, misura(intera))

        titolo.text = "Rossi Bianchi Verdi Neri e' gia' nell'app con lo stesso nome, e' la stessa persona di prima?"
        assertEquals(prima.first, misura(intera).first)
        val righe = titolo.layout
        assertTrue("va a capo", righe.lineCount > 1)
        assertEquals("si legge tutto", titolo.text.length, righe.getLineEnd(righe.lineCount - 1))
        assertEquals("senza puntini", 0, righe.getEllipsisCount(righe.lineCount - 1))
    }

    /**
     * Rosso se, quando il sistema non accorcia la finestra, il pezzo coperto resta coperto; se si accorcia anche dove il
     * sistema l'ha gia' fatto; o se chiusa la tastiera la finestra resta corta.
     */
    @Test
    @Config(qualifiers = "it-w411dp-h923dp-port-xxhdpi")
    fun `una finestra ancora coperta dalla tastiera si accorcia da se' e poi torna com'era`() {
        dialoghi().filterKeys { it != "ospite" }.forEach { (nome, coppia) ->
            val finestra = coppia.first.window!!
            val decor = finestra.decorView
            shadowOf(Looper.getMainLooper()).idle()
            val intera = decor.height

            fun tastiera(
                copre: Int,
                aperta: Boolean,
            ): Int {
                val tipo = WindowInsetsCompat.Type.ime()
                ViewCompat.dispatchApplyWindowInsets(
                    decor,
                    WindowInsetsCompat
                        .Builder()
                        .setInsets(tipo, Insets.of(0, 0, 0, copre))
                        .setVisible(tipo, aperta)
                        .build(),
                )
                return finestra.attributes.height
            }

            assertEquals("$nome: gia' accorciata dal sistema", WRAP_CONTENT, tastiera(copre = 0, aperta = true))
            val corta = tastiera(copre = 600, aperta = true)
            assertTrue("$nome: $corta non lascia scoperti i 600 px", corta in 1..(intera - 600))
            assertEquals("$nome: sopra la tastiera resta cosi'", corta, tastiera(copre = 0, aperta = true))
            assertEquals("$nome: tastiera chiusa", WRAP_CONTENT, tastiera(copre = 0, aperta = false))
            assertEquals("$nome: di nuovo al centro", Gravity.CENTER, finestra.attributes.gravity)
        }
    }

    @Test
    @Config(qualifiers = "it-w411dp-h923dp-port-xxhdpi")
    fun `in verticale i comandi restano sopra la tastiera`() = controlla(sopraLaTastiera = 560, campoIntero = true)

    @Test
    @Config(qualifiers = "it-w411dp-h923dp-port-xxhdpi")
    fun `in verticale col testo al 200 per cento i comandi restano sopra la tastiera`() {
        RuntimeEnvironment.setFontScale(2f)
        controlla(sopraLaTastiera = 560, campoIntero = true)
    }

    @Test
    @Config(qualifiers = "it-w923dp-h411dp-land-xxhdpi")
    fun `in orizzontale i comandi restano sopra la tastiera`() = controlla(sopraLaTastiera = 190, campoIntero = false)

    @Test
    @Config(qualifiers = "it-w923dp-h411dp-land-xxhdpi")
    fun `in orizzontale col testo al 200 per cento i comandi restano sopra la tastiera`() {
        RuntimeEnvironment.setFontScale(2f)
        controlla(sopraLaTastiera = 190, campoIntero = false)
    }
}
