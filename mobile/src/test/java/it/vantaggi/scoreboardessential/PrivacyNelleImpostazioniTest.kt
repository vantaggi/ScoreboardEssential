package it.vantaggi.scoreboardessential

import android.content.Intent
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import it.vantaggi.scoreboardessential.ui.MatchSettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * Google chiede la privacy policy raggiungibile da dentro l'app, non solo dalla scheda del negozio. Rosso se la
 * riga sparisce, se non apre la pagina, se l'indirizzo porta a un file che nel repository non c'e' o se in
 * mancanza di un browser il tocco non dice niente.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrivacyNelleImpostazioniTest {
    private fun impostazioni(): MatchSettingsActivity = Robolectric.buildActivity(MatchSettingsActivity::class.java).setup().get()

    private fun paginaAperta(): String? {
        val schermata = impostazioni()
        schermata.findViewById<View>(R.id.privacyRow).performClick()
        val intento = shadowOf(schermata).nextStartedActivity ?: return null
        assertEquals(Intent.ACTION_VIEW, intento.action)
        return intento.dataString
    }

    private fun controllaIlFile(
        indirizzo: String?,
        nome: String,
    ) {
        assertEquals("https://github.com/vantaggi/ScoreboardEssential/blob/main/$nome", indirizzo)
        assertTrue("$nome non e' nel repository", File("../$nome").isFile)
    }

    @Test
    @Config(qualifiers = "it")
    fun `in italiano si apre l'informativa italiana`() = controllaIlFile(paginaAperta(), "PRIVACY_POLICY.it.md")

    @Test
    @Config(qualifiers = "en")
    fun `in inglese si apre quella inglese`() = controllaIlFile(paginaAperta(), "PRIVACY_POLICY.md")

    @Test
    fun `senza browser lo dice`() {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).checkActivities(true)
        val schermata = impostazioni()
        schermata.findViewById<View>(R.id.privacyRow).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val avviso = schermata.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)
        assertEquals(schermata.getString(R.string.privacy_policy_no_browser), avviso?.text?.toString())
    }
}
