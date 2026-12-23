package it.vantaggi.scoreboardessential.wear

import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.NodeClient
import it.vantaggi.scoreboardessential.shared.communication.PresenzaAppTelefono
import it.vantaggi.scoreboardessential.shared.communication.WearConstants
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AppDelTelefonoTest {
    private fun manca(
        collegati: Int,
        conLApp: Int,
    ): Boolean {
        val nodi = Mockito.mock(NodeClient::class.java)
        Mockito.`when`(nodi.connectedNodes).thenReturn(Tasks.forResult(List(collegati) { Mockito.mock(Node::class.java) }))
        val info = Mockito.mock(CapabilityInfo::class.java)
        Mockito.`when`(info.nodes).thenReturn(List(conLApp) { Mockito.mock(Node::class.java) }.toSet())
        val capacita = Mockito.mock(CapabilityClient::class.java)
        Mockito
            .`when`(capacita.getCapability(WearConstants.CAPABILITY_PHONE, CapabilityClient.FILTER_ALL))
            .thenReturn(Tasks.forResult(info))
        return runBlocking { PresenzaAppTelefono.manca(capacita, nodi) }
    }

    @Test
    fun `manca solo con un telefono collegato che non ha l'app`() {
        assertTrue(manca(collegati = 1, conLApp = 0))
        assertFalse(manca(collegati = 1, conLApp = 1))
        assertFalse("telefono lontano: non si sa", manca(collegati = 0, conLApp = 0))
    }

    @Test
    fun `solo la versione pubblicata invita a installare l'app`() {
        assertTrue(AppDelTelefono.eSulNegozio("it.vantaggi.tabellone"))
        assertFalse(AppDelTelefono.eSulNegozio("it.vantaggi.scoreboardessential"))
    }

    @Test
    fun `la pagina del negozio e' quella di questa app`() {
        val app = RuntimeEnvironment.getApplication()
        assertEquals("market://details?id=${app.packageName}", AppDelTelefono.paginaDelNegozio(app).dataString)
    }
}
