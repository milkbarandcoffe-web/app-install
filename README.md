# app-install

APK "NOME install": un APK per ogni app Google Apps Script.

- Primo avvio: apre l'INSTALLER dell'app (login, permessi e installazione dentro l'APK).
- Dopo l'installazione l'APK apre direttamente l'app.
- Ogni app ha un file `apps/ID.json` con `nome`, `colore` e `pacchetto` (id del pacchetto creato dal comando `pacchetto` di CLAUDE-EXE).
- GitHub compila e pubblica ogni APK nella release con tag `ID`: il link di download resta sempre lo stesso.
- Firma con chiave fissa salvata nei Secrets del repo (KEYSTORE_B64, KEYSTORE_PASS).
- Dopo il login Google, se arriva la pagina di errore di Google, l'APK ricarica da solo una volta.
- APPINSTALL-X (apps/dz-app.json, "unico": true): un APK per tutte le app. Elenco delle app installate; chiave dal link della mail (pagina milkbarandcoffe-web.github.io/dz, link dzapp://chiave?k=) o scritta a mano; l'INSTALLER riceve chiave e link del servizio LICENZE. Download fisso: releases/download/dz-app/DZ-App.apk
- Pagina principale senza zoom e senza bordi di sistema passati alla pagina (le app stanno intere nello schermo). ⚙ → Info mostra le misure della pagina.
- Menu ⚙: Ricarica, Aggiorna l'app, Disinstalla l'app, Spegni interruttore API, Togli permessi Google, Esci da Google, Info.

- MAGICBROWSER-X (04/12/2026): BrowserActivity = browser condiviso con Claude. Si apre dalla pagina dell'app MAGICBROWSER-X con il messaggio dz-browser:PIN|LINK_EXEC (link e PIN del ponte). `assets/abx-pagina.js` = copia di gas-codice/MAGICBROWSER-X/apk/pagina.js.

idea e sviluppo by Daniel Zavan

- ROBOT CONTROLLORE (22/12/2026, `robotb/`, pacchetto `com.dz.robotb`, release `robot-b`): sorveglia il robot browser (BrowserActivity) da un'app separata. Regole e minuti in `Sorveglia.java`; prova sul telefono simulato in `robotb/prova/`. Si installa col comando VG `installa_controllore`.
- ROBOT WEBCAM (22/12/2026, `webcam/`, pacchetto `com.dz.webcam`, release `robot-webcam`): una foto ogni 5 secondi e, se richiesto, il suono dal telefono robot verso ORDINI-X (Webcam.gs), solo mentre la pagina ROBOT > WEBCAM è aperta. La accende il controllore (comando VG `webcam`, testo `link|gettone`) quando il robot browser è libero. Si installa col comando VG `installa_webcam`; i permessi si danno una volta dalla sua pagina. Prova sul telefono simulato in `webcam/prova/`.
- SERVER-STAMPA (23/12/2026, `stampa/`, pacchetto `com.dz.stampa`, release `server-stampa`): stampa soltanto i biglietti di ORDINI-X sulla stampante in rete (Epson). Parla direttamente con PRINT-X (`srvpending`, `srvdone`, `srvgiro`), non dipende dal robot: va su qualunque Android 8+ sulla rete della stampante. Si collega una volta col codice di PRINT-X > BIGLIETTI > tasto col telefono; la coda si gestisce da lì. Riparte da solo (telefono acceso, aggiornamento, sveglia ogni 15 minuti). Se tace, dopo 75 secondi stampa il robot browser. Sul telefono robot lo installa e lo aggiorna APPINSTALL-X. Prova: `stampa/prova/prova.py`. `Stampa.java` è la copia di quella di `app/`.
