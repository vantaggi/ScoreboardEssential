package it.vantaggi.scoreboardessential

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import it.vantaggi.scoreboardessential.database.PadelEliteLink
import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.database.Role
import it.vantaggi.scoreboardessential.repository.PlayerRepository
import it.vantaggi.scoreboardessential.utils.testoPiano
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class SortOrder {
    NAME_ASC,
    GOALS_DESC,
    APPEARANCES_DESC,
}

class PlayersManagementViewModel(
    application: Application,
    private val playerRepository: PlayerRepository,
) : AndroidViewModel(application) {
    private val _players = MutableStateFlow<List<PlayerWithRoles>>(emptyList())
    val players: StateFlow<List<PlayerWithRoles>> = _players.asStateFlow()

    private val _caricati = MutableStateFlow(false)

    /** Vero da quando il database ha risposto: prima l'elenco vuoto non vuol dire «nessun giocatore». */
    val caricati: StateFlow<Boolean> = _caricati.asStateFlow()

    private val _allRoles = MutableStateFlow<List<Role>>(emptyList())
    val allRoles: StateFlow<List<Role>> = _allRoles.asStateFlow()

    // Holds the ID of the currently selected role for filtering, or null if no filter is active.
    private val _selectedRoleFilter = MutableStateFlow<Int?>(null)
    val selectedRoleFilter: StateFlow<Int?> = _selectedRoleFilter.asStateFlow()

    private var currentSortOrder = SortOrder.NAME_ASC

    /** L'ordine in uso: il menu mette la spunta su questo. */
    val sortOrder: SortOrder get() = currentSortOrder
    private var allPlayersInternal: List<PlayerWithRoles> = emptyList()

    init {
        loadPlayersAndRoles()
    }

    private fun loadPlayersAndRoles() {
        viewModelScope.launch {
            playerRepository.allPlayers.collect { playersList ->
                allPlayersInternal = playersList
                applyFiltersAndSorting()
                _caricati.value = true
            }
        }
        // Aggiungi questo nuovo blocco di raccolta per i ruoli
        viewModelScope.launch {
            playerRepository.allRoles.collect { rolesList ->
                _allRoles.value = rolesList
            }
        }
    }

    private fun applyFiltersAndSorting() {
        var filteredList = allPlayersInternal

        // Apply role filter if one is selected
        _selectedRoleFilter.value?.let { roleId ->
            filteredList =
                filteredList.filter { playerWithRoles ->
                    playerWithRoles.roles.any { it.roleId == roleId }
                }
        }

        // Apply sorting (existing logic)
        val sortedList =
            when (currentSortOrder) {
                SortOrder.NAME_ASC -> filteredList.sortedBy { it.player.playerName.lowercase() }
                SortOrder.GOALS_DESC -> filteredList.sortedByDescending { it.player.goals }
                SortOrder.APPEARANCES_DESC -> filteredList.sortedByDescending { partiteDi(it.player) }
            }
        _players.value = sortedList
    }

    /**
     * Le partite giocate nello sport in uso, per giocatore, dallo storico. Null finche' non sono
     * arrivate: vale allora il totale della colonna, che somma tutti gli sport.
     */
    private var partitePerGiocatore: Map<Int, Int>? = null

    fun setPartite(partite: Map<Int, Int>) {
        partitePerGiocatore = partite
        applyFiltersAndSorting()
    }

    private fun partiteDi(player: Player): Int = partitePerGiocatore?.let { it[player.playerId] ?: 0 } ?: player.appearances

    fun setRoleFilter(roleId: Int?) {
        _selectedRoleFilter.value = roleId
        applyFiltersAndSorting()
    }

    fun createPlayer(
        name: String,
        roleIds: List<Int>,
    ) {
        viewModelScope.launch {
            val player =
                Player(
                    playerName = name,
                    appearances = 0,
                    goals = 0,
                )
            playerRepository.insertPlayerWithRoles(player, roleIds)
        }
    }

    fun updatePlayer(
        player: Player,
        roleIds: List<Int>,
    ) {
        viewModelScope.launch {
            playerRepository.updatePlayerWithRoles(player, roleIds)
        }
    }

    fun getPlayer(playerId: Long): Flow<PlayerWithRoles?> = playerRepository.getPlayerWithRoles(playerId)

    /** I collegamenti a Padel Elite dei giocatori appena cancellati, per rimetterli se l'utente annulla (R-1). */
    private val removedLinks = mutableMapOf<Int, List<PadelEliteLink>>()

    fun deletePlayer(playerWithRoles: PlayerWithRoles) {
        viewModelScope.launch {
            // La cancellazione porta via i collegamenti (CASCADE): si leggono prima.
            removedLinks[playerWithRoles.player.playerId] = playerRepository.linksOf(playerWithRoles.player.playerId)
            playerRepository.deletePlayer(playerWithRoles.player)
        }
    }

    fun restorePlayer(
        player: Player,
        roleIds: List<Int>,
    ) {
        viewModelScope.launch {
            playerRepository.restorePlayer(player, roleIds, removedLinks.remove(player.playerId).orEmpty())
        }
    }

    fun sortByName() {
        currentSortOrder = SortOrder.NAME_ASC
        applyFiltersAndSorting()
    }

    fun sortByGoals() {
        currentSortOrder = SortOrder.GOALS_DESC
        applyFiltersAndSorting()
    }

    fun sortByAppearances() {
        currentSortOrder = SortOrder.APPEARANCES_DESC
        applyFiltersAndSorting()
    }

    /**
     * Gol a zero; i ruoli restano quelli che sono, e le partite anche: si contano dallo storico, sport
     * per sport. Sospesa: Modifica giocatore aspetta la scrittura prima di dire "Gol azzerati".
     */
    suspend fun resetStats(playerWithRoles: PlayerWithRoles) {
        playerRepository.updatePlayerWithRoles(
            playerWithRoles.player.copy(goals = 0),
            playerWithRoles.roles.map { it.roleId },
        )
    }

    companion object {
        /**
         * La ricerca dell'elenco (passo 6b): il nome, senza badare a maiuscole e accenti, e nel calcio
         * anche il ruolo. Vuota, l'elenco resta intero.
         */
        fun cerca(
            giocatori: List<PlayerWithRoles>,
            testo: String,
            conRuoli: Boolean,
            nomeDelRuolo: (String) -> String = { it },
        ): List<PlayerWithRoles> {
            val chiave = testoPiano(testo.trim())
            if (chiave.isEmpty()) return giocatori
            return giocatori.filter { giocatore ->
                testoPiano(giocatore.player.playerName).contains(chiave) ||
                    (conRuoli && giocatore.roles.any { testoPiano(nomeDelRuolo(it.name)).contains(chiave) })
            }
        }
    }
}
