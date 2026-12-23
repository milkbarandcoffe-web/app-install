#!/usr/bin/env python3
"""Ponte finto per la prova sul telefono simulato: segna ogni chiamata in ponte.log e consegna le azioni scritte in azioni.json."""
import base64, json, os, sys, time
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
        if self.path.startswith("/clic"):   # il tasto verde della pagina: il tocco e arrivato
            with open(os.path.join(D, "ponte.log"), "a") as o:
                o.write(json.dumps({"cmd": "clic", "t": time.time()}) + "\n")
        self._manda("""<html><head><meta name="viewport" content="width=device-width"></head><body>pagina di prova
<button style="position:absolute;left:25%;top:30%;width:40%;height:20%;background:#00ff00;color:#00ff00;border:0;border-radius:0"
 onclick="new Image().src='/clic?'+Date.now()">TASTO</button>
<input aria-label="NOME" style="position:absolute;left:25%;top:60%;width:40%;height:20%;background:#0000ff;color:#0000ff;border:0;border-radius:0;outline:0;caret-color:#0000ff"></body></html>""", "text/html")

    def do_POST(self):
        b = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))) or "{}")
        r = {"ok": True}
        if b.get("cmd") == "guardia":
            r.update(azioni=[], foto=False, apkAuto=False)
            f = os.path.join(D, "spie.json")   # come ROBOT-X: rosso, arancio, eta
            if os.path.exists(f):
                r["spie"] = json.load(open(f))
            f = os.path.join(D, "saluti.json")   # come ROBOT-X 0.5.19: frasi e volume della voce
            if os.path.exists(f):
                r["saluti"] = json.load(open(f))
            if os.path.exists(os.path.join(D, "vuole-foto")):
                r["foto"] = True
            if b.get("foto"):
                open(os.path.join(D, "foto-controllore.jpg"), "wb").write(base64.b64decode(b["foto"]))
            f = os.path.join(D, "azioni.json")
            if os.path.exists(f) and "controllore" in b.get("apk", ""):
                r["azioni"] = json.load(open(f))
                os.remove(f)
            f = os.path.join(D, "rete.json")   # dove sta la stampante (come ROBOT-X 0.5.15); senza file risponde come il ponte vecchio
            if os.path.exists(f):
                r["rete"] = json.load(open(f))
        elif b.get("cmd") == "comandi":
            r["comandi"] = []
            f = os.path.join(D, "comandi.json")
            if os.path.exists(f):
                r["comandi"] = json.load(open(f))
                os.remove(f)
        elif b.get("cmd") == "stampe":
            r["jobs"] = []
        elif b.get("cmd") == "webcam":   # come ORDINI-X/Webcam.gs: la pagina finta sta in pagina.json (vai, luce, davanti, ascolto)
            f = os.path.join(D, "pagina.json")
            r.update(json.load(open(f)) if b.get("t") == "GETTONE" and os.path.exists(f) else {"vai": False})
            for x, e in (("foto", "jpg"), ("audio", "ulaw")):
                if b.get(x):
                    d = base64.b64decode(b.pop(x))
                    open(os.path.join(D, "%s-%d.%s" % (x, b["n"], e)), "wb").write(d)
                    b[x + "_byte"] = len(d)
        if b.get("cmd") == "stato" and b.get("foto"):
            open(os.path.join(D, "foto-browser.jpg"), "wb").write(base64.b64decode(b["foto"]))
        b.pop("foto", None)
        b.pop("elementi", None)
        with open(os.path.join(D, "ponte.log"), "a") as o:
            o.write(json.dumps({**b, "t": time.time()}) + "\n")
        self._manda(json.dumps(r), "application/json")

    def log_message(self, *a):
        pass


ThreadingHTTPServer(("0.0.0.0", 8765), H).serve_forever()
