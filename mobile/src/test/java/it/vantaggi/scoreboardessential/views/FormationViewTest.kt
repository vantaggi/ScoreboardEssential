package it.vantaggi.scoreboardessential.views

import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.LayerDrawable
import android.view.ContextThemeWrapper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.domain.models.Formation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class FormationViewTest {
    @Test
    fun setFormation_addsCorrectNumberOfChildViews() {
        // Use a themed context so Material components work
        val appCtx = ApplicationProvider.getApplicationContext<Context>()
        val context = ContextThemeWrapper(appCtx, R.style.Theme_ScoreboardEssential)

        val view = FormationView(context)

        // Set size so updateViews doesn't return early
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1500, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1000, 1500)

        val p1 = PlayerWithRoles(Player(1, "GK", 0, 0), emptyList())
        val p2 = PlayerWithRoles(Player(2, "DEF", 0, 0), emptyList())

        val formation =
            Formation(
                goalkeeper = listOf(p1),
                defenders = listOf(p2),
                midfielders = emptyList(),
                forwards = emptyList(),
            )

        view.setFormation(formation)

        // Expected: 1 GK + 1 DEF = 2 children
        assertEquals(2, view.childCount)
    }

    /** Rosso se i segnaposto si coprono: il difensore stava sul portiere, e i nomi lunghi uno sull'altro. */
    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `i segnaposto non si coprono e restano dentro il campo`() {
        val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext<Context>(), R.style.Theme_ScoreboardEssential)
        val view = FormationView(context)

        fun g(id: Int) = PlayerWithRoles(Player(id, "Massimiliano Santangelo $id", 0, 0), emptyList())
        view.setFormation(Formation(listOf(g(1)), listOf(g(2), g(3)), listOf(g(4), g(5)), listOf(g(6))))
        // Due giri: il campo si riempie quando ha una misura.
        repeat(2) {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(280, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        }

        val posti = (0 until view.childCount).map { i -> Rect().also { view.getChildAt(i).getHitRect(it) } }
        assertEquals(6, posti.size)
        posti.forEachIndexed { i, a ->
            assertTrue("$a esce dal campo", Rect(0, 0, view.width, view.height).contains(a))
            posti.drop(i + 1).forEach { b -> assertFalse("$a copre $b", Rect.intersects(a, b)) }
        }
    }

    /** Rosso se il cerchio di centrocampo resta quando le fasce si toccano: passava dietro due nomi. */
    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `il cerchio di centrocampo c'e' solo se non tocca i segnaposto`() {
        fun opacitaDelCerchio(larghezza: Int): Int {
            val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext<Context>(), R.style.Theme_ScoreboardEssential)
            val view = FormationView(context)
            view.setFormation(
                Formation(listOf(PlayerWithRoles(Player(1, "Mario", 0, 0), emptyList())), emptyList(), emptyList(), emptyList()),
            )
            view.measure(
                View.MeasureSpec.makeMeasureSpec(larghezza, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            return (view.background as LayerDrawable).findDrawableByLayerId(R.id.cerchio_di_centrocampo).alpha
        }
        assertEquals("due campi affiancati", 0, opacitaDelCerchio(320))
        assertEquals("un campo largo", 255, opacitaDelCerchio(1000))
    }
}
