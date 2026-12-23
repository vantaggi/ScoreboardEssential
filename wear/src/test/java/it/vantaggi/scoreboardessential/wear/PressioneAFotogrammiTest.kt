package it.vantaggi.scoreboardessential.wear

import android.app.Activity
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import it.vantaggi.scoreboardessential.shared.PlayerData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * La pressione dei comandi dell'orologio nel tempo vero, un fotogramma ogni 10ms: arriva a scala 0,97 e
 * opacita' 0,85 in `duration_instant`, un rilascio a meta' torna indietro da dov'era senza scatti, cinque
 * tocchi veloci non lasciano niente di storto. Sul quadrante risponde quello che si vede: i tre puntini e
 * la capsula CHI?, perche' il bersaglio del menu e' trasparente.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "it-w192dp-h192dp-small-round-hdpi")
class PressioneAFotogrammiTest {
    private var aperta: ActivityController<out Activity>? = null

    @Before
    fun orologioFermo() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(PASSO))
        scala(1f)
    }

    @After
    fun rimetti() {
        aperta?.pause()?.stop()?.destroy()
        scala(1f)
    }

    private fun scala(valore: Float) =
        Settings.Global.putFloat(
            RuntimeEnvironment.getApplication().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            valore,
        )

    private fun passa(ms: Long) = repeat((ms / PASSO).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PASSO)) }

    /** Preme [bersaglio] e guarda [vista], che e' quella che si muove. */
    private fun controlla(
        nome: String,
        bersaglio: View,
        vista: View = bersaglio,
    ) {
        // Sotto Robolectric la finestra non risulta in vista, e le viste fuori vista saltano alla fine.
        vista.onVisibilityAggregated(true)
        passa(300)
        assertNotNull("$nome: pressione condivisa", vista.stateListAnimator)
        assertEquals("$nome a riposo", 1f, vista.scaleX, 0f)
        bersaglio.isPressed = true
        passa(PASSO)
        var prima = vista.scaleX
        assertTrue("$nome: non salta alla fine ($prima)", prima > 0.98f)
        repeat(12) {
            passa(PASSO)
            assertTrue("$nome: scende senza tornare su", vista.scaleX <= prima)
            assertEquals("$nome: la forma non si deforma", vista.scaleX, vista.scaleY, 0f)
            prima = vista.scaleX
        }
        assertEquals("$nome premuto", 0.97f, vista.scaleX, 0.0001f)
        assertEquals("$nome premuto", 0.85f, vista.alpha, 0.0001f)

        bersaglio.isPressed = false
        passa(50)
        val aMeta = vista.scaleX
        assertTrue("$nome: a meta' del ritorno ($aMeta)", aMeta > 0.97f && aMeta < 1f)
        // Un tocco nuovo mentre torna: riparte da dov'e', al massimo un fotogramma piu' in la'.
        bersaglio.isPressed = true
        passa(PASSO)
        assertEquals("$nome: riparte da dov'era", aMeta, vista.scaleX, 0.006f)

        repeat(5) {
            bersaglio.isPressed = true
            passa(20)
            bersaglio.isPressed = false
            passa(20)
        }
        passa(200)
        assertEquals("$nome dopo cinque tocchi", 1f, vista.scaleX, 0f)
        assertEquals("$nome dopo cinque tocchi", 1f, vista.scaleY, 0f)
        assertEquals("$nome dopo cinque tocchi", 1f, vista.alpha, 0f)
    }

    private fun <T : Activity> apri(
        classe: Class<T>,
        intent: Intent = Intent(RuntimeEnvironment.getApplication(), classe),
    ): T {
        val c = Robolectric.buildActivity(classe, intent)
        aperta = c
        if (classe == MainActivity::class.java) {
            (c.get() as MainActivity).chiediPermessoNotifiche = false
            (c.get() as MainActivity).cercaAppTelefono = { false }
        }
        val attivita =
            c
                .create()
                .start()
                .resume()
                .visible()
                .get()
        passa(50)
        return attivita
    }

    @Test
    fun `sul quadrante rispondono i tre puntini e la capsula CHI`() {
        val quadrante = apri(MainActivity::class.java)
        val menu = quadrante.findViewById<View>(R.id.btnMenu)
        controlla("puntini", menu, quadrante.findViewById(R.id.menuGlyph))
        controlla("capsula", menu, quadrante.findViewById(R.id.chiCapsule))
    }

    @Test
    fun `le righe della lista del marcatore`() {
        val rosa = listOf(PlayerData(1, "Rossi", emptyList()), PlayerData(2, "Bianchi", emptyList()))
        val app = RuntimeEnvironment.getApplication()
        val lista = apri(PlayerSelectionActivity::class.java, PlayerSelectionActivity.intent(app, 1, rosa, 0xFFC8F135.toInt(), "1–0"))
        val righe = lista.findViewById<RecyclerView>(R.id.player_list)
        val riga = (0 until righe.childCount).map { righe.getChildAt(it) }.first { it.isClickable }
        controlla("riga del marcatore", riga)
    }

    @Test
    fun `col movimento ridotto la pressione e' subito la sola opacita'`() {
        scala(0f)
        val quadrante = apri(MainActivity::class.java)
        val puntini = quadrante.findViewById<View>(R.id.menuGlyph)
        quadrante.findViewById<View>(R.id.btnMenu).isPressed = true
        passa(PASSO * 2)
        assertEquals(1f, puntini.scaleX, 0f)
        assertEquals(0.85f, puntini.alpha, 0.0001f)
        quadrante.findViewById<View>(R.id.btnMenu).isPressed = false
        passa(PASSO * 2)
        assertEquals(1f, puntini.alpha, 0f)
    }

    @Test
    fun `nessun comando dell'orologio usa l'increspatura di sistema`() {
        val layout = java.io.File("src/main/res/layout").listFiles()!!
        assertTrue(layout.isNotEmpty())
        layout.forEach { assertTrue(it.name, !it.readText().contains("selectableItemBackground")) }
    }

    private companion object {
        const val PASSO = 10L
    }
}
