// AUTOBROWSER-X - pagina.js (0.6, 06/12/2026: click come un tocco vero (pointerdown/mousedown/pointerup/mouseup/click), cosi si aprono
//   le tendine select2 e simili; type sulle tendine select2 (la select vera e nascosta, si usa il riquadro visibile accanto).
// 0.5, 06/12/2026, dalla prova ordine: caselle con stato acceso/spento (sel) e type "si"/"no" sulle caselle;
//   nome del campo anche dall'etichetta vicina (sopra o a sinistra) quando non e collegata al campo.
// 0.4, 06/12/2026: campi e pulsanti per nome, attesa automatica (ABX.pronta), attendi testo, tendine, key senza campo.
//   0.3: testi visibili tra gli elementi; scroll dei riquadri interni. 0.2: div/li cliccabili, click per testo). Si inietta nella WebView di Dx-Zapp (evaluateJavascript).
// ABX.leggi()  -> {url, titolo, elementi:[{n, tag, tipo, testo, valore, x, y, w, h, sel (solo caselle: true se spuntata)}], pw:true se il focus e su una password}
// ABX.esegui(c) -> esegue un comando {cmd:'click'|'type'|'key'|'scroll'|'goto'|'back', n, testo, dir} e risponde {ok, msg}
//   n = numero dell'elemento (dall'ultima lettura) OPPURE il nome del campo/pulsante (es. "Telefono"): il nome vale anche dopo che la pagina cambia.
//   type senza n: testo "Nome campo :: valore". Su una tendina (select) sceglie la voce che contiene il testo.
// ABX.pronta() -> {ms: millisecondi dall'ultima modifica della pagina, rs: document.readyState}   ABX.trova(t) -> true se il testo e visibile
// Regole: il valore dei campi password non esce mai; niente azioni su elementi nascosti.
(function () {
  if (window.ABX) return;
  var ELEM = [], ULTIMA = Date.now();
  // Attesa automatica: ora dell'ultima modifica della pagina (nodi e testi; gli attributi no, cambiano di continuo con le animazioni).
  try { new MutationObserver(function () { ULTIMA = Date.now(); }).observe(document.documentElement, { subtree: true, childList: true, characterData: true }); } catch (er) { }
  function norm(t) { return String(t == null ? '' : t).replace(/\s+/g, ' ').trim().toLowerCase(); }
  function visibile(e) {
    var r = e.getBoundingClientRect(), s = getComputedStyle(e);
    return r.width > 2 && r.height > 2 && s.visibility !== 'hidden' && s.display !== 'none' && r.bottom > -200 && r.top < innerHeight + 2000;
  }
  // Tendina select2: la select vera e nascosta (1 px), si vede il riquadro .select2 subito dopo.
  function s2(e) { var c = e.tagName === 'SELECT' && e.classList.contains('select2-hidden-accessible') && e.nextElementSibling; return c && c.classList.contains('select2') ? c : null; }
  function visCampo(e) { return visibile(e) || !!(s2(e) && visibile(s2(e))); }
  function rett(e) { return (s2(e) || e).getBoundingClientRect(); }
  // Tocco vero: molti componenti (select2, menu) si aprono su mousedown/mouseup e non sul solo click.
  function tocca(e) {
    var r = e.getBoundingClientRect(), o = { bubbles: true, cancelable: true, view: window, button: 0, buttons: 1, clientX: r.left + r.width / 2, clientY: r.top + r.height / 2 };
    var P = window.PointerEvent || MouseEvent;
    e.dispatchEvent(new P('pointerdown', Object.assign({ pointerType: 'mouse', isPrimary: true }, o)));
    e.dispatchEvent(new MouseEvent('mousedown', o));
    o.buttons = 0;
    e.dispatchEvent(new P('pointerup', Object.assign({ pointerType: 'mouse', isPrimary: true }, o)));
    e.dispatchEvent(new MouseEvent('mouseup', o));
    if (document.contains(e)) e.click();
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
      url: location.href, titolo: document.title,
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
  // Elemento visibile piu piccolo col testo: prima quelli col testo uguale, poi quelli che lo contengono (maiuscole/minuscole non contano).
  function perTesto(testo) {
    var t = norm(testo), uguale = null, aU = 1e12, contiene = null, aC = 1e12;
    [].forEach.call(document.querySelectorAll('body *'), function (x) {
      if (/^(SCRIPT|STYLE|NOSCRIPT)$/.test(x.tagName)) return;
      var tx = norm(x.innerText || x.value || x.getAttribute('aria-label'));
      if (tx.indexOf(t) < 0 || !visibile(x)) return;
      var r = x.getBoundingClientRect(), a = r.width * r.height;
      if (tx === t) { if (a < aU) { aU = a; uguale = x; } }
      else if (a < aC) { aC = a; contiene = x; }
    });
    var e = uguale || contiene;
    if (!e) throw new Error('Testo "' + testo + '" non trovato nella pagina.');
    return e;
  }
  function scegli(e, t) {
    var x = norm(t), o = [].filter.call(e.options, function (o) { return norm(o.text) === x || norm(o.value) === x; })[0]
      || [].filter.call(e.options, function (o) { return norm(o.text).indexOf(x) >= 0; })[0];
    if (!o) throw new Error('Voce "' + t + '" non trovata. Voci: ' + [].map.call(e.options, function (o) { return o.text.trim(); }).slice(0, 15).join(' | '));
    e.value = o.value; o.selected = true;
    e.dispatchEvent(new Event('input', { bubbles: true })); e.dispatchEvent(new Event('change', { bubbles: true }));
  }
  function esegui(c) {
    try {
      c = c || {};
      var n = c.n, nome = null, testo = c.testo == null ? '' : String(c.testo), e = null;
      if (n === '' || n === undefined) n = null;
      if (n != null && !/^\d+$/.test(String(n).trim())) { nome = String(n).trim(); n = null; }
      if (c.cmd === 'type' && n == null && nome == null && testo.indexOf('::') > 0) { nome = testo.slice(0, testo.indexOf('::')).trim(); testo = testo.slice(testo.indexOf('::') + 2).trim(); }
      if (n != null) {
        e = ELEM[+n];
        if (!e || !document.contains(e)) throw new Error('Elemento ' + n + ' non c\'e piu: rileggi la pagina o usa il nome.');
      } else if (nome != null) e = c.cmd === 'click' ? perTesto(nome) : campo(nome);
      else if (c.cmd === 'click' && testo) e = perTesto(testo);
      if (c.cmd === 'click') { if (!e) throw new Error('click: serve il numero, il nome o il testo.'); e.scrollIntoView({ block: 'center' }); tocca(e); }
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
      else if (c.cmd === 'goto') location.href = testo;
      else if (c.cmd === 'back') history.back();
      else throw new Error('Comando non previsto: ' + c.cmd);
      ULTIMA = Date.now();
      return { ok: true };
    } catch (er) { return { ok: false, msg: String(er.message || er) }; }
  }
  function pronta() { return { ms: Date.now() - ULTIMA, rs: document.readyState }; }
  function trova(t) { return !!document.body && norm(document.body.innerText).indexOf(norm(t)) >= 0; }
  window.ABX = { leggi: leggi, esegui: esegui, pronta: pronta, trova: trova };
})();
