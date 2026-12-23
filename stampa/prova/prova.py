#!/usr/bin/env python3
"""Prova di SERVER-STAMPA su un telefono Android simulato: PRINT-X finto (porta 8765) e stampante finta (porta 9100) sul computer.

Uso: prova.py APK_STAMPA CARTELLA_ESITI
"""
import base64, json, os, socketserver, subprocess, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

APK, D = sys.argv[1:3]
P = "com.dz.stampa"
os.makedirs(D, exist_ok=True)

L = threading.RLock()
CODA, DATI, FATTI, CARTA, RICHIESTE = {}, {}, {}, [], []   # CODA id -> stato; FATTI id -> [(ok, msg)]
OPZ = {"giu": False, "perdi_esiti": False, "perdi_lavori": 0, "rotto": False, "chiave": "", "attivo": True}
STAMPA = {"accesa": True}


class PrintX(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a): pass

    def testo(self, code, t, **h):
        b = t.encode()
        self.send_response(code)
        for k, v in h.items(): self.send_header(k, v)
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def do_GET(self):
        q = {k: v[0] for k, v in parse_qs(urlparse(self.path).query, keep_blank_values=True).items()}
        if self.path.startswith("/exec"):   # come Google: prima un 302
            return self.testo(302, "", Location="http://10.0.2.2:8765/risposta" + self.path[5:])
        api = q.get("api")
        with L: RICHIESTE.append((time.time(), api, q))
        if OPZ["rotto"]: return self.testo(200, "<!DOCTYPE html><title>Errore</title>")
        if api == "collega":
            if q["codice"] != "482913": return self.testo(200, "Errore: Codice sbagliato.")
            OPZ["chiave"] = "CHIAVE1"
            return self.testo(200, json.dumps({"ok": True, "k": "CHIAVE1"}))
        if q.get("k") != OPZ["chiave"]: return self.testo(200, json.dumps({"ok": False, "scollegato": True}))
        if api == "srvgiro": return self.testo(200, json.dumps({"ok": True, "stampante": {"ip": "10.0.2.2", "wifi": "PROVA", "giu": 0}}))
        if api == "srvdone":
            with L:
                if OPZ["perdi_esiti"]: return self.testo(500, "")
                FATTI.setdefault(q["id"], []).append((q["ok"], q["msg"]))
                CODA[q["id"]] = "stampato" if q["ok"] == "1" else "riprova"
            return self.testo(200, json.dumps({"ok": True}))
        mano, fine, jobs = q.get("mano", "").split(","), time.time() + 8, []
        while time.time() < fine and not jobs and OPZ["attivo"]:
            with L:
                jobs = [i for i, s in CODA.items() if s == "da stampare" or (s == "in stampa" and i not in mano)]
                for i in jobs: CODA[i] = "in stampa"
            if not jobs: time.sleep(0.2)
        if jobs and OPZ["perdi_lavori"]:
            OPZ["perdi_lavori"] -= 1
            return self.testo(500, "")
        self.testo(200, json.dumps({"ok": True, "attivo": OPZ["attivo"], "pausa": False, "stampante": {"ip": "10.0.2.2", "wifi": "PROVA", "giu": 0},
                                    "jobs": [{"id": i, "tipo": "comanda", "copie": 1, "dati": DATI[i]} for i in jobs]}))


class Stampante(socketserver.BaseRequestHandler):
    def handle(self):
        b = b""
        while True:
            x = self.request.recv(65536)
            if not x: break
            b += x
        with L: CARTA.append((time.time(), b))


