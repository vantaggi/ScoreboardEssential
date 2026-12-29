#!/usr/bin/env python3
"""Carica telefono e orologio, gia' firmati, nel test chiuso di Google Play e li manda in revisione.

    python3 scripts/pubblica-play.py versione
        stampa la versione e le novita' in italiano; si ferma se manca qualcosa. Non usa la rete
    python3 scripts/pubblica-play.py controlla
        prova il collegamento: elenca i canali e che cosa c'e' dentro, non cambia niente
    python3 scripts/pubblica-play.py pubblica --telefono mobile.aab --orologio wear.aab
        carica i due pacchetti insieme: o escono tutti e due o nessuno

Il gettone di accesso a Google si legge da PLAY_TOKEN (nel workflow lo da' google-github-actions/auth).
Le novita' per i tester stanno in docs/play/novita/<versione>/it-IT.txt e en-US.txt, al massimo 500 caratteri.

La produzione e' esclusa apposta: lo script conosce solo il test chiuso, e l'account che lo usa in Play
Console ha il permesso dei soli canali di test. Se Google sta gia' rivedendo delle modifiche si ferma:
di suo l'API annullerebbe la revisione in corso.
"""

import argparse
import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

RADICE = Path(__file__).resolve().parent.parent
APP = "it.vantaggi.tabellone"
API = "https://androidpublisher.googleapis.com"
CANALE_TELEFONO = "alpha"
CANALE_OROLOGIO = "wear:Orologio"
LINGUE = ("it-IT", "en-US")
LIMITE_NOVITA = 500


class Fermo(Exception):
    """Una condizione che impedisce di andare avanti."""


def versione(radice: Path, modulo: str) -> tuple:
    testo = (radice / modulo / "build.gradle").read_text(encoding="utf-8")
    codice = re.search(r"^\s*versionCode (\d+)", testo, re.M)
    nome = re.search(r'^\s*versionName "([^"]+)"', testo, re.M)
    if not codice or not nome:
        raise Fermo(f"versionCode o versionName non trovati in {modulo}/build.gradle")
    return int(codice.group(1)), nome.group(1)


def novita(radice: Path, nome: str) -> list:
    note = []
    for lingua in LINGUE:
        file = radice / "docs/play/novita" / nome / f"{lingua}.txt"
        testo = file.read_text(encoding="utf-8").strip() if file.exists() else ""
        if not testo:
            raise Fermo(f"mancano le novita' per i tester: {file.relative_to(radice)}")
        if len(testo) > LIMITE_NOVITA:
            raise Fermo(f"{file.relative_to(radice)}: {len(testo)} caratteri, Google ne accetta {LIMITE_NOVITA}")
        note.append({"language": lingua, "text": testo})
    return note


def pronta(radice: Path) -> tuple:
    """Codici di telefono e orologio, nome della versione e novita', se tutto torna."""
    versioni = {m: versione(radice, m) for m in ("mobile", "wear")}
    nomi = {nome for _, nome in versioni.values()}
    if len(nomi) != 1:
        raise Fermo(f"telefono e orologio hanno versioni diverse: {', '.join(sorted(nomi))}")
    nome = nomi.pop()
    return versioni, nome, novita(radice, nome)


class Google:
    def __init__(self, gettone: str, base: str = API):
        self.gettone, self.base = gettone, base

    def chiama(self, metodo: str, percorso: str, corpo=None, tipo="application/json", prefisso="", **parametri):
        url = f"{self.base}{prefisso}/androidpublisher/v3/applications/{APP}/{percorso}"
        if parametri:
            url += "?" + urllib.parse.urlencode(parametri)
        if corpo is not None and not isinstance(corpo, bytes):
            corpo = json.dumps(corpo).encode()
        if corpo is None and metodo in ("POST", "PUT"):
            corpo = b""
        richiesta = urllib.request.Request(url, data=corpo, method=metodo)
        richiesta.add_header("Authorization", f"Bearer {self.gettone}")
        richiesta.add_header("Content-Type", tipo)
        try:
            with urllib.request.urlopen(richiesta, timeout=300) as risposta:
                testo = risposta.read()
        except urllib.error.HTTPError as errore:
            raise Fermo(f"Google ha risposto {errore.code}: {errore.read().decode(errors='replace')[:1500]}") from errore
        except OSError as errore:
            # Dopo una conferma non si sa se Google l'ha ricevuta: meglio guardare che riprovare alla cieca.
            raise Fermo(f"collegamento con Google interrotto ({errore}): prima di riprovare lancia 'controlla'") from errore
        return json.loads(testo) if testo else {}


