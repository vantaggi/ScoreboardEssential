package it.vantaggi.scoreboardessential.ui.onboarding

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.ui.onboarding.OnboardingStepFragment.Fogli

/** I passi del benvenuto. Il punteggio e' quello dello sport scelto, e il portiere c'e' solo dove si gioca col portiere. */
internal enum class Passo { SPORT, PUNTEGGIO, PUNTEGGIO_A_SET, TEMPO, OROLOGIO }

/** Finche' lo sport non e' scelto c'e' solo la domanda; poi i passi di quello sport. */
internal fun passiPer(sportId: String?): List<Passo> {
    if (sportId == null) return listOf(Passo.SPORT)
    val capacita = SportRegistry.byId(sportId).capabilities
    return listOfNotNull(
        Passo.SPORT,
        if (capacita.decrementIsUndo) Passo.PUNTEGGIO_A_SET else Passo.PUNTEGGIO,
        Passo.TEMPO.takeIf { capacita.hasAuxCountdown },
        Passo.OROLOGIO,
    )
}

class OnboardingPagerAdapter(
    activity: FragmentActivity,
) : FragmentStateAdapter(activity) {
    internal var passi: List<Passo> = passiPer(null)

    override fun getItemCount(): Int = passi.size

    // Un passo tiene la sua pagina anche quando, cambiando sport, ne compare o ne sparisce un altro.
    override fun getItemId(position: Int): Long = passi[position].ordinal.toLong()

    override fun containsItem(itemId: Long): Boolean = passi.any { it.ordinal.toLong() == itemId }

    override fun createFragment(position: Int): Fragment =
        when (passi[position]) {
            Passo.SPORT -> {
                SceltaSportFragment()
            }

            Passo.PUNTEGGIO -> {
                passo(R.string.onboarding_score_title, R.string.onboarding_score_description, Fogli.PUNTEGGIO)
            }

            Passo.PUNTEGGIO_A_SET -> {
                passo(R.string.onboarding_score_title, R.string.onboarding_score_description, Fogli.PUNTEGGIO_A_SET)
            }

            Passo.TEMPO -> {
                passo(R.string.onboarding_timers_title, R.string.onboarding_timers_description, Fogli.TEMPO)
            }

            Passo.OROLOGIO -> {
                passo(R.string.onboarding_wear_title, R.string.onboarding_wear_description, Fogli.OROLOGIO)
            }
        }

    private fun passo(
        titolo: Int,
        descrizione: Int,
        fogli: Fogli,
    ) = OnboardingStepFragment.newInstance(titolo, descrizione, fogli)
}
