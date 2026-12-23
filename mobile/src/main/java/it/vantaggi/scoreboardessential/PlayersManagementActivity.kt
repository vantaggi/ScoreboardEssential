package it.vantaggi.scoreboardessential

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import it.vantaggi.scoreboardessential.database.AppDatabase
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.database.Role
import it.vantaggi.scoreboardessential.database.playedIn
import it.vantaggi.scoreboardessential.repository.PlayerRepository
import it.vantaggi.scoreboardessential.ui.EmptyStateView
import it.vantaggi.scoreboardessential.ui.InsetDividerDecoration
import it.vantaggi.scoreboardessential.ui.statistics.StatisticsViewModel
import it.vantaggi.scoreboardessential.utils.RoleUtils
import it.vantaggi.scoreboardessential.views.PlayersManagementViewModelFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class PlayersManagementActivity : AppCompatActivity() {
    private lateinit var viewModel: PlayersManagementViewModel
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: PlayersManagementAdapter
    private lateinit var fab: ExtendedFloatingActionButton
    private lateinit var emptyState: EmptyStateView
    private lateinit var playersGroup: View
    private lateinit var rolesFilterChipGroup: ChipGroup
    private lateinit var rolesFilter: View
    private lateinit var searchLayout: View
    private var searchQuery: String = ""

    // L'ultimo elenco arrivato dal ViewModel: la ricerca lo rifiltra senza aprire un'altra raccolta.
    private var ultimi: List<PlayerWithRoles> = emptyList()
    private var ciSonoRuoli = false

    /**
     * Lo sport attivo conta i gol (il calcio): solo allora ci sono gol, ruoli e i loro filtri. Si legge
     * all'apertura; fino ad allora vale il calcio, com'era la schermata.
     */
    private var contaIGol = true

    private val addEditPlayerResultLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                val playerName = data?.getStringExtra(AddEditPlayerActivity.EXTRA_PLAYER_NAME)
                val selectedRoleIds = data?.getIntegerArrayListExtra(AddEditPlayerActivity.EXTRA_SELECTED_ROLES)
                val playerId = data?.getIntExtra(AddEditPlayerActivity.EXTRA_PLAYER_ID, -1)

                if (playerName != null && selectedRoleIds != null) {
                    if (playerId != null && playerId != -1) {
                        // Editing existing player
                        lifecycleScope.launch {
                            val playerToUpdate = viewModel.getPlayer(playerId.toLong()).first()
                            playerToUpdate?.let {
                                val updatedPlayer = it.player.copy(playerName = playerName)
                                viewModel.updatePlayer(updatedPlayer, selectedRoleIds)
                            }
                        }
                    } else {
                        // Adding new player
                        viewModel.createPlayer(playerName, selectedRoleIds)
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_players_management)

        // Setup ViewModel using the factory
        val database = AppDatabase.getDatabase(application)
        val playerDao = database.playerDao()
        val playerRepository = PlayerRepository(playerDao, database.padelEliteLinkDao())
        val factory = PlayersManagementViewModelFactory(application, playerRepository)
        viewModel = ViewModelProvider(this, factory).get(PlayersManagementViewModel::class.java)

        setSupportActionBar(findViewById(R.id.toolbar))
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            title = getString(R.string.title_manage_players)
        }

        initViews()
        setupRecyclerView()
        observeViewModel()
        setupSwipeToDelete()

        lifecycleScope.launch {
            val sportId = (application as ScoreboardEssentialApplication).matchSettingsRepository.getActiveSport()
            mostraLoSport(StatisticsViewModel.contaIGol(sportId))
            // Le partite sono quelle dello sport in uso, dallo storico: la colonna del giocatore le somma tutte.
            database.matchDao().getPlayerSportCounts().collect { conteggi ->
                val partite = conteggi.playedIn(sportId)
                viewModel.setPartite(partite)
                adapter.partite = partite
            }
        }
    }

    /** Fuori dal calcio niente gol e niente ruoli: ne' in riga, ne' nei filtri, ne' nell'ordine. */
    private fun mostraLoSport(gol: Boolean) {
        contaIGol = gol
        adapter.contaIGol = gol
        ciSonoRuoli = viewModel.allRoles.value.isNotEmpty()
        if (!gol) {
            viewModel.setRoleFilter(null)
            if (viewModel.sortOrder == SortOrder.GOALS_DESC) viewModel.sortByName()
        }
        invalidateOptionsMenu()
        mostra()
    }

    private fun initViews() {
        recyclerView = findViewById(R.id.players_recyclerview)
        fab = findViewById(R.id.add_player_fab)
        emptyState = findViewById(R.id.empty_state)
        playersGroup = findViewById(R.id.players_group)
        rolesFilterChipGroup = findViewById(R.id.roles_filter_chip_group)
        rolesFilter = findViewById(R.id.roles_filter_scrollview)
        searchLayout = findViewById(R.id.players_search_layout)
        findViewById<TextInputEditText>(R.id.players_search_edit).doAfterTextChanged { testo ->
            searchQuery = testo?.toString().orEmpty()
            mostra()
        }
        fab.setOnClickListener { apriNuovoGiocatore() }
        // Lo stato vuoto offre la stessa strada: il FAB si nasconde quando c'e' il bottone, un primario solo.
        emptyState.actionButton.setOnClickListener { apriNuovoGiocatore() }
    }

    private fun apriNuovoGiocatore() {
        CreatePlayerDialogFragment().show(supportFragmentManager, "CreatePlayerDialog")
    }

    private fun setupRecyclerView() {
        adapter =
            PlayersManagementAdapter(
                onPlayerClick = { playerWithRoles ->
                    val intent =
                        Intent(this, AddEditPlayerActivity::class.java).apply {
                            putExtra(AddEditPlayerActivity.EXTRA_PLAYER_ID, playerWithRoles.player.playerId)
                            putIntegerArrayListExtra(
                                AddEditPlayerActivity.EXTRA_SELECTED_ROLES,
                                ArrayList(playerWithRoles.roles.map { it.roleId }),
                            )
                        }
                    addEditPlayerResultLauncher.launch(intent)
                },
                contaIGol = contaIGol,
                onElimina = ::elimina,
            )
        recyclerView.adapter = adapter
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.addItemDecoration(InsetDividerDecoration(this))
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            viewModel.players.collect { players ->
                ultimi = players
                mostra()
            }
        }

        lifecycleScope.launch { viewModel.caricati.collect { mostra() } }

        lifecycleScope.launch {
            viewModel.allRoles.collect { roles ->
                setupRoleFilterChips(roles)
                ciSonoRuoli = roles.isNotEmpty()
                mostra()
            }
        }
    }

    /** L'elenco filtrato dalla ricerca, o lo stato vuoto. */
    private fun mostra() {
        if (!viewModel.caricati.value) return
        val trovati = PlayersManagementViewModel.cerca(ultimi, searchQuery, conRuoli = contaIGol) { RoleUtils.nome(this, it) }
        adapter.submitList(trovati)
        mostraElencoOVuoto(trovati.isEmpty())
    }

    /**
     * Elenco o stato vuoto. Vuoto per due motivi diversi: non c'e' nessun giocatore (si offre di
     * aggiungerne uno) oppure la ricerca o il filtro del ruolo non trovano niente (si dice di cambiarli).
     */
    private fun mostraElencoOVuoto(vuoto: Boolean) {
        playersGroup.visibility = if (vuoto) View.GONE else View.VISIBLE
        emptyState.visibility = if (vuoto) View.VISIBLE else View.GONE
        val filtrato = searchQuery.isNotEmpty() || viewModel.selectedRoleFilter.value != null
        if (filtrato) {
            emptyState.setMessage(getString(R.string.no_players_found), getString(R.string.no_players_found_hint))
        } else {
            emptyState.setMessage(getString(R.string.no_players_yet), getString(R.string.no_players_hint))
        }
        emptyState.actionButton.visibility = if (filtrato) View.GONE else View.VISIBLE
        // Senza nessun giocatore non c'e' niente da cercare ne' da filtrare: resta solo la strada per aggiungerne.
        val nessuno = vuoto && !filtrato
        searchLayout.visibility = if (nessuno) View.GONE else View.VISIBLE
        rolesFilter.visibility = if (!nessuno && contaIGol && ciSonoRuoli) View.VISIBLE else View.GONE
        // Un primario per volta: con lo stato vuoto e il suo bottone, il FAB sta nascosto.
        if (nessuno) fab.hide() else fab.show()
    }

    private fun setupRoleFilterChips(roles: List<Role>) {
        // Prima di svuotare: togliere il chip scelto vale come «nessuna scelta», e azzerava il filtro.
        rolesFilterChipGroup.setOnCheckedStateChangeListener(null)
        rolesFilterChipGroup.removeAllViews()

        val inflater = layoutInflater

        // Add "All" chip
        val allChip =
            (inflater.inflate(R.layout.item_chip_filter, rolesFilterChipGroup, false) as Chip).apply {
                text = getString(R.string.filter_all)
                id = View.generateViewId()
                isCheckable = true
                // Dopo una rotazione il filtro resta nel ViewModel: la spunta va sul suo, non sempre su «Tutti».
                isChecked = viewModel.selectedRoleFilter.value == null
            }
        rolesFilterChipGroup.addView(allChip)

        // Add role chips
        roles.forEach { role ->
            val chip =
                (inflater.inflate(R.layout.item_chip_filter, rolesFilterChipGroup, false) as Chip).apply {
                    text = RoleUtils.nome(this@PlayersManagementActivity, role.name)
                    id = View.generateViewId()
                    tag = role.roleId
                    isCheckable = true
                    isChecked = viewModel.selectedRoleFilter.value == role.roleId
                }
            rolesFilterChipGroup.addView(chip)
        }

        rolesFilterChipGroup.setOnCheckedStateChangeListener { group, checkedIds ->
            val checkedId = checkedIds.firstOrNull()
            if (checkedId == null) {
                viewModel.setRoleFilter(null)
                return@setOnCheckedStateChangeListener
            }

            val chip = group.findViewById<Chip>(checkedId)
            if (chip != null) {
                val roleId = if (chip.text == getString(R.string.filter_all)) null else chip.tag as? Int
                viewModel.setRoleFilter(roleId)
            } else {
                viewModel.setRoleFilter(null)
            }
        }
    }

    private fun setupSwipeToDelete() {
        val swipeHandler =
            object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
                override fun onMove(
                    r: RecyclerView,
                    v: RecyclerView.ViewHolder,
                    t: RecyclerView.ViewHolder,
                ): Boolean = false

                override fun onSwiped(
                    viewHolder: RecyclerView.ViewHolder,
                    direction: Int,
                ) {
                    // La riga puo' essere uscita dall'elenco mentre lo scorrimento finiva: non c'e' piu' niente da togliere.
                    adapter.currentList.getOrNull(viewHolder.adapterPosition)?.let(::elimina)
                }
            }
        ItemTouchHelper(swipeHandler).attachToRecyclerView(recyclerView)
    }

    /** Elimina un giocatore, con Annulla: lo scorrimento della riga e l'azione «Elimina» di TalkBack. */
    private fun elimina(playerWithRoles: PlayerWithRoles) {
        viewModel.deletePlayer(playerWithRoles)
        Snackbar
            .make(
                recyclerView,
                getString(R.string.player_deleted_named, playerWithRoles.player.playerName),
                Snackbar.LENGTH_LONG,
            ).setAction(R.string.undo) {
                viewModel.restorePlayer(playerWithRoles.player, playerWithRoles.roles.map { it.roleId })
            }.show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_players_management, menu)
        return true
    }

    /** La spunta sull'ordine in uso; "Per gol" solo dove si contano i gol. */
    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_sort_goals)?.isVisible = contaIGol
        val attivo =
            when (viewModel.sortOrder) {
                SortOrder.NAME_ASC -> R.id.action_sort_name
                SortOrder.GOALS_DESC -> R.id.action_sort_goals
                SortOrder.APPEARANCES_DESC -> R.id.action_sort_appearances
            }
        menu.findItem(attivo)?.isChecked = true
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        when (item.itemId) {
            android.R.id.home -> {
                finish()
                true
            }

            R.id.action_sort_name -> {
                viewModel.sortByName()
                item.isChecked = true
                true
            }

            R.id.action_sort_goals -> {
                viewModel.sortByGoals()
                item.isChecked = true
                true
            }

            R.id.action_sort_appearances -> {
                viewModel.sortByAppearances()
                item.isChecked = true
                true
            }

            else -> {
                super.onOptionsItemSelected(item)
            }
        }
}
