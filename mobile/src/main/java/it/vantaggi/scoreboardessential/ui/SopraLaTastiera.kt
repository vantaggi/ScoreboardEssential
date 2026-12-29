package it.vantaggi.scoreboardessential.ui

import android.app.Activity
import android.app.Dialog
import android.view.Gravity
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Tiene il dialogo sopra la tastiera anche quando `adjustResize` (tema dei dialoghi) non lo accorcia: visto sul
 * Pixel_9a riaprendo la tastiera a dialogo aperto. Se la tastiera ne copre ancora un pezzo, la finestra prende l'altezza
 * e il posto che restano fra la barra di stato e la tastiera; chiusa la tastiera torna com'era. Dove il sistema l'ha gia'
 * accorciata la parte coperta e' zero e non cambia niente.
 */
fun Dialog.restaSopraLaTastiera(activity: Activity) {
    val finestra = window ?: return
    ViewCompat.setOnApplyWindowInsetsListener(finestra.decorView) { decor, insets ->
        val coperto = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val misure = finestra.attributes
        if (coperto > 0 && decor.height > coperto) {
            val radice = activity.window.decorView
            val barra =
                ViewCompat
                    .getRootWindowInsets(radice)
                    ?.getInsets(WindowInsetsCompat.Type.statusBars())
                    ?.top ?: 0
            val posizione = IntArray(2)
            decor.getLocationOnScreen(posizione)
            val tastiera = posizione[1] + decor.height - coperto
            val (altezza, cima) = postoSopraLaTastiera(decor.height, spazio = tastiera - barra)
            misure.height = altezza
            misure.y = cima
            misure.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            finestra.attributes = misure
        } else if (!insets.isVisible(WindowInsetsCompat.Type.ime()) && misure.height != WindowManager.LayoutParams.WRAP_CONTENT) {
            misure.height = WindowManager.LayoutParams.WRAP_CONTENT
            misure.y = 0
            misure.gravity = Gravity.CENTER
            finestra.attributes = misure
        }
        ViewCompat.onApplyWindowInsets(decor, insets)
    }
}

/** L'altezza della finestra nello [spazio] libero e la sua distanza dalla barra di stato: centrata, come i dialoghi. */
internal fun postoSopraLaTastiera(
    altezza: Int,
    spazio: Int,
): Pair<Int, Int> {
    val nuova = minOf(altezza, spazio)
    return nuova to (spazio - nuova) / 2
}
