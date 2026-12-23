#!/usr/bin/env python3
"""Aggiorna la versione personale (con Padel Elite) su telefono e orologio, senza perdere i dati.

    python3 scripts/aggiorna-mia-versione.py                 trova da solo un telefono e un orologio veri
    python3 scripts/aggiorna-mia-versione.py --solo-copia    copia i dati del telefono e basta
    python3 scripts/aggiorna-mia-versione.py --telefono SERIALE --orologio SERIALE
    python3 scripts/aggiorna-mia-versione.py --ripristina COPIA.tar    rimette sul telefono una copia

Va lanciato sul PC del proprietario: li' stanno le chiavi di Padel Elite (local.properties) e la chiave
di debug con cui l'app e' firmata. Installa sempre sopra (`adb install -r`): non disinstalla e non
cancella niente. Con una firma diversa e' Android a rifiutare, e la versione che c'era resta com'e'.

Si ferma prima di installare se: e' lunedi' o martedi' (--anche-oggi lo permette), mancano le chiavi di
Padel Elite, la copia dei dati non si apre, o la build ha un database piu' vecchio di quello sul
telefono. L'ultimo caso cancellerebbe lo storico: fallbackToDestructiveMigrationOnDowngrade, in
AppDatabase.kt. L'app viene chiusa per copiare i dati: prima va finita la partita.

--ripristina sostituisce database, preferenze e file dell'app con quelli della copia, dopo aver salvato
quelli che ci sono, e rilegge tutto per confronto. Rifiuta una copia col database piu' nuovo di quello
dell'app, che lo cancellerebbe all'avvio; una piu' vecchia va bene, l'app la migra.

Le copie vanno in ~/ScoreboardEssential-copie (o --copie CARTELLA), fuori dal repository: contengono
nomi dei giocatori e partite.
"""

import argparse
import io
import re
import sqlite3
import subprocess
import sys
import tarfile
import tempfile
from datetime import datetime
from pathlib import Path

RADICE = Path(__file__).resolve().parent.parent
APP = "it.vantaggi.scoreboardessential"
CHIAVI = ("PADEL_ELITE_SUPABASE_URL", "PADEL_ELITE_SUPABASE_KEY")
DATABASE = "match_database"
# Non no_backup: li' ci sono solo i lavori in attesa di WorkManager, legati al momento della copia.
DA_RIPRISTINARE = ("databases/", "shared_prefs/", "files/")


class Fermo(Exception):
    """Una condizione che impedisce di andare avanti, da dire al proprietario."""


def proprieta(file: Path) -> dict:
    if not file.exists():
        return {}
    coppie = (r.split("=", 1) for r in file.read_text(encoding="utf-8").splitlines() if "=" in r and not r.lstrip().startswith("#"))
    return {k.strip(): v.strip() for k, v in coppie}


def controlla_giorno(oggi: datetime, anche_oggi: bool):
    if oggi.weekday() in (0, 1) and not anche_oggi:
        raise Fermo("di lunedi' e martedi' non si aggiorna: si gioca. Se serve davvero: --anche-oggi")


def controlla_chiavi(radice: Path):
    valori = proprieta(radice / "local.properties")
    mancano = [c for c in CHIAVI if not valori.get(c)]
    if mancano:
        raise Fermo(f"in local.properties mancano {', '.join(mancano)}: l'app uscirebbe senza Padel Elite")


def trova_adb(radice: Path) -> str:
    sdk = proprieta(radice / "local.properties").get("sdk.dir", "")
    # Nei file .properties di Windows "C:\\Users" e' scritto "C\:\\Users".
    cartella = Path(re.sub(r"\\(.)", r"\1", sdk)) / "platform-tools"
    for nome in ("adb.exe", "adb"):
        if sdk and (cartella / nome).exists():
            return str(cartella / nome)
    return "adb"


def esegui(comando: list, **opzioni) -> bytes:
    esito = subprocess.run(comando, stdout=subprocess.PIPE, stderr=subprocess.PIPE, **opzioni)
    if esito.returncode != 0:
        dettaglio = (esito.stderr + esito.stdout).decode("utf-8", "replace").strip()
        raise Fermo(f"non riuscito: {' '.join(map(str, comando))}\n{dettaglio}")
    return esito.stdout


