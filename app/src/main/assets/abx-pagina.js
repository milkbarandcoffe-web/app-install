// MAGICBROWSER-X - pagina.js (0.8.11, 20/12/2026: wafoto invia controlla il cellulare) (0.8.10, 20/12/2026: wafoto invia = foto a ORDINI-X foto_torta) (0.8.9, 20/12/2026: wafoto usa allegato.id = mediaId, visto dalla prova sul robot) (0.8.8, 20/12/2026, richiesta Daniel: foto WhatsApp dei clienti negli ordini): comando wafoto.
//   wafoto TESTO=cellulare (+39...) = legge la chat WhatsApp di quel cellulare dall'API del back office Pienissimo (stessa richiesta
//   della pagina, stesso login: Authorization e parametri presi dalle richieste a pnsapi.io fatte dalla pagina) e cerca i messaggi foto;
//   N "scarica" = scarica anche la prima foto (tenuta in memoria, ne esce solo la dimensione). Lavora in background:
//   subito risponde "partito", poi wafoto TESTO "esito" = risultato. Il token non esce mai.
// MAGICBROWSER-X - pagina.js (0.8.7, 13/12/2026: clic per testo preferisce l'elemento non coperto, es. il Conferma del 2° dialogo) (0.8.6, 13/12/2026: comando tocca x,y e type nel campo attivo, per VISUAL ROBOT) (0.8.5, 12/12/2026: comando pulisci) (0.8.4, 12/12/2026: click N con TESTO "semplice" o "tocco") (0.8.3, 11/12/2026: clic per testo, vedi perTesto) (0.8.2, 10/12/2026): nelle intestazioni un token senza date esce "(nascosto, senza data, N caratteri)";
//   la risposta di rete comincia con "[pagina 0.8.11]" per sapere che versione gira sul telefono.
// 0.8.1 ( 10/12/2026, richiesta utente: sapere quanto dura la sessione del back office):
//   un token JWT nascosto esce come "(nascosto, creato GG/MM/AAAA hh:mm, scade GG/MM/AAAA hh:mm)": solo le date, mai il token.
// 0.8, 10/12/2026, richiesta utente: vedere le richieste che la pagina manda al server, per rifarle da un trigger Google):
//   comando rete = elenco delle ultime 30 richieste fetch/XHR (ora, metodo, indirizzo, invio, codice, inizio risposta) nell'ESITO;
//   rete "svuota" = cancella l'elenco. Password, token, cookie, Authorization e simili escono sempre come "(nascosto)".
// MAGICBROWSER-X - pagina.js (0.7, 07/12/2026, richiesta utente: velo trasparente per guidare Daniel): scrivi (riquadro con messaggio,
//   N = secondi, vuoto = finche OK), indica (laser rosso sul campo/pulsante N, TESTO = nota), chat (riquadro con tasto per tornare in chat con Claude).
//   Gli elementi del velo (data-abx) non entrano nella lettura della pagina e non si cliccano per nome.
// 0.6, 06/12/2026: click come un tocco vero (pointerdown/mousedown/pointerup/mouseup/click), cosi si aprono
//   le tendine select2 e simili; type sulle tendine select2 (la select vera e nascosta, si usa il riquadro visibile accanto).
// 0.5, 06/12/2026, dalla prova ordine: caselle con stato acceso/spento (sel) e type "si"/"no" sulle caselle;
//   nome del campo anche dall'etichetta vicina (sopra o a sinistra) quando non e collegata al campo.
// 0.4, 06/12/2026: campi e pulsanti per nome, attesa automatica (ABX.pronta), attendi testo, tendine, key senza campo.
//   0.3: testi visibili tra gli elementi; scroll dei riquadri interni. 0.2: div/li cliccabili, click per testo). Si inietta nella WebView di APPINSTALL-X (evaluateJavascript).
// ABX.leggi()  -> {url, titolo, elementi:[{n, tag, tipo, testo, valore, x, y, w, h, sel (solo caselle: true se spuntata)}], pw:true se il focus e su una password}
// ABX.esegui(c) -> esegue un comando {cmd:'click'|'type'|'key'|'scroll'|'goto'|'back'|'scrivi'|'indica'|'chat'|'rete'|'wafoto', n, testo, dir} e risponde {ok, msg}
//   n = numero dell'elemento (dall'ultima lettura) OPPURE il nome del campo/pulsante (es. "Telefono"): il nome vale anche dopo che la pagina cambia.
//   type senza n: testo "Nome campo :: valore". Su una tendina (select) sceglie la voce che contiene il testo.
// ABX.pronta() -> {ms: millisecondi dall'ultima modifica della pagina, rs: document.readyState}   ABX.trova(t) -> true se il testo e visibile
// Regole: il valore dei campi password non esce mai; niente azioni su elementi nascosti.
(function () {
  if (window.ABX) return;
  var ELEM = [], ULTIMA = Date.now();
  // ---------- rete (0.8): registro delle richieste fetch/XHR partite dopo l'apertura della pagina ----------
  // 0.8.8: login e parametri fissi del back office (dalle richieste della pagina a pnsapi.io), per wafoto.
  var PNS = { auth: null, q: null }, WAF = { stato: 'mai partito' };
  function pnsUrl(u) {
    try {
      var x = new URL(u, location.href); if (!/pnsapi\.io$/i.test(x.hostname)) return;
      var q = new URLSearchParams(); x.searchParams.forEach(function (v, k) { if (!/^(contatto|mediaId|codCliente)$/.test(k)) q.set(k, v); });
      if (q.get('schema') && q.get('cod_univoco_login')) PNS.q = q;
    } catch (er) { }
  }
  // Se la pagina non ha ancora fatto richieste: token JWT cercato nella memoria del sito (localStorage/sessionStorage).
  function pnsAuthMemoria() {
    var trovato = null;
    [window.localStorage, window.sessionStorage].forEach(function (st) {
      try { for (var i = 0; st && i < st.length && !trovato; i++) { var v = String(st.getItem(st.key(i)) || ''); var m = /(eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{5,})/.exec(v); if (m) trovato = 'Bearer ' + m[1]; } } catch (er) { }
    });
    return trovato;
  }
  function wafoto(tel, scarica) {
    var auth = PNS.auth || pnsAuthMemoria(), fonte = PNS.auth ? 'richiesta pagina' : 'memoria sito';
    if (!auth) throw new Error('wafoto: login del back office non trovato (apri una pagina del back office e riprova).');
    if (!PNS.q) throw new Error('wafoto: parametri del back office non ancora visti (fai fare alla pagina una ricerca, es. Cerca nella pagina WhatsApp).');
    tel = String(tel).replace(/[\s.-]/g, ''); if (!/^\+?\d{6,15}$/.test(tel)) throw new Error('wafoto: TESTO = cellulare, es. +393331234567');
    if (tel.charAt(0) !== '+') tel = '+39' + tel;
    var H = { Authorization: /^Bearer\s/i.test(auth) ? auth : auth, Accept: 'application/json, text/plain, */*' }, base = 'https://backoffice.pnsapi.io/v4/backoffice/whatsapp/';
    var u = base + 'getConversation?contatto=' + encodeURIComponent(JSON.stringify({ id_cliente_lista: null, telefono: tel, email: null })) + '&' + PNS.q.toString();
    WAF = { stato: 'in corso', tel: tel, login: fonte, ora: ora() };
    fetch(u, { headers: H }).then(function (r) { WAF.codice = r.status; return r.text(); }).then(function (t) {
      var a; try { a = JSON.parse(t); } catch (er) { WAF.stato = 'risposta non JSON: ' + oscuraTesto(t, 300); return; }
      if (!Array.isArray(a)) a = (a && (a.data || a.messaggi || a.result)) || [];
      var chiavi = {}, foto = [];
      a.forEach(function (m) {
        Object.keys(m || {}).forEach(function (k) { chiavi[k] = 1; });
        var s = JSON.stringify(m || {});
        if (/image|immagin|media/i.test(s.replace(/"testo":"(\\.|[^"\\])*"/g, ''))) {
          var o = {}; Object.keys(m).forEach(function (k) { if (k !== 'testo') o[k] = typeof m[k] === 'string' ? m[k].slice(0, 120) : m[k]; });
          foto.push(oscura(o));
        }
      });
      WAF.messaggi = a.length; WAF.campi = Object.keys(chiavi); WAF.foto = foto.slice(-5); WAF.stato = 'letto';
      if (!scarica || !foto.length) return;
      var f = foto[foto.length - 1], mid = null;
      if (f.allegato && /^\d{6,}$/.test(String(f.allegato.id))) { mid = String(f.allegato.id); WAF.mime = f.allegato.mime_type; } // 0.8.9: campo vero (prova robot 20/12)
      Object.keys(f).forEach(function (k) { if (!mid && /media/i.test(k) && /^\d{6,}$/.test(String(f[k]))) mid = String(f[k]); });
      if (!mid) { WAF.stato = 'letto, mediaId non riconosciuto'; return; }
      var q = new URLSearchParams(PNS.q.toString()); q.set('codCliente', q.get('localiSelezionati') || '');
      WAF.stato = 'scarico ' + mid;
      return fetch(base + 'downloadMedia?mediaId=' + encodeURIComponent(mid) + '&' + q.toString(), { headers: H }).then(function (r) { WAF.codiceFoto = r.status; return r.blob(); }).then(function (b) {
        WAF.fotoTipo = b.type; WAF.fotoByte = b.size; WAF.stato = 'foto scaricata (in memoria)';
        var rd = new FileReader(); rd.onload = function () { WAF.dati = rd.result; }; rd.readAsDataURL(b);
      });
    }).catch(function (e) { WAF.stato = 'errore: ' + String(e && e.message || e); });
    return 'partito (' + tel + ', login da ' + fonte + ')';
  }
  // 0.8.10: wafoto TESTO "invia|<link /exec ORDINI-X>|<id articolo torta>|<chiave suite>" = manda la foto scaricata a ORDINI-X
  //   (comando foto_torta: foto sulla torta + cialda a PRINT-X). POST no-cors: la risposta non si legge, si controlla in ORDINI-X.
  function wafotoInvia(t) {
    var p = String(t).split('|'); if (p.length < 4) throw new Error('wafoto invia: TESTO "invia|link|articolo|chiave"');
    if (!WAF.dati) throw new Error('wafoto invia: nessuna foto scaricata (prima wafoto con N scarica)');
    // 0.8.11: quinto pezzo = cellulare dell'ordine: la foto deve essere di quel cellulare (mai la foto di un altro cliente)
    if (p[4] && String(p[4]).replace(/\D/g, '').slice(-9) !== String(WAF.tel || '').replace(/\D/g, '').slice(-9)) throw new Error('wafoto invia: la foto in memoria e di un altro cellulare');
    var mime = /png/i.test(WAF.mime || WAF.fotoTipo || '') ? 'image/png' : 'image/jpeg';
    var foto = 'data:' + mime + ';base64,' + String(WAF.dati).replace(/^data:[^,]*,/, '');
    fetch(p[1].trim(), { method: 'POST', mode: 'no-cors', headers: { 'Content-Type': 'text/plain;charset=utf-8' },
      body: JSON.stringify({ k: p[3].trim(), cmd: 'foto_torta', articolo: p[2].trim(), foto: foto }) })
      .then(function () { WAF.inviata = 'mandata ' + ora(); }, function (e) { WAF.inviata = 'errore ' + String(e && e.message || e); });
    return 'invio partito (' + Math.round(foto.length / 1024) + ' kB)';
  }
  function wafotoEsito() { var o = {}; Object.keys(WAF).forEach(function (k) { if (k !== 'dati') o[k] = WAF[k]; }); return '[pagina 0.8.11] ' + JSON.stringify(o).slice(0, 20000); }
  var RETE = [], SEGRETO = /pass|pwd|token|secret|segret|auth|cookie|session|sessione|bearer|jwt|apikey|api_key|chiave|otp|codice_verifica/i;
  function dataTok(sec) { var d = new Date(sec * 1000), z = function (n) { return ('0' + n).slice(-2); }; return z(d.getDate()) + '/' + z(d.getMonth() + 1) + '/' + d.getFullYear() + ' ' + z(d.getHours()) + ':' + z(d.getMinutes()); }
  // Valore segreto -> "(nascosto)"; se e un JWT con date, aggiunge solo creazione/scadenza (0.8.1).
  function nascosto(v, lung) {
    try {
      var p = String(v).trim().replace(/^Bearer\s+/i, '').split('.');
      if (p.length === 3) {
        var b = p[1].replace(/-/g, '+').replace(/_/g, '/'); while (b.length % 4) b += '=';
        var j = JSON.parse(atob(b)), t = [];
        if (typeof j.iat === 'number') t.push('creato ' + dataTok(j.iat));
        if (typeof j.exp === 'number') t.push('scade ' + dataTok(j.exp));
        return t.length ? '(nascosto, ' + t.join(', ') + ')' : '(nascosto, JWT senza scadenza)';
      }
    } catch (er) { }
    return lung ? '(nascosto, senza data, ' + String(v).trim().replace(/^Bearer\s+/i, '').length + ' caratteri' + (/^\s*Bearer\s/i.test(String(v)) ? ', Bearer' : '') + ')' : '(nascosto)';
  }
  function oscura(v, d) {
    d = d || 0;
    if (v == null || d > 6) return v;
    if (Array.isArray(v)) return v.map(function (x) { return oscura(x, d + 1); });
    if (typeof v === 'object') { var o = {}; Object.keys(v).forEach(function (k) { o[k] = SEGRETO.test(k) ? nascosto(v[k]) : oscura(v[k], d + 1); }); return o; }
    if (typeof v === 'string' && /^(Bearer\s+)?[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{5,}$/.test(v.trim())) return nascosto(v); // JWT
    return v;
  }
  // Testo (JSON, form a=b&c=d o altro) -> testo oscurato e accorciato.
  function oscuraTesto(t, max) {
    if (t == null) return '';
    if (typeof t !== 'string') {
      try {
        if (typeof FormData !== 'undefined' && t instanceof FormData) { var f = {}; t.forEach(function (v, k) { f[k] = typeof v === 'string' ? v : '(file)'; }); return oscuraTesto(JSON.stringify(f), max); }
        if (typeof URLSearchParams !== 'undefined' && t instanceof URLSearchParams) t = t.toString();
        else return '(' + (t.constructor && t.constructor.name || typeof t) + ')';
      } catch (er) { return '(non leggibile)'; }
    }
    var r;
    try { r = JSON.stringify(oscura(JSON.parse(t))); }
    catch (er) {
      if (/^[^=&\s{}<]+=[^&]*(&[^=&\s]+=[^&]*)*$/.test(t)) r = t.split('&').map(function (c) { var k = c.split('=')[0]; return SEGRETO.test(decodeURIComponent(k)) ? k + '=(nascosto)' : c; }).join('&');
      else r = t.replace(/(Bearer\s+)[A-Za-z0-9._~+\/-]+=*/gi, '$1(nascosto)');
    }
    return r.length > max ? r.slice(0, max) + '…' : r;
  }
  function oscuraUrl(u) {
    try { var x = new URL(u, location.href); x.searchParams.forEach(function (v, k) { if (SEGRETO.test(k)) x.searchParams.set(k, '(nascosto)'); }); return x.href; } catch (er) { return String(u); }
  }
  function intestazioni(h) { var o = {}; Object.keys(h || {}).forEach(function (k) { o[k] = SEGRETO.test(k) ? nascosto(h[k], true) : String(h[k]).slice(0, 200); }); return o; }
  function segna(x) { RETE.push(x); if (RETE.length > 30) RETE.shift(); }
  function ora() { var d = new Date(); return ('0' + d.getHours()).slice(-2) + ':' + ('0' + d.getMinutes()).slice(-2) + ':' + ('0' + d.getSeconds()).slice(-2); }
  try {
    if (window.fetch) {
      var F0 = window.fetch;
      window.fetch = function (inp, init) {
        var x = { ora: ora(), tipo: 'fetch', metodo: 'GET', url: '', invio: '', intest: {} };
        try {
          var req = typeof Request !== 'undefined' && inp instanceof Request ? inp : null;
          x.url = oscuraUrl(req ? req.url : String(inp));
          pnsUrl(req ? req.url : String(inp));
          x.metodo = String((init && init.method) || (req && req.method) || 'GET').toUpperCase();
          var h = {}, hh = (init && init.headers) || (req && req.headers);
          if (hh && typeof hh.forEach === 'function' && !Array.isArray(hh)) hh.forEach(function (v, k) { h[k] = v; });
          else if (Array.isArray(hh)) hh.forEach(function (p) { h[p[0]] = p[1]; });
          else if (hh) Object.keys(hh).forEach(function (k) { h[k] = hh[k]; });
          if (/pnsapi\.io/i.test(req ? req.url : String(inp))) Object.keys(h).forEach(function (k) { if (/^authorization$/i.test(k)) PNS.auth = h[k]; });
          x.intest = intestazioni(h);
          x.invio = oscuraTesto(init && init.body, 3000);
          segna(x);
        } catch (er) { }
        var p = F0.apply(this, arguments);
        try {
          p.then(function (r) {
            x.codice = r.status;
            try { r.clone().text().then(function (t) { x.risposta = oscuraTesto(t, 600); }, function () { }); } catch (er) { }
          }, function (e) { x.codice = 'errore'; });
        } catch (er) { }
        return p;
      };
    }
    if (window.XMLHttpRequest) {
      var XP = XMLHttpRequest.prototype, O0 = XP.open, S0 = XP.send, H0 = XP.setRequestHeader;
      XP.open = function (m, u) { try { this.__abxPns = /pnsapi\.io/i.test(String(u)); pnsUrl(String(u)); this.__abx = { ora: ora(), tipo: 'xhr', metodo: String(m || 'GET').toUpperCase(), url: oscuraUrl(u), invio: '', intest: {} }; } catch (er) { } return O0.apply(this, arguments); };
      XP.setRequestHeader = function (k, v) { try { if (this.__abxPns && /^authorization$/i.test(k)) PNS.auth = v; if (this.__abx) this.__abx.intest[k] = SEGRETO.test(k) ? nascosto(v, true) : String(v).slice(0, 200); } catch (er) { } return H0.apply(this, arguments); };
      XP.send = function (b) {
        var q = this, x = q.__abx;
        try {
          if (x) {
            x.invio = oscuraTesto(b, 3000); segna(x);
            q.addEventListener('loadend', function () {
              try { x.codice = q.status; var t = (q.responseType === '' || q.responseType === 'text') ? q.responseText : '(' + q.responseType + ')'; x.risposta = oscuraTesto(t, 600); } catch (er) { }
            });
          }
        } catch (er) { }
        return S0.apply(this, arguments);
      };
    }
  } catch (er) { }
  // ESITO del comando rete: righe leggibili, al massimo ~20000 caratteri (le piu recenti restano).
  function rete(testo) {
    if (/^svuota/i.test(String(testo || '').trim())) { var n0 = RETE.length; RETE.length = 0; return 'svuotato (' + n0 + ' richieste)'; }
    if (!RETE.length) return '[pagina 0.8.11] nessuna richiesta registrata (solo fetch/XHR partite dopo l\'apertura della pagina)';
    var righe = RETE.map(function (x, i) {
      return '#' + (i + 1) + ' ' + x.ora + ' ' + x.tipo + ' ' + x.metodo + ' ' + x.url + ' -> ' + (x.codice == null ? '(in corso)' : x.codice) +
        '\n  intestazioni: ' + JSON.stringify(x.intest) + '\n  invio: ' + (x.invio || '(vuoto)') + '\n  risposta: ' + (x.risposta == null ? '(non arrivata)' : x.risposta || '(vuota)');
    });
    var out = '[pagina 0.8.11]\n' + righe.join('\n');
    while (out.length > 20000 && righe.length > 1) { righe.shift(); out = '[pagina 0.8.11] (piu vecchie tolte)\n' + righe.join('\n'); }
    return out.slice(0, 20000);
  }
  // Attesa automatica: ora dell'ultima modifica della pagina (nodi e testi; gli attributi no, cambiano di continuo con le animazioni).
  try { new MutationObserver(function () { ULTIMA = Date.now(); }).observe(document.documentElement, { subtree: true, childList: true, characterData: true }); } catch (er) { }
  function norm(t) { return String(t == null ? '' : t).replace(/\s+/g, ' ').trim().toLowerCase(); }
  function visibile(e) {
    if (e.closest && e.closest('[data-abx]')) return false; // velo di MAGICBROWSER: non fa parte della pagina
    var r = e.getBoundingClientRect(), s = getComputedStyle(e);
    return r.width > 2 && r.height > 2 && s.visibility !== 'hidden' && s.display !== 'none' && r.bottom > -200 && r.top < innerHeight + 2000;
  }
  // Tendina select2: la select vera e nascosta (1 px), si vede il riquadro .select2 subito dopo.
  function s2(e) { var c = e.tagName === 'SELECT' && e.classList.contains('select2-hidden-accessible') && e.nextElementSibling; return c && c.classList.contains('select2') ? c : null; }
  function visCampo(e) { return visibile(e) || !!(s2(e) && visibile(s2(e))); }
  function rett(e) { return (s2(e) || e).getBoundingClientRect(); }
  // Tocco vero: molti componenti (select2, menu) si aprono su mousedown/mouseup e non sul solo click.
  function tocca(e, senzaClick) {
    var r = e.getBoundingClientRect(), o = { bubbles: true, cancelable: true, view: window, button: 0, buttons: 1, clientX: r.left + r.width / 2, clientY: r.top + r.height / 2 };
    var P = window.PointerEvent || MouseEvent;
    e.dispatchEvent(new P('pointerdown', Object.assign({ pointerType: 'mouse', isPrimary: true }, o)));
    e.dispatchEvent(new MouseEvent('mousedown', o));
    o.buttons = 0;
    e.dispatchEvent(new P('pointerup', Object.assign({ pointerType: 'mouse', isPrimary: true }, o)));
    e.dispatchEvent(new MouseEvent('mouseup', o));
    if (!senzaClick && document.contains(e)) e.click();
  }
  function testo(e) {
    var t = e.getAttribute('aria-label') || e.innerText || e.value || e.placeholder || e.title || e.alt || '';
    if (!t && e.labels && e.labels[0]) t = e.labels[0].innerText;
    return String(t).replace(/\s+/g, ' ').trim().slice(0, 80);
  }
  function leggi() {
    var q = 'a[href],button,input,select,textarea,[role=button],[role=link],[role=checkbox],[role=tab],[role=menuitem],[role=combobox],[role=option],[onclick],[contenteditable=true],summary,label[for]';
    var base = [].filter.call(document.querySelectorAll(q), visibile);
    // Menu fatti con div/li cliccabili (es. sottomenu di Pienissimo): elementi con cursore a manina, solo il piu interno.
    var mani = [].filter.call(document.querySelectorAll('div,li,span,td,img,svg,i'), function (e) {
      if (base.indexOf(e) >= 0 || !visibile(e) || getComputedStyle(e).cursor !== 'pointer') return false;
      var p = e.parentElement;
      if (p && getComputedStyle(p).cursor === 'pointer' && (p.innerText || '').trim() === (e.innerText || '').trim()) return false;
      return !e.closest(q) && !e.querySelector(q);
    });
    // Testi visibili (titoli, nomi prodotto, prezzi) vicino allo schermo: per leggere la pagina e cliccarli per numero.
    var gia = base.concat(mani), testi = [].filter.call(document.querySelectorAll('body *'), function (e) {
      if (gia.indexOf(e) >= 0 || /^(SCRIPT|STYLE|NOSCRIPT|svg|path)$/.test(e.tagName)) return false;
      var proprio = [].some.call(e.childNodes, function (x) { return x.nodeType === 3 && x.nodeValue.trim().length > 1; });
      if (!proprio || !visibile(e)) return false;
      var r = e.getBoundingClientRect();
      return r.bottom > -50 && r.top < innerHeight + 600;
    });
    ELEM = gia.concat(testi).slice(0, 300);
    var a = document.activeElement;
    return {
      url: location.href, titolo: document.title, vw: innerWidth, vh: innerHeight,
      pw: !!(a && a.type === 'password'),
      elementi: ELEM.map(function (e, i) {
        var r = e.getBoundingClientRect(), pw = e.type === 'password';
        var o = { n: i, tag: e.tagName.toLowerCase(), tipo: e.type || e.getAttribute('role') || '', testo: pw ? '(password)' : testo(e),
          valore: pw ? '' : String(e.value == null ? '' : e.value).slice(0, 80), x: Math.round(r.left), y: Math.round(r.top), w: Math.round(r.width), h: Math.round(r.height) };
        if (e.type === 'checkbox' || e.type === 'radio') o.sel = !!e.checked;
        else if (e.getAttribute('aria-checked')) o.sel = e.getAttribute('aria-checked') === 'true';
        return o;
      })
    };
  }
  function scrivi(e, t) {
    if (e.type === 'password') throw new Error('Le password le scrive Daniel.');
    e.focus();
    var p = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(e), 'value');
    if (p && p.set) p.set.call(e, t); else if (e.isContentEditable) e.innerText = t; else e.value = t;
    e.dispatchEvent(new Event('input', { bubbles: true })); e.dispatchEvent(new Event('change', { bubbles: true }));
  }
  // Nomi di un campo: etichetta, aria-label, placeholder, name, id, titolo, testo subito prima.
  function nomi(e) {
    // In ordine: prima i nomi che vede una persona (il primo va nell'elenco dei campi quando un nome non si trova).
    var v = [];
    if (e.labels) [].forEach.call(e.labels, function (l) { v.push(l.innerText); });
    v.push(e.getAttribute('aria-label'));
    var lb = e.getAttribute('aria-labelledby');
    if (lb) lb.split(/\s+/).forEach(function (id) { var x = document.getElementById(id); if (x) v.push(x.innerText); });
    var cl = e.closest('label'); if (cl) v.push(cl.innerText);
    v.push(e.placeholder);
    var p = e.previousElementSibling; if (p && !p.matches('button,a,input,select,textarea') && (p.innerText || '').length < 60) v.push(p.innerText);
    var su = e.parentElement; if (su && su.previousElementSibling && (su.previousElementSibling.innerText || '').length < 60) v.push(su.previousElementSibling.innerText);
    v.push(e.title, e.name, e.id);
    return v.map(norm).filter(function (x) { return x; });
  }
  // Campo per nome: uguale (3), inizia con (2), contiene (1); a pari punti il primo nella pagina.
  function campo(nome) {
    var t = norm(nome), best = null, punti = 0, visti = [];
    [].forEach.call(document.querySelectorAll('input,textarea,select,[contenteditable=true],[role=textbox],[role=combobox]'), function (e) {
      if (!visCampo(e) || /^(hidden|submit|button|reset|image)$/.test(e.type)) return;
      var nn = nomi(e), p = 0;
      if (nn[0]) visti.push(nn[0]);
      nn.forEach(function (x) { p = Math.max(p, x === t ? 3 : x.indexOf(t) === 0 ? 2 : x.indexOf(t) >= 0 ? 1 : 0); });
      if (p > punti) { punti = p; best = e; }
    });
    if (!best) best = vicino(t);
    if (!best) throw new Error('Campo "' + nome + '" non trovato. Campi visibili: ' + (visti.slice(0, 12).join(' | ') || 'nessuno'));
    return best;
  }
  // Etichetta non collegata al campo (es. "Telefono *" sopra un campo con +39): testo visibile col nome, poi il campo piu vicino sotto o a destra (max 200 px).
  function vicino(t) {
    var campi = [].filter.call(document.querySelectorAll('input,textarea,select,[contenteditable=true],[role=textbox],[role=combobox]'), function (e) {
      return visCampo(e) && !/^(hidden|submit|button|reset|image)$/.test(e.type);
    }), best = null, d = 200;
    [].forEach.call(document.querySelectorAll('label,span,div,p,h1,h2,h3,h4,h5,h6,td,th,legend,strong,b'), function (x) {
      var proprio = [].map.call(x.childNodes, function (k) { return k.nodeType === 3 ? k.nodeValue : ''; }).join(' ');
      if (norm(proprio).indexOf(t) < 0 || !visibile(x)) return;
      var a = x.getBoundingClientRect();
      campi.forEach(function (e) {
        var b = rett(e);
        if (b.top < a.top - 10 || b.left < a.left - 400) return;
        var dd = Math.max(0, b.top - a.bottom) + Math.max(0, b.left - a.right) * 0.5;
        if (dd < d) { d = dd; best = e; }
      });
    });
    return best;
  }
  // 0.8.3 (11/12/2026, robot ordini: clic per testo sbagliati): tra gli elementi col testo vince, nell'ordine,
  //   1) quello dentro lo schermo in larghezza (il carrello fuori schermo a destra ripete i nomi "D4", "U5"...),
  //   2) quello col testo uguale, 3) quello cliccabile (o dentro un pulsante/etichetta/link), 4) il piu piccolo.
  //   Per il clic si tocca il pulsante/etichetta/link che lo contiene, se ha lo stesso testo.
  var CLIC = 'a[href],button,input,select,textarea,label,[role=button],[role=link],[role=checkbox],[role=radio],[role=tab],[role=menuitem],[role=option],[onclick],summary';
  function contenitore(x, t) {
    var c = x.closest ? x.closest(CLIC) : null;
    if (c && c !== x && norm(c.innerText || c.value || c.getAttribute('aria-label')).indexOf(t) < 0) c = null;
    return c;
  }
  // 0.8.7: l'elemento e in primo piano (non coperto da un dialogo o da uno sfondo scuro)? Si guarda il punto centrale.
  function sopra(x, r) {
    try {
      var cx = r.left + r.width / 2, cy = r.top + r.height / 2;
      if (cx < 0 || cy < 0 || cx >= innerWidth || cy >= innerHeight) return true; // fuori schermo: non si sa, conta come prima
      var p = document.elementFromPoint(cx, cy);
      return !!p && (p === x || x.contains(p) || p.contains(x));
    } catch (e) { return true; }
  }
  function perTesto(testo, perClic) {
    var t = norm(testo), best = null, bk = null, w = innerWidth || document.documentElement.clientWidth;
    [].forEach.call(document.querySelectorAll('body *'), function (x) {
      if (/^(SCRIPT|STYLE|NOSCRIPT)$/.test(x.tagName)) return;
      var tx = norm(x.innerText || x.value || x.getAttribute('aria-label'));
      if (tx.indexOf(t) < 0 || !visibile(x)) return;
      var r = x.getBoundingClientRect(), c = contenitore(x, t);
      var k = [r.right > 0 && r.left < w ? 0 : 1, sopra(x, r) ? 0 : 1, tx === t ? 0 : 1, c || getComputedStyle(x).cursor === 'pointer' ? 0 : 1, r.width * r.height];
      for (var i = 0; bk && i < 5 && k[i] === bk[i]; i++);
      if (!bk || (i < 5 && k[i] < bk[i])) { bk = k; best = x; }
    });
    if (!best) throw new Error('Testo "' + testo + '" non trovato nella pagina.');
    return perClic ? (contenitore(best, t) || best) : best;
  }
  function scegli(e, t) {
    var x = norm(t), o = [].filter.call(e.options, function (o) { return norm(o.text) === x || norm(o.value) === x; })[0]
      || [].filter.call(e.options, function (o) { return norm(o.text).indexOf(x) >= 0; })[0];
    if (!o) throw new Error('Voce "' + t + '" non trovata. Voci: ' + [].map.call(e.options, function (o) { return o.text.trim(); }).slice(0, 15).join(' | '));
    e.value = o.value; o.selected = true;
    e.dispatchEvent(new Event('input', { bubbles: true })); e.dispatchEvent(new Event('change', { bubbles: true }));
  }
  // ---------- 0.7: velo trasparente (messaggi, laser, chat) ----------
  var VELO = null, LASER = null;
  function stileVelo() {
    if (document.getElementById('abx-stile')) return;
    var st = document.createElement('style'); st.id = 'abx-stile'; st.setAttribute('data-abx', '1');
    st.textContent = '@keyframes abxPulsa{0%,100%{box-shadow:0 0 0 3px rgba(255,23,68,.9),0 0 18px 6px rgba(255,23,68,.6)}50%{box-shadow:0 0 0 6px rgba(255,23,68,.5),0 0 32px 14px rgba(255,23,68,.35)}}' +
      '#abx-velo{position:fixed;left:8px;right:8px;bottom:12px;z-index:2147483647;pointer-events:none;font:17px/1.35 sans-serif}' +
      '#abx-velo .bx{pointer-events:auto;max-width:560px;margin:0 auto;background:rgba(14,26,43,.8);color:#fff;border:2px solid #4fc3f7;border-radius:14px;padding:12px 14px;box-shadow:0 6px 24px rgba(0,0,0,.4)}' +
      '#abx-velo .tt{font-size:12px;color:#4fc3f7;font-weight:bold;margin-bottom:4px}#abx-velo .tb{display:flex;gap:8px;margin-top:10px;flex-wrap:wrap}' +
      '#abx-velo button{font:bold 15px sans-serif;border:0;border-radius:10px;padding:10px 14px;background:#4fc3f7;color:#0e1a2b}#abx-velo button.sc{background:#a8d400}' +
      '#abx-laser{position:fixed;z-index:2147483646;pointer-events:none;border-radius:10px;border:3px solid #ff1744;animation:abxPulsa 1s infinite}' +
      '#abx-laser span{position:absolute;left:0;top:100%;margin-top:6px;background:#ff1744;color:#fff;font:bold 14px sans-serif;padding:4px 8px;border-radius:8px;white-space:nowrap}';
    (document.head || document.documentElement).appendChild(st);
  }
  // Scala della pagina (tasti − e + di APPINSTALL-X = CSS zoom su html): il velo resta a grandezza normale e il laser al posto giusto.
  function zz() { var z = parseFloat(getComputedStyle(document.documentElement).zoom); return z > 0 ? z : 1; }
  function togliVelo() { if (VELO && VELO.parentNode) VELO.parentNode.removeChild(VELO); VELO = null; }
  // Riquadro con il messaggio di Claude. sec > 0: sparisce da solo; altrimenti resta finche Daniel tocca OK. chat: tasto per tornare in chat.
  function velo(t, sec, chat) {
    stileVelo(); togliVelo();
    var v = document.createElement('div'); v.id = 'abx-velo'; v.setAttribute('data-abx', '1');
    var b = document.createElement('div'); b.className = 'bx';
    var tt = document.createElement('div'); tt.className = 'tt'; tt.textContent = 'CLAUDE';
    var tx = document.createElement('div'); tx.textContent = t;
    var tb = document.createElement('div'); tb.className = 'tb';
    if (chat) {
      var c = document.createElement('button'); c.className = 'sc'; c.textContent = 'APRI LA CHAT CON CLAUDE';
      // Telefono: APPINSTALL-X intercetta abx://chat e apre l'app di Claude. PC: claude.ai in una scheda nuova.
      c.onclick = function () { togliVelo(); if (/Android/i.test(navigator.userAgent)) location.href = 'abx://chat'; else window.open('https://claude.ai/new', '_blank'); };
      tb.appendChild(c);
    }
    var ok = document.createElement('button'); ok.textContent = 'OK'; ok.onclick = togliVelo; tb.appendChild(ok);
    b.appendChild(tt); b.appendChild(tx); b.appendChild(tb); v.appendChild(b);
    v.style.zoom = String(1 / zz());
    document.documentElement.appendChild(v); VELO = v;
    if (sec > 0) setTimeout(function () { if (VELO === v) togliVelo(); }, sec * 1000);
  }
  // Laser: cerchio rosso che pulsa attorno all'elemento per 12 s e lo segue se la pagina scorre.
  function laser(e, nota) {
    stileVelo();
    if (LASER && LASER.parentNode) LASER.parentNode.removeChild(LASER);
    var l = document.createElement('div'); l.id = 'abx-laser'; l.setAttribute('data-abx', '1');
    if (nota) { var s = document.createElement('span'); s.textContent = nota; l.appendChild(s); }
    document.documentElement.appendChild(l); LASER = l;
    var fine = Date.now() + 12000;
    (function segui() {
      if (LASER !== l) return;
      if (Date.now() > fine || !document.contains(e)) { if (l.parentNode) l.parentNode.removeChild(l); LASER = null; return; }
      var r = rett(e), z = zz();
      // il riquadro del messaggio sta in basso; se il laser e in basso va in alto, cosi non lo copre
      if (VELO) { var giu = r.bottom > innerHeight * 0.55; VELO.style.top = giu ? '12px' : 'auto'; VELO.style.bottom = giu ? 'auto' : '12px'; }
      l.style.zoom = String(1 / z); // rett() e gia in pixel dello schermo
      l.style.left = (r.left - 6) + 'px'; l.style.top = (r.top - 6) + 'px'; l.style.width = (r.width + 12) + 'px'; l.style.height = (r.height + 12) + 'px';
      requestAnimationFrame(segui);
    })();
  }
  function esegui(c) {
    try {
      c = c || {};
      var n = c.n, nome = null, testo = c.testo == null ? '' : String(c.testo), e = null;
      if (c.cmd === 'rete') return { ok: true, msg: rete(testo) };
      if (c.cmd === 'wafoto') return { ok: true, msg: /^esito$/i.test(testo.trim()) ? wafotoEsito() : /^invia\|/i.test(testo.trim()) ? wafotoInvia(testo.trim()) : wafoto(testo, /^scarica$/i.test(String(n || '').trim())) };
      if (c.cmd === 'scrivi' || c.cmd === 'chat') {
        var sec = Number(n) > 0 ? Math.min(600, Number(n)) : 0;
        if (c.cmd === 'scrivi' && !testo.trim()) throw new Error('scrivi: serve il TESTO del messaggio.');
        velo(testo.trim() || 'Torna in chat con Claude.', sec, c.cmd === 'chat');
        return { ok: true };
      }
      if (n === '' || n === undefined) n = null;
      if (n != null && !/^\d+$/.test(String(n).trim())) { nome = String(n).trim(); n = null; }
      // 0.8.6 (VISUAL ROBOT, Daniel 13/12): tocca = tocco libero nel punto TESTO "fx,fy" (frazioni della finestra 0-1, dalla foto).
      if (c.cmd === 'tocca') {
        var m = /^\s*([\d.]+)\s*[,;]\s*([\d.]+)\s*$/.exec(testo);
        if (!m) throw new Error('tocca: TESTO = "x,y" (frazioni 0-1 della finestra).');
        var px = Math.max(0, Math.min(1, +m[1])) * innerWidth, py = Math.max(0, Math.min(1, +m[2])) * innerHeight, t = document.elementFromPoint(px, py);
        if (!t) throw new Error('tocca: niente in quel punto.');
        var o = { bubbles: true, cancelable: true, view: window, button: 0, buttons: 1, clientX: px, clientY: py }, P = window.PointerEvent || MouseEvent;
        t.dispatchEvent(new P('pointerdown', Object.assign({ pointerType: 'touch', isPrimary: true }, o))); t.dispatchEvent(new MouseEvent('mousedown', o));
        if (/^(INPUT|TEXTAREA|SELECT)$/.test(t.tagName) || t.isContentEditable) t.focus();
        o.buttons = 0;
        t.dispatchEvent(new P('pointerup', Object.assign({ pointerType: 'touch', isPrimary: true }, o))); t.dispatchEvent(new MouseEvent('mouseup', o));
        if (document.contains(t)) t.click();
        ULTIMA = Date.now();
        return { ok: true, msg: t.tagName.toLowerCase() + ' ' + String(t.innerText || t.value || t.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim().slice(0, 40) };
      }
      // 0.8.6: type senza N e senza "Nome ::" = scrive nel campo attivo (quello toccato prima)
      if (c.cmd === 'type' && n == null && nome == null && testo.indexOf('::') < 0) {
        var at = document.activeElement;
        if (!at || !(/^(INPUT|TEXTAREA)$/.test(at.tagName) || at.isContentEditable)) throw new Error('type: nessun campo attivo (tocca prima il campo).');
        e = at;
      }
      if (c.cmd === 'type' && n == null && nome == null && testo.indexOf('::') > 0) { nome = testo.slice(0, testo.indexOf('::')).trim(); testo = testo.slice(testo.indexOf('::') + 2).trim(); }
      if (n != null) {
        e = ELEM[+n];
        if (!e || !document.contains(e)) throw new Error('Elemento ' + n + ' non c\'e piu: rileggi la pagina o usa il nome.');
      } else if (nome != null) e = c.cmd === 'click' ? perTesto(nome, true) : c.cmd === 'indica' ? (function () { try { return campo(nome); } catch (x) { return perTesto(nome); } })() : campo(nome);
      else if (c.cmd === 'click' && testo) e = perTesto(testo, true);
      if (c.cmd === 'click') {
        if (!e) throw new Error('click: serve il numero, il nome o il testo.');
        e.scrollIntoView({ block: 'center' });
        // 0.8.4: con N numerico, TESTO "semplice" = solo click (niente pointer/mouse), TESTO "tocco" = solo pointer/mouse (niente click).
        // Per le voci che col tocco completo si aprono e si richiudono subito (ipotesi: fisarmoniche dei messaggi nel back office Pienissimo).
        var modo = n != null ? String(testo || '').trim().toLowerCase() : '';
        if (modo === 'semplice') e.click();
        else if (modo === 'tocco') tocca(e, true);
        else tocca(e);
      }
      else if (c.cmd === 'type') {
        if (!e) throw new Error('type: serve il numero o il nome del campo (N, oppure TESTO "Nome campo :: valore").');
        (s2(e) || e).scrollIntoView({ block: 'center' });
        if (e.tagName === 'SELECT') scegli(e, testo);
        else if (e.type === 'checkbox' || e.type === 'radio') {
          // "si"/"no": spunta o toglie solo se serve (un click su una casella gia spuntata la toglierebbe)
          var vuoi = !/^(no|false|0|off)$/i.test(testo.trim());
          if (e.checked !== vuoi) e.click();
        }
        else scrivi(e, testo);
      }
      else if (c.cmd === 'key') {
        e = e || document.activeElement || document.body;
        var k = testo || 'Enter';
        ['keydown', 'keypress', 'keyup'].forEach(function (t) { e.dispatchEvent(new KeyboardEvent(t, { key: k, bubbles: true })); });
        if (k === 'Enter' && e.form) e.form.requestSubmit ? e.form.requestSubmit() : e.form.submit();
        if (k === 'Tab') { var f = [].filter.call(document.querySelectorAll('input,textarea,select,button,a[href],[tabindex]'), function (x) { return visibile(x) && x.tabIndex >= 0 && !x.disabled; }), i = f.indexOf(e); if (f[i + 1]) f[i + 1].focus(); }
      }
      else if (c.cmd === 'scroll') {
        // Molti siti scorrono dentro un riquadro interno: si scorre il riquadro scorrevole piu grande, altrimenti la pagina.
        var box = null, area = 0, v = (c.dir === 'su' ? -1 : 1);
        [].forEach.call(document.querySelectorAll('body *'), function (x) {
          var st = getComputedStyle(x);
          if (!/(auto|scroll)/.test(st.overflowY) || x.scrollHeight <= x.clientHeight + 20) return;
          var r = x.getBoundingClientRect(), a = r.width * r.height;
          if (a > area) { area = a; box = x; }
        });
        if (box && area > innerWidth * innerHeight * 0.3) box.scrollBy(0, v * box.clientHeight * 0.8);
        else scrollBy(0, v * innerHeight * 0.8);
      }
      else if (c.cmd === 'indica') {
        if (!e) throw new Error('indica: serve il numero o il nome del campo/pulsante (N).');
        (s2(e) || e).scrollIntoView({ block: 'center' });
        laser(e, testo.trim());
        return { ok: true };
      }
      else if (c.cmd === 'goto') location.href = testo;
      else if (c.cmd === 'back') history.back();
      // 0.8.5 (Daniel 12/12: carrello del form Pienissimo rimasto pieno dopo un giro fallito): pulisci = svuota i dati che il sito
      // tiene nel browser (localStorage e sessionStorage di questo sito) e ricarica la pagina. I cookie restano (login).
      else if (c.cmd === 'pulisci') { try { localStorage.clear(); } catch (x) { } try { sessionStorage.clear(); } catch (x) { } setTimeout(function () { location.reload(); }, 50); }
      else throw new Error('Comando non previsto: ' + c.cmd);
      ULTIMA = Date.now();
      return { ok: true };
    } catch (er) { return { ok: false, msg: String(er.message || er) }; }
  }
  function pronta() { return { ms: Date.now() - ULTIMA, rs: document.readyState }; }
  function trova(t) { return !!document.body && norm(document.body.innerText).indexOf(norm(t)) >= 0; }
  window.ABX = { leggi: leggi, esegui: esegui, pronta: pronta, trova: trova };
})();
