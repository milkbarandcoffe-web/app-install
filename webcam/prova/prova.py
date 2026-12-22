#!/usr/bin/env python3
"""Prova di ROBOT WEBCAM su un telefono Android simulato, insieme al robot browser e al controllore (versioni debug).

Uso: prova.py APK_BROWSER APK_CONTROLLORE APK_WEBCAM CARTELLA_ESITI
"""
import json, os, subprocess, sys, time

A, B, W, D = sys.argv[1:5]
BR, CO, WE = "com.dz.install.dz_app", "com.dz.robotb", "com.dz.webcam"
os.makedirs(D, exist_ok=True)
QUI = os.path.dirname(os.path.abspath(__file__))


def adb(*a, ok=True, entra=None):
    r = subprocess.run(["adb", *a], input=entra, capture_output=True, text=True, timeout=180)
    if ok and r.returncode:
        raise SystemExit("adb %s: %s %s" % (" ".join(a), r.stdout, r.stderr))
    return r.stdout.strip()


def sh(c, ok=True):
    return adb("shell", c, ok=ok)


def righe(cmd="webcam", da=0):
    try:
        return [x for x in map(json.loads, open(os.path.join(D, "ponte.log"))) if x.get("cmd") == cmd and x["t"] >= da]
    except FileNotFoundError:
        return []


def aspetta(cosa, f, sec):
    t = time.time()
    while time.time() - t < sec:
        if f():
            print("OK   %s (%.0f s)" % (cosa, time.time() - t), flush=True)
            return
        time.sleep(1)
    print("KO   %s: non successo in %d s" % (cosa, sec), flush=True)
    raise SystemExit(1)


def davanti():
    return "com.dz.install.BrowserActivity" in sh("dumpsys activity activities | grep -E 'ResumedActivity'", ok=False)


def servizio():
    return "com.dz.webcam/.Occhio" in sh("dumpsys activity services " + WE, ok=False)


def schermata(nome):
    with open(os.path.join(D, nome + ".png"), "wb") as o:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=o, timeout=60)


def pagina(**x):
    json.dump(x, open(os.path.join(D, "pagina.json"), "w"))


def comando(riga, gettone="GETTONE"):
    json.dump([{"riga": riga, "cmd": "webcam", "testo": "http://10.0.2.2:8765/exec|" + gettone}], open(os.path.join(D, "azioni.json"), "w"))


def esito(riga, da):
    return [e for x in righe("guardia", da) for e in x.get("esiti", []) if e["riga"] == riga]


server = subprocess.Popen([sys.executable, os.path.join(QUI, "..", "..", "robotb", "prova", "ponte.py"), D])
try:
    adb("logcat", "-c", ok=False)
    for x in (A, B):
        adb("install", "-r", x)
    prefs = ('<?xml version="1.0" encoding="utf-8"?><map><boolean name="robot" value="true" /><boolean name="allarmeAuto" value="false" />'
             '<string name="ponte">http://10.0.2.2:8765/exec</string><string name="pin">PROVA</string>'
             '<string name="ultima">http://10.0.2.2:8765/</string></map>')
    adb("shell", "run-as %s sh -c 'mkdir -p shared_prefs && cat > shared_prefs/abx.xml'" % BR, entra=prefs)
    sh("pm grant %s android.permission.POST_NOTIFICATIONS" % BR, ok=False)
    sh("appops set %s SYSTEM_ALERT_WINDOW allow" % BR)
    sh("dumpsys deviceidle whitelist +" + BR)
    sh("settings put secure enabled_accessibility_services " + CO + "/com.dz.robotb.Guardiano")
    sh("settings put secure accessibility_enabled 1")
    aspetta("robot in funzione: browser davanti", davanti, 120)
    aspetta("il controllore parla col ponte", lambda: righe("guardia"), 60)

    t = time.time()
    comando(1)
    aspetta("1. app non installata: lo dice", lambda: [e for e in esito(1, t) if not e["ok"] and "non e installata" in e["msg"]], 60)

    adb("install", "-r", W)
    pagina(vai=True, luce=False, davanti=False, ascolto=False)
    t = time.time()
    comando(2)
    aspetta("2. senza permessi: dice quale manca", lambda: [x for x in righe(da=t) if "Fotocamera" in x.get("err", "")], 60)
    assert not servizio(), "KO   2. accesa senza permessi"

    for p in ("CAMERA", "RECORD_AUDIO", "POST_NOTIFICATIONS"):
        sh("pm grant %s android.permission.%s" % (WE, p))
    sh("appops set %s SYSTEM_ALERT_WINDOW allow" % WE)
    aspetta("   browser di nuovo davanti", davanti, 30)
    sh("input keyevent KEYCODE_SLEEP")
    time.sleep(3)
    t = time.time()
    comando(3)
    aspetta("3. a schermo spento: arriva la prima foto", lambda: [x for x in righe(da=t) if x.get("foto_byte", 0) > 5000], 90)
    aspetta("   il browser torna davanti", davanti, 20)
    n = len([x for x in righe(da=t) if x.get("foto_byte")])
    t1 = time.time()
    time.sleep(40)
    f = [x for x in righe(da=t1) if x.get("foto_byte")]
    print("     foto in 40 s col browser davanti: %d, byte %s" % (len(f), [x["foto_byte"] for x in f]), flush=True)
    assert 5 <= len(f) <= 9, "KO   3. numero di foto"
    assert davanti() and servizio(), "KO   3. browser non davanti"
    assert not [x for x in righe(da=t) if x.get("audio_byte")], "KO   3. manda audio senza richiesta"
    schermata("webcam-accesa")
    print("OK   3. foto ogni 5 s, browser davanti, niente audio", flush=True)

    pagina(vai=True, luce=True, davanti=False, ascolto=True)
    t = time.time()
    aspetta("4. ASCOLTA: arriva l'audio", lambda: len([x for x in righe(da=t) if x.get("audio_byte") == 64000]) >= 3, 60)
    schermata("microfono-acceso")
    pagina(vai=True, luce=False, davanti=True, ascolto=False)
    time.sleep(15)
    t = time.time()
    aspetta("5. fotocamera davanti: altre foto", lambda: len([x for x in righe(da=t) if x.get("foto_byte")]) >= 2, 40)
    assert not [x for x in righe(da=t) if x.get("audio_byte")], "KO   5. audio ancora acceso"
    assert not [x for x in righe(da=t) if x.get("err")], "KO   5. errori della fotocamera"

    pagina(vai=False)
    aspetta("6. pagina chiusa: si spegne", lambda: not servizio(), 20)
    t = time.time()
    time.sleep(12)
    assert not righe(da=t), "KO   6. manda ancora"
    assert davanti(), "KO   6. browser non davanti"

    pagina(vai=True)
    t = time.time()
    comando(4, "VECCHIO")
    aspetta("7. gettone vecchio: una chiamata e si spegne", lambda: righe(da=t) and not servizio(), 60)
    assert not sh("logcat -d -b crash", ok=False).count(WE), "KO   crash della webcam"
    print("TUTTO OK", flush=True)
finally:
    server.kill()
    log = adb("logcat", "-d", ok=False)
    open(os.path.join(D, "logcat.txt"), "w").write(log)
    chi = ("WEBCAM", "ROBOTB", "com.dz.webcam", "AndroidRuntime")
    print("\n".join([r for r in log.splitlines() if any(c in r for c in chi)][-150:]))
