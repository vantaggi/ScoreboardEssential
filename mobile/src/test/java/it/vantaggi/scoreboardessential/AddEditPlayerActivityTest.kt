package it.vantaggi.scoreboardessential

import android.content.Intent
import android.os.Looper
import android.widget.EditText
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.checkbox.MaterialCheckBox
import it.vantaggi.scoreboardessential.database.AppDatabase
import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.database.Role
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AddEditPlayerActivityTest {
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        // Create in-memory database
        database =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                ).allowMainThreadQueries()
                .build()

        // Inject database into singleton using reflection
        setDatabaseInstance(database)
    }

    @After
    fun tearDown() {
        database.close()
        // Reset singleton
        setDatabaseInstance(null)
    }

    private fun setDatabaseInstance(instance: AppDatabase?) {
        try {
            // Try setting on AppDatabase class (static field)
            val instanceField = AppDatabase::class.java.getDeclaredField("instance")
            instanceField.isAccessible = true
            instanceField.set(null, instance)
        } catch (e: NoSuchFieldException) {
            // Fallback: try setting on Companion object
            val companionClass = AppDatabase.Companion::class.java
            val instanceField = companionClass.getDeclaredField("instance")
            instanceField.isAccessible = true
            // Companion object instance is needed if it's not static
            // But usually 'instance' inside companion is compiled to static on outer class or field on companion instance.
            // Accessing companion instance:
            val companionInstance = AppDatabase.Companion
            instanceField.set(companionInstance, instance)
        } catch (e: Exception) {
            throw RuntimeException("Failed to inject database mock", e)
        }
    }

    /** N7 di 04-transitions: un compito si chiude, non si torna indietro. Rosso se in alto c'e' ancora la freccia. */
    @Test
    fun `in alto c'e' Chiudi, non la freccia indietro`() {
        val activity =
            Robolectric
                .buildActivity(AddEditPlayerActivity::class.java)
                .setup()
                .get()
        val barra = activity.findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.toolbar)
        assertEquals("Close", barra.navigationContentDescription?.toString())
        barra.navigationIcon!!
        // Il tocco su Chiudi chiude la pagina, come prima la freccia.
        activity.onOptionsItemSelected(org.robolectric.fakes.RoboMenuItem(android.R.id.home))
        assertEquals(true, activity.isFinishing)
    }

    @Test
    fun savePlayer_withTooLongName_showsErrorAndDoesNotFinish() {
        val controller = Robolectric.buildActivity(AddEditPlayerActivity::class.java)
        val activity =
            controller
                .create()
                .start()
                .resume()
                .visible()
                .get()

        val nameInput = activity.findViewById<EditText>(R.id.player_name_input)

        // 31 chars
        val longName = "1234567890123456789012345678901"
        nameInput.setText(longName)

        // Trigger save using reflection
        val saveMethod = AddEditPlayerActivity::class.java.getDeclaredMethod("savePlayer")
        saveMethod.isAccessible = true
        saveMethod.invoke(activity)

        // Assert activity did NOT finish
        // Before fix: This assertion should fail because save proceeds and activity finishes
        assertEquals("Activity should not finish (save should fail)", false, activity.isFinishing)

        // L'errore e' sotto il campo, non in un toast, e il testo scritto resta dov'era
        val campo = activity.findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.player_name_layout)
        assertEquals("The name is too long: 30 characters at most.", campo.error?.toString())
        assertEquals(longName, nameInput.text.toString())
        assertEquals(
            "il bottone non e' partito",
            false,
            activity.findViewById<it.vantaggi.scoreboardessential.ui.ProgressButton>(R.id.save_player_button).isLoading,
        )
    }

    private fun aspetta(condizione: () -> Boolean) {
        repeat(100) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condizione()) return
            Thread.sleep(20)
        }
    }

    private fun ruoliScelti(activity: AddEditPlayerActivity): List<Int> =
        (activity.findViewById<RecyclerView>(R.id.roles_recycler_view).adapter as RoleSelectionAdapter).getSelectedRoleIds()

    /** Rosso se dopo la rotazione tornano il nome e i ruoli salvati al posto di quelli a meta'. */
    @Test
    fun `la rotazione tiene il nome scritto e i ruoli scelti`() {
        val id =
            runBlocking {
                database.playerDao().insertRole(Role(roleId = 1, name = "Portiere", category = "PORTA"))
                database.playerDao().insertRole(Role(roleId = 2, name = "Libero", category = "DIFESA"))
                database.playerDao().insert(Player(playerName = "Mario", appearances = 0, goals = 0)).toInt()
            }
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), AddEditPlayerActivity::class.java)
                .putExtra(AddEditPlayerActivity.EXTRA_PLAYER_ID, id)
                .putExtra(AddEditPlayerActivity.EXTRA_PLAYER_NAME, "Mario")
                .putIntegerArrayListExtra(AddEditPlayerActivity.EXTRA_SELECTED_ROLES, arrayListOf(1))
        val controller = Robolectric.buildActivity(AddEditPlayerActivity::class.java, intent).setup()
        val prima = controller.get()
        val righe = prima.findViewById<RecyclerView>(R.id.roles_recycler_view)
        aspetta { prima.findViewById<EditText>(R.id.player_name_input).text.isNotEmpty() && righe.adapter!!.itemCount == 4 }
        prima.findViewById<EditText>(R.id.player_name_input).setText("Mario Rossi")
        val libero = (0 until 4).first { righe.adapter!!.getItemViewType(it) == 1 && nomeDelRuolo(righe, it) == "Sweeper" }
        riga(righe, libero).isChecked = true
        assertEquals(setOf(1, 2), ruoliScelti(prima).toSet())

        controller.recreate()

        val dopo = controller.get()
        aspetta { dopo.findViewById<RecyclerView>(R.id.roles_recycler_view).adapter!!.itemCount == 4 }
        aspetta { false }
        assertEquals("Mario Rossi", dopo.findViewById<EditText>(R.id.player_name_input).text.toString())
        assertEquals(setOf(1, 2), ruoliScelti(dopo).toSet())
    }

    private fun riga(
        righe: RecyclerView,
        posizione: Int,
    ): MaterialCheckBox {
        val adapter = righe.adapter!!
        val holder = adapter.createViewHolder(righe, adapter.getItemViewType(posizione))
        adapter.bindViewHolder(holder, posizione)
        return holder.itemView.findViewById(R.id.role_checkbox)
    }

    private fun nomeDelRuolo(
        righe: RecyclerView,
        posizione: Int,
    ) = riga(righe, posizione).text.toString()

    /** Rosso se la riga riciclata tiene l'ascoltatore di prima: scorrendo, i ruoli scelti si toglievano da soli. */
    @Test
    fun `una riga riciclata non toglie il ruolo che mostrava prima`() {
        val contesto = android.view.ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_ScoreboardEssential)
        val adapter = RoleSelectionAdapter { _, _ -> }
        adapter.submitList(listOf(Role(1, "Libero", "DIFESA"), Role(2, "Terzino Destro", "DIFESA")), listOf(1))
        val holder = adapter.onCreateViewHolder(android.widget.FrameLayout(contesto), adapter.getItemViewType(1))
        adapter.onBindViewHolder(holder, 1)

        adapter.onBindViewHolder(holder, 2)

        assertEquals(listOf(1), adapter.getSelectedRoleIds())
    }
}
