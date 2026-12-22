#!/usr/bin/env python3
"""Prova dei due APK (versione debug: per il controllore un minuto dura 6 secondi) su un telefono Android simulato.

Uso: prova.py APK_BROWSER APK_CONTROLLORE CARTELLA_ESITI
"""
import json, os, subprocess, sys, time

A, B, D = sys.argv[1:4]
BR, CO = "com.dz.install.dz_app", "com.dz.robotb"
ACC_A = BR + "/com.dz.install.Guardiano"
ACC_B = CO + "/com.dz.robotb.Guardiano"
os.makedirs(D, exist_ok=True)


def adb(*a, ok=True, entra=None):
    r = subprocess.run(["adb", *a], input=entra, capture_output=True, text=True, timeout=180)
    if ok and r.returncode:
        raise SystemExit("adb %s: %s %s" % (" ".join(a), r.stdout, r.stderr))
    return r.stdout.strip()


def sh(c, ok=True):
    return adb("shell", c, ok=ok)


def pid():
    return sh("pidof " + BR, ok=False)


def davanti():
    return "com.dz.install.BrowserActivity" in sh("dumpsys activity activities | grep -E 'ResumedActivity'", ok=False)


def aspetta(cosa, f, sec):
    t = time.time()
    while time.time() - t < sec:
        if f():
            print("OK   %s (%.0f s)" % (cosa, time.time() - t), flush=True)
            return
        time.sleep(1)
    print("KO   %s: non successo in %d s" % (cosa, sec), flush=True)
    raise SystemExit(1)


def ponte():
    try:
        return [json.loads(x) for x in open(os.path.join(D, "ponte.log"))]
    except FileNotFoundError:
        return []


def guardie(da, controllore):
    return [x for x in ponte() if x["t"] >= da and x.get("cmd") == "guardia" and ("controllore" in x.get("apk", "")) == controllore]


def accessibilita(*s):
    sh("settings put secure enabled_accessibility_services '%s'" % ":".join(s))
    sh("settings put secure accessibility_enabled 1")


server = subprocess.Popen([sys.executable, os.path.join(os.path.dirname(os.path.abspath(__file__)), "ponte.py"), D])
try:
    adb("logcat", "-c", ok=False)
    adb("install", "-r", A)
    adb("install", "-r", B)
    prefs = ('<?xml version="1.0" encoding="utf-8"?><map><boolean name="robot" value="true" /><boolean name="allarmeAuto" value="false" />'
             '<string name="ponte">http://10.0.2.2:8765/exec</string><string name="pin">PROVA</string>'
             '<string name="ultima">http://10.0.2.2:8765/</string></map>')
    adb("shell", "run-as %s sh -c 'mkdir -p shared_prefs && cat > shared_prefs/abx.xml'" % BR, entra=prefs)
    for p in ("android.permission.POST_NOTIFICATIONS",):
        sh("pm grant %s %s" % (BR, p), ok=False)
    sh("appops set %s SYSTEM_ALERT_WINDOW allow" % BR)
    sh("dumpsys deviceidle whitelist +" + BR)

    # 1. solo il controllore: trova il browser chiuso e lo apre
    accessibilita(ACC_B)
    aspetta("1. browser chiuso: il controllore lo apre", davanti, 90)
    t = time.time()
    aspetta("2. il controllore parla col ponte", lambda: guardie(t, True), 60)
    aspetta("   il browser parla col ponte", lambda: [x for x in ponte() if x.get("cmd") == "comandi" and x["t"] > t], 60)

    # 3. sano: in 90 secondi (15 'minuti') non deve toccare niente
    p = pid()
    time.sleep(90)
    assert pid() == p and davanti(), "KO   3. ha toccato un browser sano"
    print("OK   3. browser sano: non toccato per 90 s", flush=True)

    # 4. app chiusa di forza (come toglierla dai recenti)
    sh("am force-stop " + BR)
    aspetta("4. app chiusa: riaperta", davanti, 90)
    time.sleep(25)

    # 5. processo congelato: non risponde a niente, va chiuso dal freno e riaperto
    p = pid()
    sh("run-as %s kill -STOP %s" % (BR, p.split()[0]))
    aspetta("5. processo congelato: chiuso a forza", lambda: p.split()[0] not in pid().split(), 150)
    aspetta("   e riaperto", davanti, 60)
    assert sh("pidof " + CO, ok=False), "KO   il controllore e morto col browser"
    time.sleep(25)

    # 6. comando dal foglio (riga VG-)
    p, t = pid(), time.time()
    json.dump([{"riga": 7, "cmd": "riavvia_app", "testo": ""}], open(os.path.join(D, "azioni.json"), "w"))
    aspetta("6. comando riavvia_app dal foglio: esito tornato", lambda: [x for x in guardie(t, True) if any(e["riga"] == 7 and e["ok"] for e in x.get("esiti", []))], 90)
    aspetta("   browser riaperto, processo nuovo", lambda: davanti() and pid() != p, 60)

    # 7. guardiano vecchio come riserva: zitto finche c'e il controllore, riprende se il controllore sparisce
    accessibilita(ACC_B, ACC_A)
    t = time.time()
    time.sleep(75)
    assert not guardie(t, False), "KO   7. lavorano in due insieme"
    assert guardie(t, True), "KO   7. il controllore si e fermato"
    print("OK   7. riserva zitta finche il controllore lavora", flush=True)
    accessibilita(ACC_A)
    t = time.time()
    aspetta("8. controllore spento: riprende la riserva", lambda: guardie(t, False), 200)
    print("TUTTO OK", flush=True)
finally:
    server.kill()
    log = adb("logcat", "-d", ok=False)
    open(os.path.join(D, "logcat.txt"), "w").write(log)
    print("--- registro del telefono (righe dei due APK)")
    chi = ("ROBOTB", "robotb", "dz.install", "AndroidRuntime", "com.dz.")
    print("\n".join([x[:300] for x in log.splitlines() if any(c in x for c in chi)][-150:]))
    print("--- davanti:", sh("dumpsys activity activities | grep -E 'ResumedActivity'", ok=False))
    print("--- accessibilita:", sh("dumpsys accessibility | grep -iE 'bound services|enabled services|binding|crashed'", ok=False))
    print("--- chiamate al ponte:", len(ponte()), [x.get("cmd") for x in ponte()][-20:], flush=True)
    with open(os.path.join(D, "schermo.png"), "wb") as o:
        o.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