def descrivi(canali: dict) -> str:
    righe = []
    for nome, canale in canali.items():
        uscite = canale.get("releases") or [{}]
        for u in uscite:
            righe.append(f"  {nome}: {u.get('name', 'vuoto')} {u.get('status', '')} {', '.join(u.get('versionCodes', []))}".rstrip())
    return "\n".join(righe)


def apri(google: Google) -> tuple:
    modifica = google.chiama("POST", "edits", {})["id"]
    canali = {c["track"]: c for c in google.chiama("GET", f"edits/{modifica}/tracks").get("tracks", [])}
    return modifica, canali


def controlla_canali(canali: dict):
    mancano = [c for c in (CANALE_TELEFONO, CANALE_OROLOGIO) if c not in canali]
    if mancano:
        raise Fermo(f"canali non trovati: {', '.join(mancano)}. Ci sono:\n{descrivi(canali)}")


def butta(google: Google, modifica: str):
    try:
        google.chiama("DELETE", f"edits/{modifica}")
    except Fermo as errore:
        # Una bozza non confermata scade da sola e non cambia l'app: non deve coprire l'errore vero.
        print(f"bozza non cancellata: {errore}", file=sys.stderr)


def controlla(google: Google):
    modifica, canali = apri(google)
    try:
        print(f"Collegato a {APP}. Canali:\n{descrivi(canali)}")
        controlla_canali(canali)
    finally:
        butta(google, modifica)


def pubblica(google: Google, radice: Path, pacchetti: dict):
    versioni, nome, note = pronta(radice)
    dati = {m: p.read_bytes() for m, p in pacchetti.items()}

    modifica, canali = apri(google)
    confermata = False
    try:
        controlla_canali(canali)
        caricati = {
            int(codice)
            for canale in canali.values()
            for uscita in canale.get("releases", [])
            for codice in uscita.get("versionCodes", [])
        }
        gia = [f"{m} {c}" for m, (c, _) in versioni.items() if c in caricati]
        if gia:
            raise Fermo(f"gia' su Google Play: {', '.join(gia)}. Alza versionCode e versionName")
        for modulo, canale in (("mobile", CANALE_TELEFONO), ("wear", CANALE_OROLOGIO)):
            atteso = versioni[modulo][0]
            avuto = google.chiama(
                "POST",
                f"edits/{modifica}/bundles",
                dati[modulo],
                tipo="application/octet-stream",
                prefisso="/upload",
                uploadType="media",
            )["versionCode"]
            if int(avuto) != atteso:
                raise Fermo(f"il pacchetto {modulo} ha il codice {avuto}, build.gradle dice {atteso}: e' quello sbagliato")
            uscita = {"name": nome, "versionCodes": [str(atteso)], "status": "completed", "releaseNotes": note}
            google.chiama(
                "PUT",
                f"edits/{modifica}/tracks/{urllib.parse.quote(canale, safe='')}",
                {"track": canale, "releases": [uscita]},
            )
            print(f"{modulo} {nome} ({atteso}) pronto in {canale}")
        google.chiama("POST", f"edits/{modifica}:validate")
        # Da qui l'esito puo' essere incerto (rete caduta dopo l'invio): la bozza non si tocca piu'.
        confermata = True
        google.chiama("POST", f"edits/{modifica}:commit", changesInReviewBehavior="ERROR_IF_IN_REVIEW")
    finally:
        if not confermata:
            butta(google, modifica)
    print(f"{nome} inviata a Google: arriva ai tester del test chiuso appena approvata")


def main(argomenti=None, google=None, radice=RADICE) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("azione", choices=("versione", "controlla", "pubblica"))
    p.add_argument("--telefono", type=Path)
    p.add_argument("--orologio", type=Path)
    a = p.parse_args(argomenti)
    try:
        if a.azione == "versione":
            _, nome, note = pronta(radice)
            print(f"{nome}\n\n{note[0]['text']}")
            return 0
        if google is None:
            gettone = os.environ.get("PLAY_TOKEN", "")
            if not gettone:
                raise Fermo("manca PLAY_TOKEN, il gettone di accesso a Google")
            google = Google(gettone)
        if a.azione == "controlla":
            controlla(google)
            return 0
        if not a.telefono or not a.orologio:
            raise Fermo("servono --telefono e --orologio, i due .aab firmati")
        pubblica(google, radice, {"mobile": a.telefono, "wear": a.orologio})
        return 0
    except Fermo as errore:
        print(f"FERMO: {errore}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