def scegli(adb: str, telefono: str, orologio: str) -> tuple:
    """I due dispositivi: quelli indicati, o l'unico telefono e l'unico orologio veri collegati."""
    righe = esegui([adb, "devices"]).decode().splitlines()[1:]
    collegati = [r.split("\t")[0] for r in righe if r.strip().endswith("\tdevice")]
    trovati = {"telefono": [], "orologio": []}
    for seriale in collegati:
        tipo = esegui([adb, "-s", seriale, "shell", "getprop", "ro.build.characteristics"]).decode()
        trovati["orologio" if "watch" in tipo else "telefono"].append(seriale)
    scelti = []
    for tipo, indicato in (("telefono", telefono), ("orologio", orologio)):
        if indicato:
            if indicato not in trovati[tipo]:
                raise Fermo(f"{indicato} non e' un {tipo} collegato")
            scelti.append(indicato)
            continue
        veri = [s for s in trovati[tipo] if not s.startswith("emulator-")]
        if len(veri) > 1:
            raise Fermo(f"piu' di un {tipo} collegato ({', '.join(veri)}): indica quale con --{tipo}")
        scelti.append(veri[0] if veri else "")
    return tuple(scelti)


def copia_dati(adb: str, telefono: str, copie: Path, adesso: datetime) -> tuple:
    """Copia i dati dell'app, prova ad aprirli e restituisce (file, versione del database, partite)."""
    dati = leggi_dal_telefono(adb, telefono)
    try:
        versione, partite = leggi_copia(dati)
    except (tarfile.TarError, sqlite3.Error, KeyError) as errore:
        raise Fermo(f"la copia dei dati non si apre ({errore}): non installo niente") from errore
    return salva(dati, copie, adesso), versione, partite


def leggi_dal_telefono(adb: str, telefono: str) -> bytes:
    esegui([adb, "-s", telefono, "shell", "am", "force-stop", APP])
    # exec-out non riporta l'errore del comando sul telefono: la prova e' aprire la copia.
    return esegui(
        [adb, "-s", telefono, "exec-out", "run-as", APP, "tar", "-cf", "-", "--exclude=cache", "--exclude=code_cache", "."]
    )


def salva(dati: bytes, copie: Path, adesso: datetime) -> Path:
    copie.mkdir(parents=True, exist_ok=True)
    base, n = f"dati-{adesso:%Y-%m-%d-%H%M%S}", 1
    file = copie / f"{base}.tar"
    while file.exists():
        n += 1
        file = copie / f"{base}-{n}.tar"
    file.write_bytes(dati)
    return file


def file_della_copia(dati: bytes) -> dict:
    """I file da ripristinare, per nome."""
    with tarfile.open(fileobj=io.BytesIO(dati)) as archivio:
        return {
            m.name.removeprefix("./"): archivio.extractfile(m).read()
            for m in archivio.getmembers()
            if m.isfile() and m.name.removeprefix("./").startswith(DA_RIPRISTINARE)
        }


def ripristina(adb: str, telefono: str, copia: Path, copie: Path, adesso: datetime, radice: Path):
    try:
        dati = copia.read_bytes()
        versione, partite = leggi_copia(dati)
        attesi = file_della_copia(dati)
    except (OSError, tarfile.TarError, sqlite3.Error, KeyError) as errore:
        raise Fermo(f"la copia {copia} non si apre ({errore}): non tocco il telefono") from errore
    attuali = leggi_dal_telefono(adb, telefono)
    try:
        limite = leggi_copia(attuali)[0]
    except (tarfile.TarError, sqlite3.Error, KeyError):
        # Un database rotto o mai creato e' proprio il caso in cui il ripristino serve.
        limite = versione_della_build(radice)
        print("I dati sul telefono non si aprono: li salvo come sono")
    if versione > limite:
        raise Fermo(f"la copia ha il database {versione}, l'app il {limite}: aggiorna prima l'app, o la cancellerebbe")
    print(f"I dati di adesso sono in {salva(attuali, copie, adesso)}")

    archivio = io.BytesIO()
    with tarfile.open(fileobj=archivio, mode="w", format=tarfile.USTAR_FORMAT) as nuovo:
        for cartella in DA_RIPRISTINARE:
            voce = tarfile.TarInfo(cartella)
            voce.type, voce.mode = tarfile.DIRTYPE, 0o771
            nuovo.addfile(voce)
        for nome, contenuto in attesi.items():
            voce = tarfile.TarInfo(nome)
            voce.size, voce.mode = len(contenuto), 0o660
            nuovo.addfile(voce, io.BytesIO(contenuto))
    # Un -wal rimasto da un altro database rovinerebbe quello ripristinato.
    vecchi = [f"databases/{DATABASE}{coda}" for coda in ("", "-wal", "-shm")]
    esegui([adb, "-s", telefono, "shell", "run-as", APP, "rm", "-f", *vecchi])
    esegui([adb, "-s", telefono, "exec-in", "run-as", APP, "tar", "-xf", "-"], input=archivio.getvalue())
    try:
        presenti = file_della_copia(leggi_dal_telefono(adb, telefono))
    except tarfile.TarError:
        presenti = {}
    diversi = [n for n, contenuto in attesi.items() if presenti.get(n) != contenuto]
    if diversi:
        raise Fermo(f"ripristino incompleto ({', '.join(diversi)}): non aprire l'app e riprova. Le copie sono in {copie}")
    print(f"Ripristinate {partite} partite. Apri l'app sul telefono e controlla storico e Padel Elite.")


