package it.vantaggi.scoreboardessential.shared.communication

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.NodeClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Se il telefono collegato all'orologio ha la nostra app. */
object PresenzaAppTelefono {
    private const val TAG = "PresenzaAppTelefono"

    /**
     * Manca solo se un telefono e' collegato ADESSO e nessun nodo noto ha la nostra app: col telefono
     * spento o lontano non si puo' sapere, e un invito a installare cio' che c'e' gia' sarebbe falso.
     */
    suspend fun manca(
        capacita: CapabilityClient,
        nodi: NodeClient,
    ): Boolean {
        if (nodi.connectedNodes.await().isEmpty()) return false
        return capacita
            .getCapability(WearConstants.CAPABILITY_PHONE, CapabilityClient.FILTER_ALL)
            .await()
            .nodes
            .isEmpty()
    }

    /** Come [manca] coi client veri; se il Data Layer non risponde non si sa, e non si invita. */
    suspend fun manca(context: Context): Boolean =
        try {
            manca(Wearable.getCapabilityClient(context), Wearable.getNodeClient(context))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Presenza dell'app sul telefono non nota", e)
            false
        }
}
