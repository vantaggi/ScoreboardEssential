#!/usr/bin/env python3
"""Firma l'ultima versione costruita su main e la manda ai tester di Google Play. Si lancia dal PC del
proprietario, con un doppio clic su PUBBLICA.cmd.

Prende da GitHub i due pacchetti da firmare, mostra versione e novita', chiede un si' e la password della
chiave, firma, consegna i pacchetti firmati al workflow "Google Play" e aspetta l'esito.

La chiave e la password non escono dal PC: la password si scrive qui, passa a jarsigner dall'ambiente e non
viene salvata. Servono gh con l'accesso gia' fatto e un JDK (basta quello di Android Studio).
"""

import getpass
import json
import os
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path

REPO = "vantaggi/ScoreboardEssential"
WORKFLOW = "google-play.yml"
CHIAVE = Path.home() / "chiavi" / "scoreboardessential-upload.jks"
ALIAS = "upload"
PACCHETTI = {
    "telefono": "mobile/build/outputs/bundle/release/mobile-release.aab",
    "orologio": "wear/build/outputs/bundle/release/wear-release.aab",
}
ATTESA_MASSIMA = 15 * 60


class Fermo(Exception):
    """Una condizione che impedisce di andare avanti, da dire al proprietario."""


def gh(*argomenti) -> str:
    try:
        esito = subprocess.run(["gh", *argomenti], stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    except FileNotFoundError as errore:
        raise Fermo("non trovo gh, il programma di GitHub") from errore
    if esito.returncode != 0:
        raise Fermo(f"GitHub ha risposto: {esito.stderr.decode(errors='replace').strip()[:600]}")
    return esito.stdout.decode(errors="replace")


def esecuzioni(*filtri) -> list:
    campi = "databaseId,event,conclusion,headSha"
    return json.loads(gh("run", "list", "-R", REPO, "--workflow", WORKFLOW, "--json", campi, "--limit", "30", *filtri))


def trova_jarsigner() -> str:
    programmi = Path(os.environ.get("ProgramFiles", "C:/Program Files"))
    locali = Path(os.environ.get("LOCALAPPDATA", "."))
    posti = [programmi / "Android/Android Studio/jbr/bin", locali / "Programs/Android Studio/jbr/bin"]
    if os.environ.get("JAVA_HOME"):
        posti.append(Path(os.environ["JAVA_HOME"]) / "bin")
    for posto in posti:
        if (posto / "jarsigner.exe").exists():
            return str(posto / "jarsigner.exe")
    trovato = shutil.which("jarsigner")
    if not trovato:
        raise Fermo("non trovo jarsigner: sta nel JDK di Android Studio")
    return trovato


def scarica(cartella: Path) -> tuple:
    """L'ultima costruzione riuscita: il suo numero, il testo con versione e novita'."""
    for corsa in esecuzioni("--branch", "main", "--status", "success"):
        numero = str(corsa["databaseId"])
        # Anche "controlla" e "pubblica" sono corse riuscite di questo workflow, ma senza pacchetti.
        if corsa["event"] != "push" and "da-firmare" not in gh(
            "api", f"repos/{REPO}/actions/runs/{numero}/artifacts", "--jq", ".artifacts[].name"
        ):
            continue
        gh("run", "download", numero, "-R", REPO, "-n", "da-firmare", "-D", str(cartella))
        return numero, (cartella / "versione.txt").read_text(encoding="utf-8").strip()
    raise Fermo("su GitHub non c'e' nessun pacchetto da firmare")


def firma(jarsigner: str, cartella: Path, password: str) -> list:
    ambiente = {**os.environ, "SE_PASS": password}
    firmati = []
    for nome, origine in PACCHETTI.items():
        uscita = cartella / f"{nome}.aab"
        comando = [jarsigner, "-keystore", str(CHIAVE), "-storepass:env", "SE_PASS", "-keypass:env", "SE_PASS"]
        comando += ["-sigalg", "SHA256withRSA", "-digestalg", "SHA-256", "-signedjar", str(uscita)]
        comando += [str(cartella / origine), ALIAS]
        if subprocess.run(comando, env=ambiente, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode:
            raise Fermo(f"firma di {nome} non riuscita: di solito e' la password sbagliata")
        verifica = subprocess.run([jarsigner, "-J-Duser.language=en", "-verify", str(uscita)], stdout=subprocess.PIPE)
        if verifica.returncode or b"jar verified" not in verifica.stdout:
            raise Fermo(f"la firma di {nome} non risulta valida")
        firmati.append(str(uscita))
    return firmati


def consegna(numero: str, versione: str, firmati: list) -> str:
    """Mette i pacchetti firmati in una bozza di release, che vede solo chi scrive nella repo."""
    uscita = f"play-{numero}"
    bozze = gh("api", f"repos/{REPO}/releases", "--jq", ".[] | select(.draft) | .tag_name").split()
    if uscita in bozze:
        gh("release", "upload", uscita, *firmati, "-R", REPO, "--clobber")
    else:
        note = "Pacchetti firmati in attesa di Google Play: il workflow la cancella da solo."
        gh("release", "create", uscita, *firmati, "-R", REPO, "--draft", "--title", f"Google Play {versione}", "--notes", note)
    return uscita


def pubblica(uscita: str, pausa: float) -> None:
    prima = {c["databaseId"] for c in esecuzioni("--event", "workflow_dispatch")}
    gh("workflow", "run", WORKFLOW, "-R", REPO, "--ref", "main", "-f", "azione=pubblica", "-f", f"uscita={uscita}")
    corsa, fine = None, time.monotonic() + ATTESA_MASSIMA
    while time.monotonic() < fine:
        time.sleep(pausa)
        if corsa is None:
            nuove = [c["databaseId"] for c in esecuzioni("--event", "workflow_dispatch") if c["databaseId"] not in prima]
            corsa = str(min(nuove)) if nuove else None
            continue
        stato = json.loads(gh("run", "view", corsa, "-R", REPO, "--json", "status,conclusion"))
        if stato["status"] != "completed":
            continue
        if stato["conclusion"] == "success":
            return
        registro = gh("run", "view", corsa, "-R", REPO, "--log-failed").splitlines()
        motivo = next((r[r.index("FERMO:") :] for r in registro if "FERMO:" in r), "guarda il registro")
        raise Fermo(f"non inviata. {motivo}\nhttps://github.com/{REPO}/actions/runs/{corsa}")
    raise Fermo(f"nessuna risposta dopo 15 minuti, forse e' ancora in corso: https://github.com/{REPO}/actions")


def main(chiedi=input, chiedi_password=getpass.getpass, pausa=5.0) -> int:
    try:
        if not CHIAVE.exists():
            raise Fermo(f"non trovo la chiave in {CHIAVE}")
        jarsigner = trova_jarsigner()
        print("Prendo i pacchetti da GitHub...")
        with tempfile.TemporaryDirectory() as temporanea:
            cartella = Path(temporanea)
            numero, testo = scarica(cartella)
            versione = testo.splitlines()[0]
            print(f"\nScoreboardEssential {testo}\n")
            if chiedi("La mando ai tester di Google Play? Scrivi si e premi Invio: ").strip().lower() not in ("si", "sì"):
                print("Non ho mandato niente.")
                return 0
            firmati = firma(jarsigner, cartella, chiedi_password("Password della chiave (non si vede mentre scrivi): "))
            print("Firmati. Li consegno e aspetto Google, un paio di minuti...")
            pubblica(consegna(numero, versione, firmati), pausa)
        print(f"\nFATTO: la {versione} e' da Google per la revisione. Approvata, arriva da sola ai tester.")
        return 0
    except Fermo as errore:
        print(f"\nFERMO: {errore}\nMandalo a Claude.", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
