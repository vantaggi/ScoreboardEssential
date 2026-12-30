package it.vantaggi.scoreboardessential.ui.onboarding

import android.annotation.SuppressLint
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.widget.ViewPager2
import it.vantaggi.scoreboardessential.ScoreboardEssentialApplication
import it.vantaggi.scoreboardessential.databinding.ActivityOnboardingBinding
import it.vantaggi.scoreboardessential.utils.MovimentoRidotto
import it.vantaggi.scoreboardessential.utils.enableEdgeToEdgeConAspetto
import kotlinx.coroutines.launch

class OnboardingActivity : AppCompatActivity() {
    private lateinit var binding: ActivityOnboardingBinding
    private lateinit var pagerAdapter: OnboardingPagerAdapter

    /** Lo sport scelto nel primo passo, null finche' nessuno l'ha toccato. */
    internal var sport: String? = null
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdgeConAspetto()
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Edge-to-edge: gli insets di sistema diventano padding del contenitore radice,
        // cosi' i bottoni ancorati in basso restano sopra la barra di navigazione.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            windowInsets
        }

        pagerAdapter = OnboardingPagerAdapter(this)
        binding.viewPager.adapter = pagerAdapter

        savedInstanceState?.getString(STATO_SPORT)?.let(::mostraIPassiPer)

        setupListeners()
        aggiornaIComandi()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATO_SPORT, sport)
    }

    /**
     * Lo sport scelto nel primo passo: si salva come dalle Impostazioni, il motore della partita lo legge da li', e si
     * va avanti. Chi salta senza scegliere resta sullo sport che c'era.
     */
    internal fun scegli(sportId: String) {
        val repository = (application as ScoreboardEssentialApplication).matchSettingsRepository
        lifecycleScope.launch { repository.setActiveSport(sportId) }
        mostraIPassiPer(sportId)
        vaiAlPasso(1)
        aggiornaIComandi()
    }

    // Tutto l'elenco cambia insieme: finche' non si sceglie c'e' una pagina sola.
    @SuppressLint("NotifyDataSetChanged")
    private fun mostraIPassiPer(sportId: String) {
        sport = sportId
        pagerAdapter.passi = passiPer(sportId)
        pagerAdapter.notifyDataSetChanged()
    }

    private fun vaiAlPasso(posizione: Int) = binding.viewPager.setCurrentItem(posizione, !MovimentoRidotto.attivo(this))

    private fun setupListeners() {
        binding.skipButton.setOnClickListener { finishOnboarding(prepara = false) }
        binding.finishButton.setOnClickListener { finishOnboarding(prepara = true) }
        binding.nextButton.setOnClickListener { vaiAlPasso(binding.viewPager.currentItem + 1) }

        binding.viewPager.registerOnPageChangeCallback(
            object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) = aggiornaIComandi()
            },
        )
    }

    /** Salta c'e' in ogni passo, anche nel primo e nell'ultimo. Avanti manca solo finche' non si e' scelto lo sport. */
    private fun aggiornaIComandi() {
        val ultimo = sport != null && binding.viewPager.currentItem == pagerAdapter.itemCount - 1
        binding.nextButton.isVisible = sport != null && !ultimo
        binding.finishButton.isVisible = ultimo
    }

    /**
     * Scrive la preferenza da qui, nelle stesse preferenze e con la stessa chiave che
     * MainViewModel legge all'avvio. Prima passava da un MainViewModel costruito apposta, che
     * nel suo init mandava 0-0 all'orologio mentre quello della partita era vivo sotto.
     *
     * Con [prepara] la partita apre da sola il foglio "Nuova partita"; con Salta si arriva dritti al tabellone.
     */
    private fun finishOnboarding(prepara: Boolean) {
        getSharedPreferences("app_prefs", MODE_PRIVATE).edit { putBoolean("onboarding_completed", true) }
        if (prepara) setResult(RESULT_OK)
        finish()
    }

    companion object {
        private const val STATO_SPORT = "sport"
    }
}
