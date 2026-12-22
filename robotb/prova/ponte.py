#!/usr/bin/env python3
"""Ponte finto per la prova sul telefono simulato: segna ogni chiamata in ponte.log e consegna le azioni scritte in azioni.json."""
import json, os, sys, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

D = sys.argv[1]


class H(BaseHTTPRequestHandler):
    def _manda(self, testo, tipo):
        b = testo.encode()
        self.send_response(200)
        self.send_header("Content-Type", tipo)
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def do_GET(self):
        self._manda("<html><body>pagina di prova</body></html>", "text/html")

    def do_POST(self):
        b = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))) or "{}")
        r = {"ok": True}
        if b.get("cmd") == "guardia":
            r.update(azioni=[], foto=False, apkAuto=False)
            f = os.path.join(D, "azioni.json")
            if os.path.exists(f) and "controllore" in b.get("apk", ""):
                r["azioni"] = json.load(open(f))
                os.remove(f)
        elif b.get("cmd") == "comandi":
            r["comandi"] = []
        elif b.get("cmd") == "stampe":
            r["jobs"] = []
        b.pop("foto", None)
        b.pop("elementi", None)
        with open(os.path.join(D, "ponte.log"), "a") as o:
            o.write(json.dumps({"t": time.time(), **b}) + "\n")
        self._manda(json.dumps(r), "application/json")

    def log_message(self, *a):
        pass


ThreadingHTTPServer(("0.0.0.0", 8765), H).serve_forever()
