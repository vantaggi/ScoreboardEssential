"""Prove di pubblica-play.py contro un finto Google in locale: niente rete, niente account."""

import contextlib
import importlib.util
import io
import json
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
from urllib.parse import parse_qs, unquote, urlparse

QUI = Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("pubblica_play", QUI / "pubblica-play.py")
play = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(play)


class FintoGoogle(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def rispondi(self):
        s = self.server
        url = urlparse(self.path)
        corpo = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        passo = unquote(url.path).split(f"/applications/{play.APP}/")[1]
        s.chiamate.append((self.command, passo, parse_qs(url.query), corpo, dict(self.headers)))
        stato, risposta = 200, {}
        if (self.command, passo) == ("POST", "edits"):
            risposta = {"id": "7"}
        elif passo == "edits/7/tracks":
            risposta = {"tracks": s.canali}
        elif passo == "edits/7/bundles":
            risposta = {"versionCode": s.codici.pop(0)}
        elif passo == "edits/7:commit" and s.in_revisione:
            stato, risposta = 400, {"error": "changes in review"}
        self.send_response(stato)
        self.end_headers()
        if self.command != "DELETE":
            self.wfile.write(json.dumps(risposta).encode())

    do_GET = do_POST = do_PUT = do_DELETE = rispondi


class PubblicaPlay(unittest.TestCase):
    def setUp(self):
        self.server = HTTPServer(("127.0.0.1", 0), FintoGoogle)
        self.server.chiamate, self.server.codici, self.server.in_revisione = [], [6, 2006], False
        self.server.canali = [
            {"track": "production"},
            {"track": "alpha", "releases": [{"name": "1.0.2", "versionCodes": ["5"], "status": "completed"}]},
            {"track": "wear:Orologio", "releases": [{"name": "1.0.2", "versionCodes": ["2005"], "status": "completed"}]},
        ]
        threading.Thread(target=self.server.serve_forever, args=(0.01,), daemon=True).start()
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.server.shutdown)
        cartella = tempfile.TemporaryDirectory()
        self.addCleanup(cartella.cleanup)
        self.radice = Path(cartella.name)
        self.scrivi_versione("mobile", 6, "1.0.3")
        self.scrivi_versione("wear", 2006, "1.0.3")
        note = self.radice / "docs/play/novita/1.0.3"
        note.mkdir(parents=True)
        (note / "it-IT.txt").write_text("Correzioni")
        (note / "en-US.txt").write_text("Fixes")
        (self.radice / "t.aab").write_bytes(b"telefono")
        (self.radice / "o.aab").write_bytes(b"orologio")

    def scrivi_versione(self, modulo, codice, nome):
        (self.radice / modulo).mkdir(exist_ok=True)
        (self.radice / modulo / "build.gradle").write_text(f'    versionCode {codice}\n    versionName "{nome}"\n')

    def lancia(self, azione="pubblica"):
        google = play.Google("gettone", f"http://127.0.0.1:{self.server.server_port}")
        argomenti = [azione]
        if azione == "pubblica":
            argomenti += ["--telefono", str(self.radice / "t.aab"), "--orologio", str(self.radice / "o.aab")]
        errori = io.StringIO()
        with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(errori):
            return play.main(argomenti, google, self.radice), errori.getvalue()

    def passi(self):
        return [(m, p) for m, p, *_ in self.server.chiamate]

    def fermo(self, frase, modifica_aperta=True):
        esito, errori = self.lancia()
        self.assertEqual(1, esito)
        self.assertIn(frase, errori)
        self.assertNotIn(("POST", "edits/7:commit"), self.passi())
        self.assertEqual(modifica_aperta, ("DELETE", "edits/7") in self.passi())

    def test_pubblica_telefono_e_orologio_nel_test_chiuso(self):
        self.assertEqual((0, ""), self.lancia())
        self.assertEqual(
            [
                ("POST", "edits"),
                ("GET", "edits/7/tracks"),
                ("POST", "edits/7/bundles"),
                ("PUT", "edits/7/tracks/alpha"),
                ("POST", "edits/7/bundles"),
                ("PUT", "edits/7/tracks/wear:Orologio"),
                ("POST", "edits/7:validate"),
                ("POST", "edits/7:commit"),
            ],
            self.passi(),
        )
        telefono, canale = self.server.chiamate[2], json.loads(self.server.chiamate[3][3])
        self.assertEqual(b"telefono", telefono[3])
        self.assertEqual("Bearer gettone", telefono[4]["Authorization"])
        uscita = canale["releases"][0]
        self.assertEqual((["6"], "completed", "1.0.3"), (uscita["versionCodes"], uscita["status"], uscita["name"]))
        self.assertEqual(["Correzioni", "Fixes"], [n["text"] for n in uscita["releaseNotes"]])
        self.assertEqual(["ERROR_IF_IN_REVIEW"], self.server.chiamate[-1][2]["changesInReviewBehavior"])

    def test_versione_non_usa_la_rete(self):
        self.assertEqual((0, ""), self.lancia("versione"))
        self.assertEqual([], self.passi())

    def test_controlla_non_carica_e_non_conferma(self):
        self.assertEqual((0, ""), self.lancia("controlla"))
        self.assertEqual([("POST", "edits"), ("GET", "edits/7/tracks"), ("DELETE", "edits/7")], self.passi())

    def test_versione_gia_su_google_play(self):
        self.scrivi_versione("mobile", 5, "1.0.3")
        self.fermo("gia' su Google Play: mobile 5")

    def test_pacchetto_sbagliato(self):
        self.server.codici = [4]
        self.fermo("e' quello sbagliato")

    def test_canale_mancante(self):
        self.server.canali.pop()
        self.fermo("canali non trovati: wear:Orologio")

    def test_versioni_diverse(self):
        self.scrivi_versione("wear", 2006, "1.0.2")
        self.fermo("versioni diverse", modifica_aperta=False)

    def test_novita_mancanti_o_troppo_lunghe(self):
        file = self.radice / "docs/play/novita/1.0.3/en-US.txt"
        file.write_text("x" * 501)
        self.fermo("501 caratteri", modifica_aperta=False)
        file.unlink()
        self.fermo("mancano le novita'", modifica_aperta=False)

    def test_revisione_in_corso_non_si_annulla(self):
        self.server.in_revisione = True
        esito, errori = self.lancia()
        self.assertEqual(1, esito)
        self.assertIn("changes in review", errori)


if __name__ == "__main__":
    unittest.main()
