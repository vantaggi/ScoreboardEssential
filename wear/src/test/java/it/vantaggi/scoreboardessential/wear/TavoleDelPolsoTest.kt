package it.vantaggi.scoreboardessential.wear

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import it.vantaggi.scoreboardessential.core.ScoringEvent
import it.vantaggi.scoreboardessential.shared.PlayerData
import it.vantaggi.scoreboardessential.shared.communication.ConnectionState
import it.vantaggi.scoreboardessential.shared.communication.OptimizedWearDataSync
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Tutte le schermate dell'orologio disegnate in PNG, per guardarle una per una: tre sport, quattro
 * forme, italiano e inglese, carattere normale e grande, nomi corti e lunghi, ambient. Non e' un
 * controllo automatico: gira solo con `TAVOLE=1` e scrive in
 * `wear/build/tavole/<forma>/`; `scripts/tavole-polso.py` le mette in tavole. I nomi sono finti.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TavoleDelPolsoTest {
    private lateinit var controller: ActivityController<MainActivity>
    private lateinit var viewModel: WearViewModel
    private lateinit var cartella: String

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @After
    fun rimetti() {
        PlayerSelectionActivity.creaSync = { OptimizedWearDataSync(it) }
        ProssimaPartitaActivity.creaSync = { OptimizedWearDataSync(it) }
    }

    private fun telefono(collegato: Boolean): OptimizedWearDataSync {
        val finto = Mockito.mock(OptimizedWearDataSync::class.java)
        val stato = if (collegato) ConnectionState.Connected(1) else ConnectionState.Disconnected
        Mockito.`when`(finto.connectionState).thenReturn(MutableStateFlow(stato))
        return finto
    }

    /** Il quadrante vero, nuovo a ogni scena. */
    private fun quadrante(
        nome: String,
        collegato: Boolean = true,
        ambient: Boolean = false,
        prepara: () -> Unit,
    ) {
        val app = RuntimeEnvironment.getApplication()
        viewModel = WearViewModel(app, telefono(collegato), orologio = { SystemClock.uptimeMillis() + 1_000_000L })
        controller = Robolectric.buildActivity(MainActivity::class.java)
        val fabbrica =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel as T
            }
        ViewModelProvider(controller.get(), fabbrica)[WearViewModel::class.java]
        controller.get().chiediPermessoNotifiche = false
        controller.get().cercaAppTelefono = { false }
        controller
            .create()
            .start()
            .resume()
            .visible()
        idle()
        prepara()
        idle()
        if (ambient) controller.get().applyAmbient(true)
        cattura(controller.get(), nome)
        controller.pause().stop().destroy()
    }

    /** Una lista: una cattura per ogni schermata di scorrimento, fino in fondo. */
    private fun <T : Activity> lista(
        nome: String,
        classe: Class<T>,
        intent: Intent,
    ) {
        val c = Robolectric.buildActivity(classe, intent).setup()
        cattura(c.get(), "$nome-0")
        val scorre = trova(c.get().window.decorView)
        for (i in 1..6) {
            if (scorre == null || !scorre.canScrollVertically(1)) break
            scorre.scrollBy(0, (scorre.height * 0.7f).toInt())
            cattura(c.get(), "$nome-$i")
        }
        c.pause().stop().destroy()
    }

    private fun trova(v: View): View? =
        when (v) {
            is ScrollView, is RecyclerView -> v
            is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { trova(v.getChildAt(it)) }
            else -> null
        }

    private fun cattura(
        activity: Activity,
        nome: String,
    ) {
        idle()
        val decor = activity.window.decorView
        decor.requestLayout()
        idle()
        val (w, h) = decor.width to decor.height
        val faccia = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(faccia).apply {
            drawColor(Color.BLACK)
            conLaScalaDelBordo(decor) { decor.draw(this) }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            if (decor.resources.configuration.isScreenRound) {
                clipPath(Path().apply { addCircle(w / 2f, h / 2f, w / 2f, Path.Direction.CW) })
            }
            drawBitmap(faccia, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG))
        }
        val file = File("build/tavole/$cartella/$nome.png")
        file.parentFile!!.mkdirs()
        FileOutputStream(file).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Sul Canvas la animationMatrix delle righe (BordoTondo) non si disegna: qui passa da scaleX e scaleY. */
    private fun conLaScalaDelBordo(
        radice: View,
        disegna: () -> Unit,
    ) {
        val righe = mutableListOf<View>()

        fun cerca(v: View) {
            if (v.animationMatrix != null) righe += v
            if (v is ViewGroup) (0 until v.childCount).forEach { cerca(v.getChildAt(it)) }
        }
        cerca(radice)
        val valori = FloatArray(9)
        righe.forEach {
            it.animationMatrix!!.getValues(valori)
            it.scaleX = valori[Matrix.MSCALE_X]
            it.scaleY = valori[Matrix.MSCALE_Y]
        }
        disegna()
        righe.forEach {
            it.scaleX = 1f
            it.scaleY = 1f
        }
    }

    private val sport = listOf("football", "padel", "tennis")
    private val sportNomi get() =
        if (cartella.startsWith(
                "it",
            )
        ) {
            listOf("Calcio", "Padel", "Tennis")
        } else {
            listOf("Football", "Padel", "Tennis")
        }

    private fun calcio(
        a: String = "3",
        b: String = "2",
        inCorso: Boolean = true,
    ) = WearScoreState(
        side1Primary = a,
        side1Secondary = "",
        side2Primary = b,
        side2Secondary = "",
        periodLabel = "",
        hasClock = true,
        hasAuxTimer = true,
        attributesScorer = true,
        decrementIsUndo = false,
        sportId = "football",
        sportLabel = sportNomi[0],
        sportIds = sport,
        sportLabels = sportNomi,
        matchInProgress = inCorso,
        matchOver = false,
        eventLog = "",
    )

    private fun racchetta(
        eventi: List<ScoringEvent>,
        set: Int = 3,
        finale: Int = 0,
    ) = statoPadel(eventi, set = set, finale = finale).copy(sportLabel = sportNomi[1], sportIds = sport, sportLabels = sportNomi)

    private fun metti(
        nome: String,
        valore: Any?,
    ) {
        val campo = WearViewModel::class.java.getDeclaredField(nome).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (campo.get(viewModel) as MutableStateFlow<Any?>).value = valore
    }

    private fun partitaDiCalcio(
        a: String = "3",
        b: String = "2",
    ) {
        viewModel.applyStateV2(calcio(a, b))
        viewModel.syncMatchTimer(34 * 60_000L + 12_000L, isRunning = false)
    }

    private fun giro(
        forma: String,
        carattere: Float = 1f,
    ) {
        assumeTrue("solo con TAVOLE=1", System.getenv("TAVOLE") == "1")
        cartella = forma
        RuntimeEnvironment.setFontScale(carattere)
        val p1 = ScoringEvent.Point(1)
        val p2 = ScoringEvent.Point(2)
        val meta = set(1) + game(1) + game(2) + game(1) + game(2) + game(1) + listOf(p1, p1, p1, p2)
        val finita = set(1) + set(1)
        val corti = CoppieDalTelefono(rosa1 = listOf("Rossi", "Bianchi"), rosa2 = listOf("Verdi", "Neri"))
        val lunghi =
            CoppieDalTelefono(
                rosa1 = listOf("Mastrogiovanni", "Quattrocchi"),
                rosa2 = listOf("Wojciechowski", "Domenicantonio"),
            )

        quadrante("q01-prima-del-telefono") {}
        quadrante("q02-mai-collegato", collegato = false) {}
        quadrante("q03-calcio-0-0") { viewModel.applyStateV2(calcio("0", "0", inCorso = false)) }
        quadrante("q04-calcio") { partitaDiCalcio() }
        quadrante("q05-calcio-largo") {
            viewModel.setTeamNames("Dinamo Mastrogiovanni", "Wanderers Montecatini")
            partitaDiCalcio("10", "12")
            viewModel.syncMatchTimer(104 * 60_000L + 48_000L, isRunning = false)
        }
        quadrante("q06-portiere-corre") {
            partitaDiCalcio()
            viewModel.setKeeperTimerState(KeeperTimerState.Running(134))
        }
        quadrante("q07-portiere-finito") {
            partitaDiCalcio()
            viewModel.setKeeperTimerState(KeeperTimerState.Finished)
        }
        quadrante("q08-calcio-chi") {
            partitaDiCalcio()
            metti("_finestraChi", WearViewModel.FinestraChi(1, "3–2"))
        }
        quadrante("q09-calcio-non-confermato") {
            partitaDiCalcio()
            viewModel.mostraTransitorio(Transitorio.NonConfermato)
        }
        quadrante("q10-calcio-attesa") {
            partitaDiCalcio()
            viewModel.mostraTransitorio(Transitorio.InAttesaDelTelefono)
        }
        quadrante("q11-calcio-scollegato", collegato = false) { partitaDiCalcio() }
        quadrante("q12-padel-inizio") {
            viewModel.applicaCoppie(corti)
            viewModel.applyStateV2(racchetta(emptyList()))
        }
        quadrante("q13-padel") {
            viewModel.applicaCoppie(corti)
            viewModel.applyStateV2(racchetta(meta))
        }
        quadrante("q14-padel-lunghi") {
            viewModel.setTeamNames("Mastrogiovanni/Quattrocchi", "Wojciechowski/Domenicantonio")
            viewModel.applicaCoppie(lunghi)
            viewModel.applyStateV2(racchetta(meta))
        }
        quadrante("q15-padel-serve") {
            viewModel.applicaCoppie(corti)
            viewModel.applyStateV2(racchetta(emptyList()))
            metti("_offertaServizio", true)
        }
        quadrante("q16-padel-finita") {
            viewModel.applicaCoppie(corti)
            viewModel.applyStateV2(racchetta(finita))
        }
        quadrante("q16b-padel-super") {
            viewModel.applicaCoppie(corti)
            viewModel.applyStateV2(racchetta(set(1) + set(2) + listOf(p1, p1, p2), finale = 10))
        }
        quadrante("q16c-padel-quinto-set") {
            viewModel.applicaCoppie(corti)
            viewModel.applyStateV2(racchetta(set(1) + set(2) + set(1) + set(2) + game(1) + p1, set = 5))
        }
        quadrante("q17-tennis-singolare") {
            viewModel.applyStateV2(racchetta(meta).copy(sportId = "tennis", sportLabel = "Tennis", servingSlot = 0))
        }
        quadrante("q18-ambient-calcio", ambient = true) {
            partitaDiCalcio("10", "12")
            viewModel.setKeeperTimerState(KeeperTimerState.Running(134))
        }
        quadrante("q18b-ambient-scaduto", ambient = true) {
            viewModel.applyStateV2(calcio())
            viewModel.syncMatchTimer(1_450_000L, true)
            viewModel.setKeeperTimerState(KeeperTimerState.Finished)
        }
        quadrante("q19-ambient-padel", ambient = true) {
            viewModel.applicaCoppie(corti)
            viewModel.applyStateV2(racchetta(meta))
        }
        quadrante("q20-ambient-finita", ambient = true) {
            viewModel.applicaCoppie(corti)
            viewModel.applyStateV2(racchetta(finita))
        }
        liste(corti, lunghi)
    }

    private fun liste(
        corti: CoppieDalTelefono,
        lunghi: CoppieDalTelefono,
    ) {
        val app = RuntimeEnvironment.getApplication()
        val it = cartella.startsWith("it")
        val arancio = app.getColor(R.color.team_side_1)
        val celeste = app.getColor(R.color.team_side_2)
        val calcio =
            InputMenu(
                inCoda = 0,
                collegato = true,
                partitaIniziata = false,
                haElencoSport = true,
                sport = sportNomi[0],
                risultato = "0–0",
                portiere = etichettaPortiere(app, 300),
            )
        lista("m1-menu-calcio-fermo", MenuActivity::class.java, MenuActivity.intent(app, calcio))
        val serve = app.getString(R.string.wear_serve_now, "BIA")
        val padel =
            calcio.copy(
                partitaIniziata = true,
                sport = sportNomi[1],
                risultato = "40–15",
                portiere = "",
                regola40 = if (it) "Vantaggi" else "Advantage",
                setDaGiocare = if (it) "2 set e super tie-break" else "2 sets and super tie-break",
                chiServe = serve,
            )

        fun squadre(c: CoppieDalTelefono) = listOf(SquadraInCampo("ROS/BIA", c.rosa1, arancio), SquadraInCampo("VER/NER", c.rosa2, celeste))
        lista("m2-menu-padel-in-corso", MenuActivity::class.java, MenuActivity.intent(app, padel, squadre(corti)))
        lista("m3-menu-lunghi-coda", MenuActivity::class.java, MenuActivity.intent(app, padel.copy(inCoda = 3), squadre(lunghi)))
        lista(
            "m4-menu-invito",
            MenuActivity::class.java,
            MenuActivity.intent(app, calcio.copy(collegato = false, haElencoSport = false, portiere = "", appTelefonoManca = true)),
        )

        fun scelta(
            titolo: String?,
            voci: List<String>,
            ora: String,
        ) = Intent(app, SportSelectionActivity::class.java).apply {
            titolo?.let { t -> putExtra(SportSelectionActivity.EXTRA_TITLE, t) }
            putExtra(SportSelectionActivity.EXTRA_IDS, ArrayList(voci))
            putExtra(SportSelectionActivity.EXTRA_LABELS, ArrayList(voci))
            putExtra(SportSelectionActivity.EXTRA_CURRENT, ora)
        }
        lista("s1-sport", SportSelectionActivity::class.java, scelta(null, sportNomi, sportNomi[1]))
        val durate = listOf(0L, 60L, 120L, 180L, 300L, 420L, 600L).map { s -> etichettaPortiere(app, s) }
        lista("s2-portiere", SportSelectionActivity::class.java, scelta(app.getString(R.string.wear_setting_keeper), durate, durate[4]))

        PlayerSelectionActivity.creaSync = { telefono(true) }
        val rosa =
            listOf("Rossi", "Mastrogiovanni Pierfrancesco", "Verdi", "Wojciechowski", "Neri")
                .mapIndexed { i, n -> PlayerData(i + 1, n, emptyList()) }
        lista("g1-marcatore", PlayerSelectionActivity::class.java, PlayerSelectionActivity.intent(app, 1, rosa, arancio, "3–2"))
        lista("g2-marcatore-2", PlayerSelectionActivity::class.java, PlayerSelectionActivity.intent(app, 2, rosa, celeste, "3–3"))

        fun servizio(
            c: CoppieDalTelefono,
            correzione: Boolean,
        ) = SceltaDelServizioActivity.intent(
            app,
            InputDelServizio(listOf("ROS/BIA", "VER/NER"), listOf(c.rosa1, c.rosa2), 1, listOf(1, 1), 1, correzione),
        )
        lista("v1-servizio", SceltaDelServizioActivity::class.java, servizio(corti, false))
        // La seconda domanda: chi serve per primo nella coppia scelta.
        val primo = Robolectric.buildActivity(SceltaDelServizioActivity::class.java, servizio(corti, false)).setup()
        primo
            .get()
            .findViewById<ViewGroup>(R.id.sport_voci)
            .getChildAt(0)
            .performClick()
        cattura(primo.get(), "v3-servizio-primo")
        primo.pause().stop().destroy()
        lista("v2-servizio-correggi-lunghi", SceltaDelServizioActivity::class.java, servizio(lunghi, true))

        ProssimaPartitaActivity.creaSync = { telefono(true) }
        val prossima =
            CoppieDalTelefono(
                numero = 2,
                giocatori = lunghi.rosa1 + corti.rosa2,
                base = "1,4/2,3",
                sigle = listOf("MAS/QUA", "VER/NER"),
                panchina = listOf("Gialli"),
                versione = 10L,
            )
        lista("p1-prossima", ProssimaPartitaActivity::class.java, ProssimaPartitaActivity.intent(app, prossima, arancio, celeste))
        // Un nome scelto per lo scambio.
        val scelta =
            Robolectric
                .buildActivity(
                    ProssimaPartitaActivity::class.java,
                    ProssimaPartitaActivity.intent(app, prossima, arancio, celeste),
                ).setup()
        scelta
            .get()
            .findViewById<ViewGroup>(R.id.prossima_coppia1)
            .getChildAt(0)
            .performClick()
        cattura(scelta.get(), "p2-prossima-scelta")
        scelta.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "it-w192dp-h192dp-round-notnight-xhdpi")
    fun itTondoPiccolo() = giro("it-tondo-192")

    @Test
    @Config(qualifiers = "it-w192dp-h192dp-round-notnight-xhdpi")
    fun itTondoPiccoloGrande() = giro("it-tondo-192-grande", 1.24f)

    @Test
    @Config(qualifiers = "it-w227dp-h227dp-round-notnight-xhdpi")
    fun itTondoGrande() = giro("it-tondo-227")

    @Test
    @Config(qualifiers = "en-w192dp-h192dp-round-notnight-xhdpi")
    fun enTondoPiccolo() = giro("en-tondo-192")

    @Test
    @Config(qualifiers = "en-w227dp-h227dp-round-notnight-xhdpi")
    fun enTondoGrandeGrande() = giro("en-tondo-227-grande", 1.24f)

    @Test
    @Config(qualifiers = "it-w180dp-h180dp-notround-notnight-xhdpi")
    fun itQuadrato() = giro("it-quadrato-180")

    @Test
    @Config(qualifiers = "en-w180dp-h180dp-notround-notnight-xhdpi")
    fun enQuadratoGrande() = giro("en-quadrato-180-grande", 1.24f)
}