class Rete(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


def stampante(accesa):
    if accesa:
        STAMPA["s"] = Rete(("0.0.0.0", 9100), Stampante)
        threading.Thread(target=STAMPA["s"].serve_forever, daemon=True).start()
    else:
        STAMPA["s"].shutdown()
        STAMPA["s"].server_close()


def biglietto(i, nome, raster=None):
    with L:
        DATI[i] = {"nome": nome, "ip": "10.0.2.2", "porta": "9100", "wifi": "PROVA", **({"raster": raster} if raster else {"righe": ["# " + nome, "-", "riga"]})}
        CODA[i] = "da stampare"
    return time.time()


def carta(nome): return [x for x in CARTA if nome.encode() in x[1]]


def adb(*a, ok=True):
    r = subprocess.run(["adb", *a], capture_output=True, text=True, timeout=180)
    if ok and r.returncode: raise SystemExit("adb %s: %s %s" % (" ".join(a), r.stdout, r.stderr))
    return r.stdout.strip()


def sh(c, ok=True): return adb("shell", c, ok=ok)


def aspetta(cosa, f, sec):
    t = time.time()
    while time.time() - t < sec:
        if f():
            print("OK   %s (%.1f s)" % (cosa, time.time() - t), flush=True)
            return
        time.sleep(0.2)
    print("KO   %s: non successo in %d s" % (cosa, sec), flush=True)
    raise SystemExit(1)


def controlla(cosa, vero):
    print(("OK   " if vero else "KO   ") + cosa, flush=True)
    if not vero: raise SystemExit(1)


def servizio(): return "com.dz.stampa/.Servizio" in sh("dumpsys activity services " + P, ok=False)


def schermata(nome):
    with open(os.path.join(D, nome + ".png"), "wb") as o: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=o, timeout=60)


