"""Compone le immagini della scheda di Google Play dalle catture di scripts/scheda-play.sh.

Scrive docs/play/: icona 512, immagine in evidenza 1024x500 (senza trasparenza) e, per lingua,
schermate del telefono 1080x1920 (9:16) e dell'orologio 1:1 senza cornice ne' testo, come chiede
Google per Wear OS. Dati finti.
"""
from PIL import Image, ImageDraw

from componi import CANVAS, POLSO, RADICE, TEL, TESTO, TESTO2, inter, orologio, telefono

OUT = RADICE / "docs/play"

SCHERMATE = [
    ("telefono-copertina", "Il punteggio a colpo d'occhio", "The score at a glance"),
    ("calcio", "Calcio con cronometro e portiere", "Football with match and keeper timers"),
    ("cronaca-1", "La partita, punto per punto", "The match, point by point"),
    ("cronaca-3", "Servizio, tempi e momenti chiave", "Serve, times and key moments"),
    ("storico", "Tutte le partite giocate", "Every match you played"),
    ("statistiche", "Le vittorie di ogni giocatore", "Wins for every player"),
]
COPERTINA = {
    "it": ("Segna dal polso.", ["Il telefono segue.", "Padel, tennis e calcio."]),
    "en": ("Score from the wrist.", ["The phone follows.", "Padel, tennis and football."]),
}


def carattere(d, testo, peso, misura, largo):
    """Il corpo piu' grande, fino a misura, che sta in largo."""
    while d.textlength(testo, font=inter(peso, misura)) > largo:
        misura -= 2
    return inter(peso, misura)


def schermata(cattura, titolo, dove, W=1080, H=1920):
    tela = Image.new("RGB", (W, H), CANVAS)
    d = ImageDraw.Draw(tela)
    f = carattere(d, titolo, 600, 64, W - 120)
    d.text((W / 2, 130), titolo, font=f, fill=TESTO, anchor="mm")
    # Il telefono intero, sotto il titolo.
    im = Image.open(cattura)
    alto = H - 250 - 60
    largo = round((alto - 50) * im.width / im.height)
    t = telefono(cattura, largo)
    tela.paste(t, ((W - t.width) // 2, 250), t)
    tela.save(dove, optimize=True)


def evidenza(lingua, dove, W=1024, H=500):
    titolo, righe = COPERTINA[lingua]
    tela = Image.new("RGB", (W, H), CANVAS)
    d = ImageDraw.Draw(tela)
    d.text((64, 150), titolo, font=carattere(d, titolo, 600, 56, 520), fill=TESTO)
    for i, riga in enumerate(righe):
        d.text((64, 236 + i * 42), riga, font=inter(400, 30), fill=TESTO2)
    o = orologio(POLSO / lingua / "polso-tondo-copertina.png", 340)
    tela.paste(o, (W - o.width - 50, (H - o.height) // 2), o)
    tela.save(dove, optimize=True)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    Image.open(TEL / "it/icona.png").convert("RGBA").save(OUT / "icona-512.png", optimize=True)
    for lingua in ("it", "en"):
        cartella = OUT / lingua
        cartella.mkdir(exist_ok=True)
        evidenza(lingua, cartella / "immagine-in-evidenza.png")
        for n, (nome, it, en) in enumerate(SCHERMATE, 1):
            schermata(TEL / lingua / f"{nome}.png", it if lingua == "it" else en, cartella / f"telefono-{n}.png")
        for n, nome in enumerate(("polso-tondo-copertina", "polso-quadrato-copertina"), 1):
            im = Image.open(POLSO / lingua / f"{nome}.png").convert("RGBA")
            nero = Image.new("RGB", im.size, (0, 0, 0))
            nero.paste(im, (0, 0), im)
            nero.save(cartella / f"orologio-{n}.png", optimize=True)


if __name__ == "__main__":
    main()
