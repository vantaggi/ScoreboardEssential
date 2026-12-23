#!/usr/bin/env python3
"""Mette in tavole le catture di TavoleDelPolsoTest: una riga per scena, una colonna per forma.

Uso: python3 scripts/tavole-polso.py [cartella delle catture] [cartella di uscita]
"""
import re
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

entrata = Path(sys.argv[1] if len(sys.argv) > 1 else "wear/build/tavole")
uscita = Path(sys.argv[2] if len(sys.argv) > 2 else "wear/build/tavole-composte")
uscita.mkdir(parents=True, exist_ok=True)
LATO, PER_PAGINA = 454, 3
font = ImageFont.load_default(20)
forme = sorted(d.name for d in entrata.iterdir() if d.is_dir())
scene = sorted({p.stem for f in forme for p in (entrata / f).glob("*.png")})
gruppi = {}
for s in scene:
    gruppi.setdefault("quadrante" if s.startswith("q") else "liste", []).append(s)
for gruppo, nomi in gruppi.items():
    for n in range(0, len(nomi), PER_PAGINA):
        blocco = nomi[n : n + PER_PAGINA]
        tela = Image.new("RGB", (len(forme) * (LATO + 16), len(blocco) * (LATO + 44)), "#555555")
        penna = ImageDraw.Draw(tela)
        for r, scena in enumerate(blocco):
            for c, forma in enumerate(forme):
                x, y = c * (LATO + 16) + 8, r * (LATO + 44) + 32
                penna.text((x, y - 26), f"{re.sub('-0$', '', scena)} | {forma}", fill="white", font=font)
                png = entrata / forma / f"{scena}.png"
                if png.exists():
                    foto = Image.open(png).convert("RGBA")
                    tela.paste(foto, (x, y), foto)
        tela.save(uscita / f"{gruppo}-{n // PER_PAGINA + 1:02d}.png")
print(uscita, len(scene), "scene")