def tocca(scritta):
    import re
    sh("uiautomator dump /sdcard/v.xml", ok=False)
    x = sh("cat /sdcard/v.xml", ok=False)
    m = re.search(r'text="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % scritta, x)
    if not m: return False
    a = list(map(int, m.groups()))
    sh("input tap %d %d" % ((a[0] + a[2]) // 2, (a[1] + a[3]) // 2))
    return True


threading.Thread(target=ThreadingHTTPServer(("0.0.0.0", 8765), PrintX).serve_forever, daemon=True).start()
stampante(True)
try:
    adb("logcat", "-c", ok=False)
    adb("install", "-r", APK)
    sh("pm grant %s android.permission.POST_NOTIFICATIONS" % P)
    sh("dumpsys deviceidle whitelist +" + P)
    sh("am start -n %s/.MainActivity" % P)
    time.sleep(4)
    controlla("senza collegamento non parte niente", not servizio() and not RICHIESTE)
    schermata("1-codice")
    aspetta("campo CODICE", lambda: tocca("CODICE"), 20)
    sh("input text 111111")
    aspetta("tasto COLLEGA", lambda: tocca("COLLEGA"), 20)
    aspetta("codice sbagliato mandato", lambda: any(r[1] == "collega" for r in RICHIESTE), 20)
    time.sleep(1)
    schermata("2-sbagliato")
    controlla("codice sbagliato: non parte", not servizio())
    aspetta("campo di nuovo", lambda: tocca("111111"), 20)
    for _ in range(6): sh("input keyevent KEYCODE_MOVE_END KEYCODE_DEL")
    sh("input text 482913")
    aspetta("tasto COLLEGA", lambda: tocca("COLLEGA"), 20)
    aspetta("collegato: in ascolto", lambda: any(r[1] == "srvpending" for r in RICHIESTE) and servizio(), 30)

    px = bytes(range(256)) * 18   # 64 byte x 72 righe
    t = biglietto("x01", "UNO", {"w": 512, "h": 72, "b64": base64.b64encode(px).decode()})
    aspetta("1. biglietto a immagine sulla carta", lambda: CARTA, 15)
    print("     dalla coda alla carta: %.1f s" % (CARTA[0][0] - t), flush=True)
    b = CARTA[0][1]
    controlla("   byte giusti: inizio, immagine, taglio", b == b"\x1b@\x1ba\x01" + b"\x1dv0\x00" + bytes([64, 0, 72, 0]) + px + b"\x1ba\x00" + b"\x1dV\x42\x00")
    aspetta("   esito a PRINT-X", lambda: FATTI.get("x01") == [("1", "stampata dal server")], 15)

    biglietto("x02", "DUE A"); biglietto("x03", "DUE B")
    aspetta("2. due insieme: escono tutti e due", lambda: carta("DUE A") and carta("DUE B"), 20)
    controlla("   prima il primo", carta("DUE A")[0][0] < carta("DUE B")[0][0])
    aspetta("   esiti", lambda: "x02" in FATTI and "x03" in FATTI, 15)

    sh("input keyevent KEYCODE_HOME"); sh("input keyevent KEYCODE_SLEEP"); time.sleep(5)
    t = biglietto("x04", "SCHERMO SPENTO")
    aspetta("3. app chiusa e schermo spento", lambda: carta("SCHERMO SPENTO"), 20)

    OPZ["perdi_esiti"] = True
    biglietto("x05", "ESITO PERSO")
    aspetta("4. esito perso: stampato", lambda: carta("ESITO PERSO"), 20)
    sh("am force-stop " + P)          # il telefono si spegne prima di aver detto "stampato"
    time.sleep(2)
    OPZ["perdi_esiti"] = False
    sh("am start -n %s/.MainActivity" % P)
    aspetta("   dopo il riavvio l'esito arriva", lambda: CODA["x05"] == "stampato", 40)
    time.sleep(5)
    controlla("   un biglietto solo", len(carta("ESITO PERSO")) == 1)

    OPZ["perdi_lavori"] = 1
    biglietto("x06", "RISPOSTA PERSA")
    aspetta("5. risposta di PRINT-X persa: esce lo stesso", lambda: carta("RISPOSTA PERSA"), 40)
    time.sleep(3)
    controlla("   una volta sola", len(carta("RISPOSTA PERSA")) == 1)

    stampante(False)
    biglietto("x07", "STAMPANTE SPENTA")
    aspetta("6. stampante spenta: esito non riuscito col motivo", lambda: [x for x in FATTI.get("x07", []) if x[0] == "0" and "non raggiungibile" in x[1]], 60)
    schermata("3-stampante-spenta")
    stampante(True)
    with L: CODA["x07"] = "da stampare"
    aspetta("   riaccesa: esce", lambda: carta("STAMPANTE SPENTA"), 30)

    OPZ["rotto"] = True; time.sleep(20); OPZ["rotto"] = False
    biglietto("x08", "DOPO GUASTO")
    aspetta("7. PRINT-X guasto per 20 s: riprende da solo", lambda: carta("DOPO GUASTO"), 45)

    adb("install", "-r", APK)
    n = len(RICHIESTE)
    aspetta("8. app aggiornata: riparte da sola", lambda: servizio() and any(r[1] == "srvpending" for r in RICHIESTE[n:]), 60)

    OPZ["attivo"] = False; time.sleep(12); n = len(RICHIESTE); time.sleep(30)
    c = len([r for r in RICHIESTE[n:] if r[1] == "srvpending"])
    controlla("9. in riserva: chiede ogni 10 s circa (%d in 30 s)" % c, 2 <= c <= 4)
    OPZ["attivo"] = True

    subprocess.run(["adb", "reboot"], timeout=60)
    time.sleep(15)
    adb("wait-for-device")
    n = len(RICHIESTE)
    aspetta("10. telefono riavviato: riparte da sola", lambda: any(r[1] == "srvpending" for r in RICHIESTE[n:]), 240)
    biglietto("x09", "DOPO RIAVVIO")
    aspetta("    e stampa", lambda: carta("DOPO RIAVVIO"), 40)
    aspetta("    schermo pronto", lambda: sh("getprop sys.boot_completed", ok=False) == "1", 120)
    sh("input keyevent KEYCODE_WAKEUP"); sh("wm dismiss-keyguard", ok=False)
    sh("am start -n %s/.MainActivity" % P); time.sleep(6)
    schermata("4-in-ascolto")

    OPZ["chiave"] = "ALTRA"
    aspetta("11. collegato un altro telefono: questo smette", lambda: not servizio(), 40)
    n = len(RICHIESTE); time.sleep(12)
    controlla("    e non chiede piu niente", len(RICHIESTE) == n)
    schermata("5-scollegato")
    controlla("nessun crash", not sh("logcat -d -b crash", ok=False).count(P))
    controlla("mai due volte lo stesso biglietto", all(len(carta(x)) == 1 for x in ("DUE A", "DUE B", "SCHERMO SPENTO", "ESITO PERSO", "RISPOSTA PERSA", "STAMPANTE SPENTA", "DOPO GUASTO", "DOPO RIAVVIO")))
    print("TUTTO OK", flush=True)
finally:
    log = adb("logcat", "-d", ok=False)
    open(os.path.join(D, "logcat.txt"), "w").write(log)
    print("\n".join([r for r in log.splitlines() if any(c in r for c in (" STAMPA ", "STAMPA  :", P, "AndroidRuntime"))][-120:]))
