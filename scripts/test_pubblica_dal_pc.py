"""Prove di pubblica-dal-pc.py con gh e jarsigner finti: niente GitHub, niente chiave vera."""

import contextlib
import importlib.util
import io
import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

QUI = Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("dal_pc", QUI / "pubblica-dal-pc.py")
dal_pc = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(dal_pc)

GH = """#!{python}
import json, os, sys
from pathlib import Path
qui = Path({qui!r})
a = sys.argv[1:]
with open(qui / "chiamate", "a") as f:
    f.write(" ".join(a) + "\\n")
if a[:2] == ["run", "list"]:
    if "--status" in a:
        corse = [(30, "workflow_dispatch"), (20, "push")]
    else:
        corse = [(30, "workflow_dispatch")]
        if (qui / "avviata").exists():
            corse.insert(0, (40, "workflow_dispatch"))
    print(json.dumps([dict(databaseId=n, event=e, conclusion="success", headSha="x") for n, e in corse]))
elif a[:2] == ["run", "download"]:
    fuori = Path(a[a.index("-D") + 1])
    for p in ("mobile/build/outputs/bundle/release/mobile-release.aab", "wear/build/outputs/bundle/release/wear-release.aab"):
        (fuori / p).parent.mkdir(parents=True)
        (fuori / p).write_text("aab")
    (fuori / "versione.txt").write_text("1.0.3\\n\\nCorrezioni")
elif a[0] == "api" and a[1].endswith("/releases"):
    print((qui / "bozze").read_text() if (qui / "bozze").exists() else "")
elif a[:2] == ["workflow", "run"]:
    (qui / "avviata").touch()
elif a[:2] == ["run", "view"] and "--log-failed" in a:
    print("google\\tCarica\\t2026 FERMO: gia' su Google Play: mobile 6")
elif a[:2] == ["run", "view"]:
    print(json.dumps(dict(status="completed", conclusion="failure" if (qui / "va-male").exists() else "success")))
"""

JARSIGNER = """#!{python}
import os, sys
from pathlib import Path
a = sys.argv[1:]
if "-verify" in a:
    print("jar verified.")
elif os.environ["SE_PASS"] != "giusta":
    sys.exit(1)
else:
    Path(a[a.index("-signedjar") + 1]).write_text("firmato")
"""


class PubblicaDalPc(unittest.TestCase):
    def setUp(self):
        cartella = tempfile.TemporaryDirectory()
        self.addCleanup(cartella.cleanup)
        self.qui = Path(cartella.name)
        for nome, testo in (("gh", GH), ("jarsigner", JARSIGNER)):
            (self.qui / nome).write_text(testo.format(python=sys.executable, qui=str(self.qui)))
            (self.qui / nome).chmod(0o755)
        (self.qui / "chiave.jks").touch()
        for pezza in (
            mock.patch.dict(os.environ, {"PATH": f"{self.qui}{os.pathsep}{os.environ['PATH']}", "JAVA_HOME": ""}),
            mock.patch.object(dal_pc, "CHIAVE", self.qui / "chiave.jks"),
        ):
            pezza.start()
            self.addCleanup(pezza.stop)

    def lancia(self, risposta="si", password="giusta"):
        fuori, errori = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(fuori), contextlib.redirect_stderr(errori):
            esito = dal_pc.main(lambda _: risposta, lambda _: password, pausa=0)
        chiamate = (self.qui / "chiamate").read_text()
        self.assertNotIn(password, chiamate + fuori.getvalue() + errori.getvalue())
        return esito, fuori.getvalue(), errori.getvalue(), chiamate

    def test_firma_consegna_e_aspetta(self):
        esito, fuori, _, chiamate = self.lancia()
        self.assertEqual(0, esito)
        self.assertIn("FATTO: la 1.0.3", fuori)
        # La corsa 30 e' un "controlla", senza pacchetti: si prende la 20.
        self.assertIn("run download 20 ", chiamate)
        self.assertIn("release create play-20 ", chiamate)
        self.assertIn("--draft", chiamate)
        self.assertIn("-f azione=pubblica -f uscita=play-20", chiamate)
        self.assertIn("run view 40 ", chiamate)

    def test_senza_si_non_parte_niente(self):
        esito, _, _, chiamate = self.lancia(risposta="")
        self.assertEqual(0, esito)
        self.assertNotIn("release", chiamate)
        self.assertNotIn("workflow run", chiamate)

    def test_password_sbagliata(self):
        esito, _, errori, chiamate = self.lancia(password="sbagliata!")
        self.assertEqual(1, esito)
        self.assertIn("firma di telefono non riuscita", errori)
        self.assertNotIn("workflow run", chiamate)

    def test_bozza_rimasta_si_riusa(self):
        (self.qui / "bozze").write_text("play-20")
        chiamate = self.lancia()[3]
        self.assertIn("release upload play-20 ", chiamate)
        self.assertNotIn("release create", chiamate)

    def test_errore_di_google_arriva_a_schermo(self):
        (self.qui / "va-male").touch()
        esito, _, errori, _ = self.lancia()
        self.assertEqual(1, esito)
        self.assertIn("gia' su Google Play: mobile 6", errori)
        self.assertIn("/actions/runs/40", errori)


if __name__ == "__main__":
    unittest.main()