def leggi_copia(dati: bytes) -> tuple:
    with tarfile.open(fileobj=io.BytesIO(dati)) as archivio, tempfile.TemporaryDirectory() as cartella:
        nomi = {n.removeprefix("./"): n for n in archivio.getnames()}
        archivio.getmember(nomi[f"databases/{DATABASE}"])
        # Anche -wal: le ultime partite possono stare solo li'.
        for coda in ("", "-wal"):
            nome = nomi.get(f"databases/{DATABASE}{coda}")
            if nome:
                (Path(cartella) / f"{DATABASE}{coda}").write_bytes(archivio.extractfile(nome).read())
        db = sqlite3.connect(Path(cartella) / DATABASE)
        try:
            esito = db.execute("PRAGMA integrity_check").fetchone()[0]
            if esito != "ok":
                raise sqlite3.DatabaseError(esito)
            return db.execute("PRAGMA user_version").fetchone()[0], db.execute("SELECT COUNT(*) FROM matches").fetchone()[0]
        finally:
            db.close()


def versione_della_build(radice: Path) -> int:
    schemi = [int(p.stem) for p in (radice / "mobile/schemas").glob("*/*.json")]
    if not schemi:
        raise Fermo("non trovo gli schemi del database in mobile/schemas")
    return max(schemi)


def costruisci(radice: Path) -> dict:
    gradlew = radice / ("gradlew.bat" if sys.platform == "win32" else "gradlew")
    if subprocess.run([str(gradlew), ":mobile:assembleDebug", ":wear:assembleDebug"], cwd=radice).returncode != 0:
        raise Fermo("la build non e' riuscita: non installo niente")
    return {m: radice / m / f"build/outputs/apk/debug/{m}-debug.apk" for m in ("mobile", "wear")}


def principale(argomenti: list, radice: Path = RADICE, adesso: datetime = None) -> int:
    lettore = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    lettore.add_argument("--telefono", default="")
    lettore.add_argument("--orologio", default="")
    lettore.add_argument("--copie", type=Path, default=Path.home() / "ScoreboardEssential-copie")
    lettore.add_argument("--solo-copia", action="store_true")
    lettore.add_argument("--ripristina", type=Path, metavar="COPIA")
    lettore.add_argument("--anche-oggi", action="store_true")
    scelte = lettore.parse_args(argomenti)
    adesso = adesso or datetime.now()
    solo_dati = scelte.solo_copia or scelte.ripristina
    try:
        adb = trova_adb(radice)
        if not solo_dati:
            controlla_giorno(adesso, scelte.anche_oggi)
            controlla_chiavi(radice)
        telefono, orologio = scegli(adb, scelte.telefono, scelte.orologio)
        if not telefono:
            raise Fermo("nessun telefono collegato")
        if not orologio and not solo_dati:
            raise Fermo("nessun orologio collegato: telefono e orologio si aggiornano insieme")
        if scelte.ripristina:
            ripristina(adb, telefono, scelte.ripristina, scelte.copie, adesso, radice)
            return 0
        apk = None if scelte.solo_copia else costruisci(radice)
        file, sul_telefono, partite = copia_dati(adb, telefono, scelte.copie, adesso)
        print(f"Dati copiati in {file}: {partite} partite")
        if scelte.solo_copia:
            return 0
        nella_build = versione_della_build(radice)
        if nella_build < sul_telefono:
            raise Fermo(
                f"questa build ha il database {nella_build}, il telefono il {sul_telefono}: installarla cancellerebbe "
                "lo storico. Costruisci da un codice piu' recente"
            )
        for nome, seriale, modulo in (("telefono", telefono, "mobile"), ("orologio", orologio, "wear")):
            esegui([adb, "-s", seriale, "install", "-r", str(apk[modulo])])
            print(f"Installata su {nome} ({seriale})")
        print("Fatto. Apri l'app sul telefono e controlla storico e Padel Elite.")
        return 0
    except Fermo as motivo:
        print(f"Mi fermo: {motivo}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(principale(sys.argv[1:]))
