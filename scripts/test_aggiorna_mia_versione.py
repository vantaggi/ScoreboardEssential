"""Prove di aggiorna-mia-versione.py con adb e gradlew finti: nessun dispositivo, nessuna build."""

import contextlib
import importlib.util
import io
import os
import sqlite3
import sys
import tarfile
import tempfile
import unittest
from datetime import datetime
from pathlib import Path

QUI = Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("aggiorna", QUI / "aggiorna-mia-versione.py")
aggiorna = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(aggiorna)

MERCOLEDI = datetime(2026, 12, 30, 10, 0)
MARTEDI = datetime(2026, 12, 29, 10, 0)

ADB = """#!{python}
import sys
from pathlib import Path
qui = Path({qui!r})
a = sys.argv[1:]
with open(qui / "chiamate", "a") as f:
    f.write(" ".join(a) + "\\n")
if a == ["devices"]:
    print("List of devices attached\\nTEL\\tdevice\\nemulator-5554\\tdevice\\n192.168.1.7:4\\tdevice\\nSPENTO\\toffline\\n")
elif "getprop" in a:
    print("nosdcard,watch" if a[1].startswith("192") else "phone")
elif "exec-out" in a:
    sys.stdout.buffer.write((qui / "dati.tar").read_bytes())
elif "install" in a and (qui / "rifiuta").exists():
    print("Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]", file=sys.stderr)
    sys.exit(1)
"""


@unittest.skipIf(sys.platform == "win32", "adb e gradlew finti sono script Unix")
class AggiornaMiaVersioneTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.radice = Path(tmp.name)
        self.copie = self.radice / "copie"
        self.script("sdk/platform-tools/adb", ADB.format(python=sys.executable, qui=str(self.radice)))
        self.script("gradlew", f"#!/bin/sh\necho \"$@\" >> {self.radice}/gradle\n")
        self.chiavi("PADEL_ELITE_SUPABASE_URL=https://finto\nPADEL_ELITE_SUPABASE_KEY=k\n")
        self.schema(16)
        self.dati(versione=16)

    def script(self, nome, testo):
        file = self.radice / nome
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(testo)
        os.chmod(file, 0o755)

    def chiavi(self, testo):
        (self.radice / "local.properties").write_text(f"sdk.dir={self.radice}/sdk\n{testo}")

    def schema(self, versione):
        file = self.radice / f"mobile/schemas/Db/{versione}.json"
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text("{}")

    def dati(self, versione):
        """Come sul telefono: le due partite stanno solo nel -wal, perche' la connessione resta aperta."""
        cartella = self.radice / "app/databases"
        cartella.mkdir(parents=True)
        db = sqlite3.connect(cartella / "match_database")
        self.addCleanup(db.close)
        db.execute("PRAGMA journal_mode=WAL")
        db.execute("PRAGMA wal_autocheckpoint=0")
        db.execute("CREATE TABLE matches (id INTEGER)")
        db.execute("INSERT INTO matches VALUES (1), (2)")
        db.execute(f"PRAGMA user_version={versione}")
        db.commit()
        with tarfile.open(self.radice / "dati.tar", "w") as archivio:
            archivio.add(self.radice / "app", arcname=".")

    def lancia(self, *argomenti, adesso=MERCOLEDI):
        fuori, errori = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(fuori), contextlib.redirect_stderr(errori):
            esito = aggiorna.principale(["--copie", str(self.copie), *argomenti], self.radice, adesso)
        return esito, fuori.getvalue(), errori.getvalue()

    def chiamate(self):
        file = self.radice / "chiamate"
        return file.read_text().splitlines() if file.exists() else []

    def installazioni(self):
        return [c for c in self.chiamate() if " install " in c]

    def test_copia_poi_installa_sopra_su_tutti_e_due(self):
        esito, fuori, _ = self.lancia()
        self.assertEqual(0, esito)
        self.assertIn("2 partite", fuori)
        self.assertEqual(1, len(list(self.copie.glob("*.tar"))))
        self.assertEqual(
            [
                f"-s TEL install -r {self.radice}/mobile/build/outputs/apk/debug/mobile-debug.apk",
                f"-s 192.168.1.7:4 install -r {self.radice}/wear/build/outputs/apk/debug/wear-debug.apk",
            ],
            self.installazioni(),
        )
        self.assertFalse([c for c in self.chiamate() if "uninstall" in c or "pm clear" in c])
        copia = next(i for i, c in enumerate(self.chiamate()) if "exec-out" in c)
        self.assertLess(copia, self.chiamate().index(self.installazioni()[0]))

    def test_un_database_piu_vecchio_non_si_installa(self):
        (self.radice / "mobile/schemas/Db/16.json").rename(self.radice / "mobile/schemas/Db/15.json")
        esito, _, errori = self.lancia()
        self.assertEqual(1, esito)
        self.assertIn("cancellerebbe", errori)
        self.assertEqual([], self.installazioni())

    def test_una_copia_che_non_si_apre_ferma_tutto(self):
        (self.radice / "dati.tar").write_bytes(b"run-as: package not debuggable")
        esito, _, errori = self.lancia()
        self.assertEqual(1, esito)
        self.assertIn("non si apre", errori)
        self.assertEqual([], self.installazioni())

    def test_senza_chiavi_di_padel_elite_non_costruisce(self):
        self.chiavi("PADEL_ELITE_SUPABASE_URL=https://finto\nPADEL_ELITE_SUPABASE_KEY=\n")
        esito, _, errori = self.lancia()
        self.assertEqual(1, esito)
        self.assertIn("PADEL_ELITE_SUPABASE_KEY", errori)
        self.assertNotIn("https://finto", errori)
        self.assertFalse((self.radice / "gradle").exists())

    def test_di_martedi_si_ferma_ma_la_copia_si_puo_fare(self):
        self.assertEqual(1, self.lancia(adesso=MARTEDI)[0])
        self.assertEqual([], self.chiamate())
        self.assertEqual(0, self.lancia("--solo-copia", adesso=MARTEDI)[0])
        self.assertEqual([], self.installazioni())
        self.assertEqual(0, self.lancia("--anche-oggi", adesso=MARTEDI)[0])

    def test_un_telefono_al_posto_dell_orologio_si_rifiuta(self):
        esito, _, errori = self.lancia("--orologio", "TEL")
        self.assertEqual(1, esito)
        self.assertIn("non e' un orologio", errori)

    def test_firma_diversa_lo_dice_e_non_va_avanti(self):
        (self.radice / "rifiuta").touch()
        esito, _, errori = self.lancia()
        self.assertEqual(1, esito)
        self.assertIn("INSTALL_FAILED_UPDATE_INCOMPATIBLE", errori)
        self.assertEqual(1, len(self.installazioni()))


if __name__ == "__main__":
    unittest.main()
