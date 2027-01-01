package it.vantaggi.scoreboardessential.ui.onboarding

import android.view.View
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.ui.elencaGliSport

/** "A cosa giochi?", il primo passo: le stesse righe delle Impostazioni, nessuna gia' scelta. */
class SceltaSportFragment : Fragment(R.layout.fragment_scelta_sport) {
    // A ogni ritorno sulla pagina: chi ci torna ritrova segnata la scelta fatta.
    override fun onResume() {
        super.onResume()
        val pagina = requireActivity() as OnboardingActivity
        val elenco = requireView().findViewById<LinearLayout>(R.id.scelta_sport_elenco)
        elenco.findViewsWithSport().forEach(elenco::removeView)
        elenco.elencaGliSport(SportRegistry.selectable().map { it.id }, pagina.sport, { null }, { null }, pagina::scegli)
    }

    private fun LinearLayout.findViewsWithSport(): List<View> = (0 until childCount).map(::getChildAt).filter { it.tag is String }
}
