package it.vantaggi.scoreboardessential.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.skydoves.colorpickerview.ColorPickerView
import com.skydoves.colorpickerview.listeners.ColorEnvelopeListener
import com.skydoves.colorpickerview.sliders.BrightnessSlideBar
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.cartelli.Cartelli

/** Il foglio appeso di `view_foglio_squadra`: il nome e il colore come staranno in partita. */
fun View.mostraIlFoglio(
    nome: String,
    colore: Int,
    lato: Int,
) {
    val foglio = findViewById<TextView>(R.id.foglio_nome)
    val cartelli = Cartelli(foglio.context)
    foglio.background = cartelli.foglioAppeso(colore, lato)
    foglio.setTextColor(cartelli.inchiostroDelTesto(colore))
    foglio.text = nome
}

/**
 * La scelta del colore di una squadra: il foglio che cambia, gli otto colori e dietro «Altro colore» la ruota.
 * [allaScelta] riceve il colore solo quando lo si conferma.
 */
fun Context.scegliIlColore(
    lato: Int,
    nome: String,
    attuale: Int,
    altro: Int?,
    allaScelta: (Int) -> Unit,
) {
    val vista = LayoutInflater.from(this).inflate(R.layout.dialog_team_palette, null)
    val tavolozza = vista.findViewById<TavolozzaDiSquadra>(R.id.tavolozza)
    // Un colore della ruota fuori dalla tavolozza non ha casella segnata: «Usa» lo conferma com'e'.
    var scelto = attuale

    fun mostra() {
        vista.mostraIlFoglio(nome, scelto, lato)
        tavolozza.mostra(lato, scelto, altro)
    }
    tavolozza.quandoSiSceglie {
        scelto = it
        mostra()
    }
    mostra()
    val dialogo =
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.choose_team_color, lato))
            .setView(vista)
            .setPositiveButton(R.string.team_color_use) { _, _ -> allaScelta(scelto) }
            .setNegativeButton(R.string.cancel, null)
            .create()
    vista.findViewById<View>(R.id.team_color_other_button).setOnClickListener {
        dialogo.dismiss()
        apriLaRuota(lato, nome, scelto, allaScelta)
    }
    dialogo.show()
}

/** La ruota di tutti i colori, dietro «Altro colore». */
fun Context.apriLaRuota(
    lato: Int,
    nome: String,
    attuale: Int,
    allaScelta: (Int) -> Unit,
) {
    val vista = LayoutInflater.from(this).inflate(R.layout.dialog_color_picker, null)
    val ruota = vista.findViewById<ColorPickerView>(R.id.colorPickerView)
    ruota.attachBrightnessSlider(vista.findViewById<BrightnessSlideBar>(R.id.brightnessSlide))

    // Il foglio parte dal colore attuale e segue la ruota a ogni movimento.
    vista.mostraIlFoglio(nome, attuale, lato)
    ruota.setColorListener(ColorEnvelopeListener { scelta, _ -> vista.mostraIlFoglio(nome, scelta.color, lato) })
    // Senza un colore di partenza la ruota, alla prima misura, sceglie il centro e manda il bianco al listener:
    // foglio e colore salvato partirebbero da bianco, non dalla squadra.
    ruota.setInitialColor(attuale)

    MaterialAlertDialogBuilder(this)
        .setTitle(getString(R.string.choose_team_color, lato))
        .setView(vista)
        .setPositiveButton(R.string.team_color_use) { _, _ -> allaScelta(ruota.color) }
        .setNegativeButton(R.string.cancel, null)
        .show()
}
