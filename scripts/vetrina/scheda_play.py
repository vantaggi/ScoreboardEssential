"""Compone le immagini della scheda di Google Play dalle catture di scripts/scheda-play.sh.

Scrive docs/play/: icona 512, immagine in evidenza 1024x500 (senza trasparenza) e, per lingua,
schermate del telefono 1080x1920 (9:16) e dell'orologio 1:1 senza cornice ne' testo, come chiede
Google per Wear OS. Dati finti.
"""
from PIL import Image, ImageDraw

from componi import CANVAS, POLSO, RADICE, TEL, TESTO, anton, orologio, telefono

OUT = RADICE / "docs/play"

# Nessuno sport davanti agli altri (Cioti, 23 dicembre 2026): si seguono nell'ordine dell'app,
# calcio, padel, tennis, sul telefono, al polso e nell'immagine in evidenza.
QUADRANTI = ("polso-tondo-calcio", "polso-tondo-copertina", "polso-tondo-tennis")
SCHERMATE = [
    ("calcio", "Calcio: gol, tempo e portiere", "Football: goals, time and keeper"),
    ("telefono-copertina", "Padel: punti, game e servizio", "Padel: points, games and serve"),
    ("tennis", "Tennis: set e vantaggi", "Tennis: sets and advantages"),
    ("cronaca-1", "La partita, game per game", "The match, game by game"),
    ("storico", "Tutte le partite giocate", "Every match you played"),
    ("nuova-partita", "Squadre e regole, poi si gioca", "Teams and rules, then play"),
]
COPERTINA = {
    "it": ("Segna dal polso.", "Il telefono segue."),
    "en": ("Score from the wrist.", "The phone follows."),
}
SPORT = {"it": ("Calcio", "Padel", "Tennis"), "en": ("Football", "Padel", "Tennis")}


# I due fogli del tabellone, coi colori predefiniti delle squadre (team_side_1, team_side_2).
LATO1 = (0xFF, 0x8A, 0x1F)
LATO2 = (0x86, 0xCD, 0xF2)


def carattere(d, testo, misura, largo):
    """Il corpo piu' grande, fino a misura, che sta in largo."""
    while d.textlength(testo, font=anton(misura)) > largo:
        misura -= 2
    return anton(misura)


def schermata(cattura, titolo, dove, W=1080, H=1920):
    tela = Image.new("RGB", (W, H), CANVAS)
    d = ImageDraw.Draw(tela)
    f = carattere(d, titolo, 72, W - 120)
    d.text((W / 2, 130), titolo, font=f, fill=TESTO, anchor="mm")
    # Il telefono intero, sotto il titolo.
    im = Image.open(cattura)
    alto = H - 250 - 60
    largo = round((alto - 50) * im.width / im.height)
    t = telefono(cattura, largo)
    tela.paste(t, ((W - t.width) // 2, 250), t)
    tela.save(dove, optimize=True)


def evidenza(lingua, dove, W=1024, H=500):
    """La frase sui due fogli del tabellone e sotto i tre sport sul quadrante, uno per parte."""
    tela = Image.new("RGB", (W, H), CANVAS)
    d = ImageDraw.Draw(tela)
    meta, aria, basso = W // 2, 6, 132
    fogli = [(0, meta - aria, LATO1), (meta + aria, W, LATO2)]
    misura = min(carattere(d, frase, 60, meta - 80).size for frase in COPERTINA[lingua])
    for frase, (x0, x1, colore) in zip(COPERTINA[lingua], fogli):
        d.rectangle((x0, 0, x1, basso), fill=colore)
        d.text(((x0 + x1) / 2, basso / 2), frase, font=anton(misura), fill=CANVAS, anchor="mm")
    for i, (nome, sport) in enumerate(zip(QUADRANTI, SPORT[lingua])):
        o = orologio(POLSO / lingua / f"{nome}.png", 240)
        x = W * (2 * i + 1) // 6
        tela.paste(o, (x - o.width // 2, 156), o)
        d.text((x, 462), sport, font=anton(32), fill=TESTO, anchor="mm")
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
        for n, nome in enumerate((*QUADRANTI, "polso-quadrato-copertina"), 1):
            im = Image.open(POLSO / lingua / f"{nome}.png").convert("RGBA")
            nero = Image.new("RGB", im.size, (0, 0, 0))
            nero.paste(im, (0, 0), im)
            nero.save(cartella / f"orologio-{n}.png", optimize=True)


if __name__ == "__main__":
    main()
