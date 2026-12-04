// AUTOBROWSER-X - pagina.js (0.3, 05/12/2026: testi visibili tra gli elementi; scroll dei riquadri interni. 0.2: div/li cliccabili, click per testo). Si inietta nella WebView dell'APK (evaluateJavascript).
// ABX.leggi()  -> {url, titolo, elementi:[{n, tag, tipo, testo, valore, x, y, w, h}], pw:true se il focus e su una password}
// ABX.esegui(c) -> esegue un comando {cmd:'click'|'type'|'key'|'scroll'|'goto'|'back', n, testo, dir} e risponde {ok, msg}
// Regole: il valore dei campi password non esce mai; niente azioni su elementi nascosti.
(function () {
  if (window.ABX) return;
  var ELEM = [];
  function visibile(e) {
    var r = e.getBoundingClientRect(), s = getComputedStyle(e);
    return r.width > 2 && r.height > 2 && s.visibility !== 'hidden' && s.display !== 'none' && r.bottom > -200 && r.top < innerHeight + 2000;
  }
  function testo(e) {
    var t = e.getAttribute('aria-label') || e.innerText || e.value || e.placeholder || e.title || e.alt || '';
    if (!t && e.labels && e.labels[0]) t = e.labels[0].innerText;
    return String(t).replace(/\s+/g, ' ').trim().slice(0, 80);
  }
  function leggi() {
    var q = 'a[href],button,input,select,textarea,[role=button],[role=link],[role=checkbox],[role=tab],[role=menuitem],[onclick],[contenteditable=true],summary,label[for]';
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
        return { n: i, tag: e.tagName.toLowerCase(), tipo: e.type || e.getAttribute('role') || '', testo: pw ? '(password)' : testo(e),
          valore: pw ? '' : String(e.value == null ? '' : e.value).slice(0, 80), x: Math.round(r.left), y: Math.round(r.top), w: Math.round(r.width), h: Math.round(r.height) };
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
  function esegui(c) {
    try {
      c = c || {};
      var e = c.n != null ? ELEM[c.n] : null;
      // click senza numero: elemento visibile piu piccolo che contiene il testo (maiuscole/minuscole non contano)
      if (c.cmd === 'click' && c.n == null && c.testo) {
        var t = String(c.testo).toLowerCase(), best = null, area = 1e12;
        [].forEach.call(document.querySelectorAll('body *'), function (x) {
          if (!visibile(x) || (x.innerText || '').toLowerCase().indexOf(t) < 0) return;
          var r = x.getBoundingClientRect(); if (r.width * r.height < area) { area = r.width * r.height; best = x; }
        });
        if (!best) throw new Error('Testo "' + c.testo + '" non trovato nella pagina.');
        e = best;
      }
      if (c.n != null && (!e || !document.contains(e))) throw new Error('Elemento ' + c.n + ' non c\'e piu: rileggi la pagina.');
      if (c.cmd === 'click') { e.scrollIntoView({ block: 'center' }); e.click(); }
      else if (c.cmd === 'type') scrivi(e, String(c.testo || ''));
      else if (c.cmd === 'key') { ['keydown', 'keyup'].forEach(function (t) { e.dispatchEvent(new KeyboardEvent(t, { key: c.testo || 'Enter', bubbles: true })); }); if ((c.testo || 'Enter') === 'Enter' && e.form) e.form.requestSubmit ? e.form.requestSubmit() : e.form.submit(); }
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
      else if (c.cmd === 'goto') location.href = String(c.testo);
      else if (c.cmd === 'back') history.back();
      else throw new Error('Comando non previsto: ' + c.cmd);
      return { ok: true };
    } catch (er) { return { ok: false, msg: String(er.message || er) }; }
  }
  window.ABX = { leggi: leggi, esegui: esegui };
})();
