package it.vantaggi.scoreboardessential.ui.onboarding

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import it.vantaggi.scoreboardessential.cartelli.FogliInMostra
import it.vantaggi.scoreboardessential.databinding.FragmentOnboardingStepBinding

// Using open to allow extension
open class OnboardingStepFragment : Fragment() {
    /** Che cosa c'e' sui due fogli appesi in cima al passo. */
    enum class Fogli { PUNTEGGIO, PUNTEGGIO_A_SET, TEMPO, OROLOGIO }

    private var _binding: FragmentOnboardingStepBinding? = null
    val binding get() = _binding!!

    private var titleRes: Int = 0
    private var descriptionRes: Int = 0
    private var fogli = Fogli.PUNTEGGIO

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            titleRes = it.getInt(ARG_TITLE)
            descriptionRes = it.getInt(ARG_DESCRIPTION)
            fogli = Fogli.entries[it.getInt(ARG_FOGLI)]
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentOnboardingStepBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.onboardingTitle.setText(titleRes)
        binding.onboardingDescription.setText(descriptionRes)
        when (fogli) {
            Fogli.PUNTEGGIO -> {
                binding.onboardingFogli.mostra("1" to "0")
            }

            Fogli.PUNTEGGIO_A_SET -> {
                binding.onboardingFogli.mostra("15" to "0")
            }

            // Minuti e secondi non sono di nessuna squadra: fogli neutri.
            Fogli.TEMPO -> {
                binding.onboardingFogli.mostra(
                    FogliInMostra.senzaSquadra(requireContext(), "05"),
                    FogliInMostra.senzaSquadra(requireContext(), "00"),
                )
            }

            Fogli.OROLOGIO -> {
                binding.onboardingFogli.mostra("2" to "1")
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_TITLE = "arg_title"
        private const val ARG_DESCRIPTION = "arg_description"
        private const val ARG_FOGLI = "arg_fogli"

        fun newInstance(
            @StringRes titleRes: Int,
            @StringRes descriptionRes: Int,
            fogli: Fogli,
        ): OnboardingStepFragment {
            val fragment = OnboardingStepFragment()
            val args = Bundle()
            args.putInt(ARG_TITLE, titleRes)
            args.putInt(ARG_DESCRIPTION, descriptionRes)
            args.putInt(ARG_FOGLI, fogli.ordinal)
            fragment.arguments = args
            return fragment
        }
    }
}
