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


def schermo(foto=None, blu=False):
    """Centro del tasto verde e centro dell'improntina rosa sullo schermo (frazioni 0-1), None se non ci sono."""
    d = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True).stdout
    w, h = int.from_bytes(d[0:4], "little"), int.from_bytes(d[4:8], "little")
    d = d[len(d) - w * h * 4:]
    v, g = [], []
    for i in range(0, w * h * 4, 4):
        a, b, c = d[i], d[i + 1], d[i + 2]
        if blu:   # il campo NOME e blu, il tasto verde
            b, c = c, b
        if b > 240 and a < 20 and c < 20:
            v.append((i // 4 % w, i // 4 // w))
        elif 60 <= a <= 190:   # rosa trasparente: solo lei porta rosso sul tasto verde o sul campo blu
            g.append((i // 4 % w, i // 4 // w))
    if v:   # solo dentro il tasto: altrove la pagina ha altri colori
        x0, x1, y0, y1 = min(q[0] for q in v), max(q[0] for q in v), min(q[1] for q in v), max(q[1] for q in v)
        g = [q for q in g if x0 <= q[0] <= x1 and y0 <= q[1] <= y1]
    centro = lambda p: ((min(q[0] for q in p) + max(q[0] for q in p)) / 2 / w, (min(q[1] for q in p) + max(q[1] for q in p)) / 2 / h) if len(p) > 40 else None
    if foto:
        with open(os.path.join(D, foto), "wb") as f:
            f.write(b"P6 %d %d 255\n" % (w, h) + b"".join(d[i:i + 3] for i in range(0, w * h * 4, 4)))
        print("     %s: %dx%d, tasto %s, improntina %s (%d punti)" % (foto, w, h, centro(v), centro(g), len(g)), flush=True)
    return centro(v), centro(g)


def improntina(chi, blu=False):
    schermo("improntina-%s.ppm" % chi.replace(" ", "-"), blu)

    def c():
        v, g = schermo(blu=blu)
        return v and g and abs(v[0] - g[0]) < 0.02 and abs(v[1] - g[1]) < 0.02
    aspetta("   improntina di %s al centro del tasto" % chi, c, 40)
    aspetta("   e poi sparisce", lambda: schermo(blu=blu)[1] is None, 30)


def luce_piena():
    f = sh("dumpsys window windows", ok=False)
    return any("BrowserActivity" in x[:200] and "sbrt=1.0" in x for x in f.split("Window #"))


def luce(titolo):
    """Luce chiesta dalla finestra col titolo dato, None se non c'e."""
    for x in sh("dumpsys window windows", ok=False).split("Window #"):
        if titolo in x[:200] and "sbrt=" in x:
            return float(x.split("sbrt=")[1].split()[0].rstrip("}"))


def intero(tinta, titolo, foto):
    """Aspetta un lampo e controlla che riempia lo schermo (bordi e angoli) e che la sua luce sia quasi al minimo."""
    t = time.time()
    while time.time() - t < 90:
        d = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True).stdout
        w, h = int.from_bytes(d[0:4], "little"), int.from_bytes(d[4:8], "little")
        o = len(d) - w * h * 4
        px = lambda x, y: tuple(d[o + (y * w + x) * 4:o + (y * w + x) * 4 + 3])
        if o >= 0 and w and px(5, h // 4) == tinta:
            l = luce(titolo)
            pieno = all(px(x, y) == tinta for x in (5, w // 2, w - 6) for y in (h // 10, h // 4, h * 3 // 4, h * 9 // 10))
            with open(os.path.join(D, foto), "wb") as f:
                f.write(d)
            print("     lampo: schermo intero %s, luce %s" % (pieno, l), flush=True)
            assert pieno, "KO   3g. il lampo non riempie lo schermo"
            if l is not None:   # None = lampo gia finito quando si legge la luce: si aspetta il prossimo
                assert l == 0.05, "KO   3g. luce del lampo"
                return
        time.sleep(0.2)
    raise SystemExit("KO   3g. lampo mai fotografato con la sua luce")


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

    # 3b. improntina dove si tocca: click del browser e tocco del controllore (Daniel, 23/12/2026). Il tocco deve arrivare al tasto.
    clic = lambda da: [x for x in ponte() if x.get("cmd") == "clic" and x["t"] >= da]
    t = time.time()
    json.dump([{"riga": 20, "id": "P-1", "cmd": "click", "testo": "TASTO"}], open(os.path.join(D, "comandi.json"), "w"))
    aspetta("3b. click del browser arrivato al tasto", lambda: clic(t), 60)
    improntina("robot browser")
    json.dump([{"riga": 25, "id": "P-0", "cmd": "type", "testo": "NOME :: x"}], open(os.path.join(D, "comandi.json"), "w"))
    improntina("robot browser nel campo", True)
    v, t = schermo()[0], time.time()
    v0 = v
    json.dump([{"riga": 21, "cmd": "tocca", "testo": "%.4f,%.4f" % v}], open(os.path.join(D, "azioni.json"), "w"))
    aspetta("    tocco del controllore arrivato al tasto", lambda: clic(t), 60)
    improntina("controllore")
    for f in ("foto-browser.jpg", "foto-controllore.jpg"):
        if os.path.exists(os.path.join(D, f)): os.remove(os.path.join(D, f))
    open(os.path.join(D, "vuole-foto"), "w").close()   # come la pagina ROBOT > SCHERMO aperta: da guardare, con l'improntina disegnata
    json.dump([{"riga": 26, "id": "P-00", "cmd": "click", "testo": "TASTO"}], open(os.path.join(D, "comandi.json"), "w"))
    aspetta("    foto del browser e del controllore", lambda: all(os.path.exists(os.path.join(D, f)) for f in ("foto-browser.jpg", "foto-controllore.jpg")), 60)
    time.sleep(4)
    os.remove(os.path.join(D, "vuole-foto"))
    t = time.time() - 0.001
    json.dump([{"riga": 27, "cmd": "tocca", "testo": "%.4f,%.4f" % v}], open(os.path.join(D, "azioni.json"), "w"))
    aspetta("    e i tocchi continuano ad arrivare", lambda: clic(t), 60)
    assert len(clic(t)) == 1, "KO   il tocco e arrivato %d volte" % len(clic(t))

    # 3c. luce piena solo con l'avviso davanti
    assert not luce_piena(), "KO   3c. luce piena senza avviso"
    json.dump([{"riga": 22, "id": "P-2", "cmd": "allarme", "testo": "foto|PROVA"}], open(os.path.join(D, "comandi.json"), "w"))
    aspetta("3c. avviso arancione: luce piena", luce_piena, 60)
    json.dump([{"riga": 23, "id": "P-3", "cmd": "allarme", "testo": "spento"}], open(os.path.join(D, "comandi.json"), "w"))
    aspetta("    avviso spento: luce come prima", lambda: not luce_piena(), 60)

    # 3g. lampi a schermo spento (Spie.java): verde ogni minuto, arancione e rosso ogni 20 s, poi lo schermo si rispegne
    sveglio = lambda: "mWakefulness=Awake" in sh("dumpsys power", ok=False)
    comando = lambda n, c, t: json.dump([{"riga": n, "id": "P-%d" % n, "cmd": c, "testo": t}], open(os.path.join(D, "comandi.json"), "w"))
    spie = lambda **x: json.dump(dict({"rosso": "", "arancio": [], "eta": 1000}, **x), open(os.path.join(D, "spie.json"), "w"))
    lampi = lambda c: sh("logcat -d -s ROBOTB:I", ok=False).count(": lampo " + c)

    def ritmo(c, sec, minimo, massimo):
        n, accesi, t = lampi(c), 0, time.time()
        while time.time() - t < sec:
            accesi += sveglio()
            time.sleep(0.5)
        k = lampi(c) - n
        print("     %s: %d lampi in %d s, schermo acceso %d volte su circa %d" % (c, k, sec, accesi, sec), flush=True)
        assert minimo <= k <= massimo, "KO   3g. lampi " + c
        aspetta("    schermo rispento", lambda: not sveglio(), 5)

    sh("locksettings set-disabled true", ok=False)
    sh("svc power stayon false")
    sh("settings put system screen_off_timeout 15000")
    comando(30, "schermo", "spento")
    aspetta("3g. schermo spento da solo", lambda: not sveglio(), 90)
    time.sleep(70)
    assert lampi("") == 0, "KO   3g. lampo senza sapere come vanno gli ordini"
    print("OK       ponte senza notizie degli ordini: nessun verde", flush=True)
    spie()
    aspetta("    primo lampo verde", lambda: lampi("VERDE") > 0, 40)
    ritmo("VERDE", 125, 2, 3)
    spie(arancio=[{"k": "A1", "t": "MARIO ROSSI, domani 09:30"}])
    aspetta("    primo lampo arancione", lambda: lampi("ARANCIO") > 0, 60)
    ritmo("ARANCIO", 62, 2, 4)
    spie(rosso="ORDINE NON ENTRATO", arancio=[{"k": "A1", "t": "MARIO ROSSI, domani 09:30"}])
    aspetta("    primo lampo rosso", lambda: lampi("ROSSO") > 0, 60)
    ritmo("ROSSO", 62, 2, 4)
    azione = lambda n, c, t: json.dump([{"riga": n, "cmd": c, "testo": t}], open(os.path.join(D, "azioni.json"), "w"))
    flash = lambda: [int(x.split(" ms")[0]) for x in sh("logcat -d -s ROBOTB:I", ok=False).split("flash di ")[1:]]
    assert flash() and max(flash()) < 1000, "KO   3g. flash troppo lungo: %s" % flash()
    azione(40, "lampo", "3000")   # i tre colori uno dopo l'altro, lunghi per poterli fotografare
    for c, tinta in (("VERDE", (0, 0xC8, 0x53)), ("ROSSO", (0xD5, 0, 0)), ("ARANCIO", (0xFF, 0x8F, 0))):
        intero(tinta, "SPIA " + c, "lampo-%s.raw" % c.lower())
    time.sleep(6)
    n, g = len(flash()), [lampi(c) for c in ("VERDE", "ROSSO", "ARANCIO")]
    azione(41, "lampo", "300")
    aspetta("    comando lampo: verde, rosso e arancione", lambda: all(lampi(c) > k for c, k in zip(("VERDE", "ROSSO", "ARANCIO"), g)), 60)
    time.sleep(2)
    print("     durata dei flash: %s ms" % flash()[n:], flush=True)
    assert len(flash()) >= n + 3 and max(flash()[n:]) < 1000, "KO   3g. flash troppo lungo"
    aspetta("    schermo rispento", lambda: not sveglio(), 5)
    t = time.time()   # un lavoro del browser accende lo schermo e arriva in fondo
    comando(31, "click", "TASTO")
    aspetta("    click a schermo spento arrivato", lambda: clic(t), 60)
    spie(arancio=[{"k": "A1", "t": "MARIO ROSSI, domani 09:30"}])   # qualcuno accende il telefono: vede l'avviso, lo tocca, smette
    n = lampi("ARANCIO")
    aspetta("    di nuovo arancione", lambda: lampi("ARANCIO") > n and not sveglio(), 90)
    sh("input keyevent KEYCODE_WAKEUP")
    time.sleep(3)   # il velo del lampo se n'e andato, resta solo l'avviso
    aspetta("    telefono acceso a mano: avviso con il nome", lambda: "SPIA ARANCIO" in sh("dumpsys window windows", ok=False), 10)
    time.sleep(1)
    with open(os.path.join(D, "arancione.png"), "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    sh("input tap 160 320")
    aspetta("    toccato: avviso via", lambda: "arancione toccato" in sh("logcat -d -s ROBOTB:I", ok=False) and "SPIA" not in sh("dumpsys window windows", ok=False), 10)
    n, v = lampi("ARANCIO"), lampi("VERDE")
    aspetta("    e torna il verde", lambda: lampi("VERDE") > v, 120)
    assert lampi("ARANCIO") == n, "KO   3g. arancione anche dopo il tocco"

    # 3h. vaschetta chantilly: schermo bianco che resta acceso, beep all'arrivo e poi ogni BEEP_MIN minuti; piu di uno = a rotazione, un tocco toglie quello
    vede = lambda: "SPIA BIANCO" in sh("dumpsys window windows", ok=False)
    conta = lambda x: sh("logcat -d -s ROBOTB:I", ok=False).count(x)
    aspetta("3h. schermo spento prima della prova", lambda: not sveglio(), 30)
    due = [{"k": "C1", "t": "NUOVA VASCHETTA CHANTILLY S\n\nMICHELA FINOTTO\nritiro oggi 10:00"},
           {"k": "C2", "t": "CHANTILLY: RISPOSTA DA LEGGERE\n\nMARIO ROSSI\nritiro oggi 11:00\n\n\"ok grazie, a che ora chiudete?\""}]
    # come sul Samsung vero: il wake lock del controllore non accende lo schermo, lo accende il browser
    sh("setprop log.tag.ROBOTB_BUIO DEBUG")
    spie(bianco=due[:1], volume=60, beepMin=10)   # nella prova un minuto dura 6 s: promemoria ogni 60 s
    aspetta("    avviso bianco a schermo acceso", lambda: vede() and sveglio(), 60)
    print("     luce dell'avviso bianco: %s" % luce("SPIA BIANCO"), flush=True)
    assert luce("SPIA BIANCO") == 0.05, "KO   3h. luce dell'avviso bianco"
    time.sleep(2)
    with open(os.path.join(D, "bianco-1.png"), "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    n = conta(": beep")
    assert n == 1, "KO   3h. all'arrivo un beep solo, sentiti %d" % n
    for _ in range(35):   # lo schermo si spegnerebbe dopo 15 s: deve restare acceso
        assert vede() and sveglio(), "KO   3h. avviso sparito da solo"
        time.sleep(1.8)
    k = conta(": beep") - n
    print("     %d beep in circa 65-90 s, avviso sempre davanti" % k, flush=True)
    assert 1 <= k <= 2, "KO   3h. beep"
    t = time.time()   # il robot lavora mentre l'avviso e aperto: il lavoro arriva in fondo e l'avviso torna
    comando(33, "click", "TASTO")
    aspetta("    click del robot arrivato con l'avviso aperto", lambda: clic(t), 60)
    aspetta("    avviso davanti dopo il lavoro", lambda: vede() and sveglio(), 90)
    t = time.time()   # comando da fuori: l'avviso si toglie, il tocco arriva alla pagina
    json.dump([{"riga": 24, "cmd": "tocca", "testo": "%.4f,%.4f" % v0}], open(os.path.join(D, "azioni.json"), "w"))
    aspetta("    tocco a distanza arrivato alla pagina, non all'avviso", lambda: clic(t), 60)
    assert conta("bianco toccato") == 0, "KO   3h. il tocco a distanza ha chiuso l'avviso"
    aspetta("    avviso di nuovo davanti", lambda: vede() and sveglio(), 60)
    time.sleep(1)
    sh("input tap 160 320")
    aspetta("    toccato: avviso via", lambda: conta("bianco toccato C1") == 1 and not vede(), 15)
    # quattro insieme: girano, si vede quanti sono, il tocco toglie solo quello davanti
    aspetta("    schermo a riposo prima dei quattro", lambda: not sveglio(), 30)
    n = conta(": beep")
    spie(bianco=due + [{"k": "C%d" % i, "t": "NUOVA VASCHETTA CHANTILLY L\n\nCLIENTE %d\nritiro oggi 1%d:00" % (i, i)} for i in (3, 4, 5)], volume=60, beepMin=100)
    for i, k in enumerate(("C2", "C3", "C4", "C5")):
        aspetta("    a rotazione: %s, %d di 4" % (k, i + 1), lambda: conta("bianco mostrato %s %d/4" % (k, i + 1)) >= 1 and vede(), 60 if i == 0 else 20)
        with open(os.path.join(D, "bianco-giro-%d.png" % (i + 1)), "wb") as f:
            f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    aspetta("    e ricomincia dal primo", lambda: conta("bianco mostrato C2 1/4") >= 2, 20)
    sh("input tap 160 320")   # subito dopo il cambio: era per quello di prima
    time.sleep(0.5)
    print("     tocco appena dopo il cambio: %d ignorati, %d presi" % (conta("tocco troppo presto"), conta("bianco toccato") - 1), flush=True)
    assert conta(": beep") - n == 1, "KO   3h. quattro avvisi insieme: un beep solo"
    for m in (3, 2, 1, 0):   # si toccano tutti, uno alla volta
        if conta("bianco toccato") - 1 >= 4 - m: continue
        time.sleep(2.5)
        sh("input tap 160 320")
        aspetta("    toccato, ne restano %d" % m, lambda: conta("bianco toccato") - 1 == 4 - m and vede() == (m > 0), 20)
    aspetta("    schermo di nuovo a riposo", lambda: not sveglio(), 30)
    n, v = conta(": beep"), lampi("VERDE")
    time.sleep(70)
    assert conta(": beep") == n and not vede(), "KO   3h. suona ancora dopo il tocco"
    aspetta("    niente piu beep, tornano i lampi verdi", lambda: lampi("VERDE") > v, 90)
    assert conta("lo schermo non si accende") == 0, "KO   3h. lampo al buio"
    aspetta("    lampo finito", lambda: not sveglio(), 30)
    sh("setprop log.tag.ROBOTB_BUIO INFO")
    comando(32, "schermo", "acceso")
    aspetta("    schermo riacceso, browser davanti", lambda: sveglio() and davanti(), 60)

    # 3d. diario: corrente al cavo tolta e rimessa. Senza "rete" nella risposta (ponte vecchio) il diario resta e si rimanda.
    diario = lambda x: any(v.endswith(":" + x) for g in guardie(0, True) for v in g.get("diario", "").split(";"))
    sh("dumpsys battery unplug")
    aspetta("3d. cavo senza corrente: nel diario", lambda: diario("cavo-"), 60)
    sh("dumpsys battery reset")
    aspetta("    corrente tornata: nel diario", lambda: diario("cavo+"), 60)

    # 3e. il telefono sta su una Wi-Fi che non e quella della stampante: apre le Wi-Fi, tocca la rete giusta e rimette il browser davanti
    sh("svc data disable")
    aspetta("    telefono sulla sola Wi-Fi", lambda: "AndroidWifi" in sh("cmd wifi status", ok=False), 60)
    t = time.time()
    json.dump({"ip": "192.0.2.9", "wifi": "AndroidWifi", "torna": True}, open(os.path.join(D, "rete.json"), "w"))
    # la rete viaggia con la salute (ogni 60 s, a giri di 20): prima serve un giro per sapere l'indirizzo, quindi fino a circa 100 s
    aspetta("3e. ponte nuovo: rete riferita", lambda: any(x.get("rete", {}).get("stato") == "A" for x in guardie(t, True)), 150)
    aspetta("    diario consegnato, non si rimanda", lambda: guardie(t, True) and "diario" not in guardie(t, True)[-1], 60)
    aspetta("    Impostazioni aperte", lambda: "com.android.settings" in sh("dumpsys activity activities | grep -E 'ResumedActivity'", ok=False), 200)   # le prove si diradano (Ritorno.MINUTI): fino a 180 s
    # Qui Android 14 non fa leggere la pagina Wi-Fi al controllore: deve rinunciare senza toccare niente. Il tocco vero si prova sul telefono robot.
    aspetta("    Wi-Fi toccata, oppure rinuncia pulita", lambda: any("AndroidWifi toccata," in x.get("agg", "") or "AndroidWifi non trovata" in x.get("agg", "") for x in guardie(t, True)), 150)
    json.dump({"ip": "192.0.2.9", "wifi": "AndroidWifi", "torna": False}, open(os.path.join(D, "rete.json"), "w"))
    aspetta("    browser di nuovo davanti", davanti, 60)
    time.sleep(40)
    assert davanti(), "KO   3e. il browser non e rimasto davanti"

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

    # 9. riavvio vero del telefono, dal foglio: menu di spegnimento e tocco sulla scritta (qui "Restart"). Per ultima: dopo si riparte da capo.
    accessibilita(ACC_B)
    t = time.time()
    aspetta("9. controllore di nuovo al lavoro", lambda: guardie(t, True), 90)
    avvio, t = sh("cat /proc/sys/kernel/random/boot_id"), time.time()
    json.dump([{"riga": 9, "cmd": "riavvia_telefono", "testo": ""}], open(os.path.join(D, "azioni.json"), "w"))
    aspetta("   comando riavvia_telefono: esito tornato", lambda: [x for x in guardie(t, True) if any(e["riga"] == 9 and e["ok"] for e in x.get("esiti", []))], 90)
    aspetta("   telefono riavviato davvero", lambda: sh("cat /proc/sys/kernel/random/boot_id", ok=False) not in ("", avvio), 240)
    aspetta("   e ripartito", lambda: sh("getprop sys.boot_completed", ok=False) == "1", 240)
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
