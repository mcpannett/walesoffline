// Runs in the story page the reader opened. Returns the article as plain pieces: text, headings and its own photos. Nothing is stored.
function readStory() {
  var clean = function (s) { return (s || '').replace(/\s+/g, ' ').trim(); };
  var body = document.body ? document.body.innerText || '' : '';
  if (body.length < 1500 && /not a robot|verify (that )?you|enable javascript/i.test(body)) return JSON.stringify({check: true});
  var junk = /^(read (more|next)\b|see also\b|subscribe\b|advert(isement)?\b|article continues|click here|sign up\b|follow us\b|don't miss\b|view \d+ images?$|add us as|join (our|the)\b.*(whatsapp|newsletter|community|channel|group)|get (the|our|more|all)\b.*(newsletter|inbox|updates|from us)|(choose|make|add) .*(favourite|preferred source)|.*(whatsapp|newsletter).*(sign up|click|tap|join|subscribe)|(related|recommended)( articles| stories)?$|share( this)?$|comments?$|loading.*$|the post .* appeared first on)/i;
  var ld = {};
  document.querySelectorAll('script[type="application/ld+json"]').forEach(function (s) {
    try { var walk = function (o) { if (!o || typeof o !== 'object') return; if (Array.isArray(o)) return o.forEach(walk);
      if (/Article|BlogPosting/.test(String(o['@type']))) { if (!ld.headline) ld = o; } if (o['@graph']) walk(o['@graph']); }; walk(JSON.parse(s.textContent)); } catch (e) {}
  });
  var r = new Readability(document.cloneNode(true), {serializer: function (e) { return e; }}).parse();
  if (!r || !r.content) return '';
  var out = [], seen = {}, chars = 0;
  var key = function (u) { var m = u.match(/article(\d+)\.ece/); return m ? m[1] : u.split('?')[0].replace(/-\d+x\d+(?=\.\w+$)/, ''); };
  function photo(u, cap) {
    try { u = new URL(u, location.href); } catch (e) { return; }
    if (u.protocol !== 'https:' || /\.(svg|gif)$|logo|icon|avatar|pixel|spacer|advert|banner/i.test(u.pathname)) return;
    var k = key(u.href); if (seen[k]) { if (cap && !seen[k].cap) seen[k].cap = cap; return; }
    out.push(seen[k] = {t: 'img', s: u.href, cap: cap || ''});
  }
  function img(i, cap) {
    var a = i.closest('a[href]'), w = parseInt(i.getAttribute('width'), 10);
    if (w && w < 150) return;
    if (a) try { var h = new URL(a.href, location.href); if (/^http/.test(h.protocol) && h.hostname.split('.').slice(-3).join('.') !== location.hostname.split('.').slice(-3).join('.') && !/\.(jpe?g|png|webp)$/i.test(h.pathname)) return; } catch (e) {}
    var best = i.getAttribute('data-src') || i.getAttribute('src') || '', bw = 0;
    (i.getAttribute('srcset') || i.getAttribute('data-srcset') || '').split(/,\s+/).forEach(function (p) { var m = p.trim().match(/^(\S+)\s+(\d+)w$/); if (m && +m[2] > bw && +m[2] <= 1300) { bw = +m[2]; best = m[1]; } });
    if (best && !/^data:/.test(best)) photo(best, cap);
  }
  function text(t, e) {
    var s = clean(e.textContent); if (!s || (s.length < 260 && junk.test(s))) return;
    var links = 0; e.querySelectorAll('a').forEach(function (a) { links += clean(a.textContent).length; });
    if (t === 'li' && links > s.length * .9) return;  // Lists of links to other stories
    out.push({t: t, s: s}); if (t !== 'h') chars += s.length;
  }
  (function walk(n) {
    for (var c = n.firstChild; c; c = c.nextSibling) {
      if (c.nodeType === 3) { var s = clean(c.nodeValue); if (s.length > 40 && !junk.test(s)) { out.push({t: 'p', s: s}); chars += s.length; } continue; }
      if (c.nodeType !== 1) continue;
      var g = c.tagName;
      if (/^(SCRIPT|STYLE|NOSCRIPT|IFRAME|FORM|BUTTON|ASIDE|FOOTER|NAV|TABLE)$/.test(g)) continue;
      if (g === 'IMG') { img(c, ''); continue; }
      if (g === 'FIGURE') { var f = c.querySelector('figcaption'), cap = f ? clean(f.textContent) : ''; c.querySelectorAll('img').forEach(function (i) { img(i, cap); }); continue; }
      if (/^(P|H[1-6]|LI|BLOCKQUOTE)$/.test(g)) { c.querySelectorAll('img').forEach(function (i) { img(i, ''); }); text(g[0] === 'H' ? 'h' : g === 'LI' ? 'li' : g === 'BLOCKQUOTE' ? 'q' : 'p', c); continue; }
      if (c.children.length || /^(A|SPAN|DIV)$/.test(g) === false) { walk(c); continue; }
      text('p', c);
    }
  })(r.content);
  var h1 = document.querySelector('h1'), title = clean(ld.headline || (h1 && h1.textContent) || r.title);
  while (out.length && /^(h|p)$/.test(out[0].t) && out[0].s === title) out.shift();
  var og = document.querySelector('meta[property="og:image"]');
  // The main photo often sits above the story text, where Readability drops it: put it back, with its caption.
  if (og && og.content && !(out[0] && out[0].t === 'img')) {
    var n = out.length, k = key(og.content), cap = '';
    document.querySelectorAll('figure').forEach(function (f) { var i = f.querySelector('img'), c = f.querySelector('figcaption'); if (!cap && i && c && [i.getAttribute('data-src'), i.getAttribute('src')].some(function (u) { return u && key(u) === k; })) cap = clean(c.textContent); });
    photo(og.content, cap); if (out.length > n) out.unshift(out.pop());
  }
  var by = ld.author ? [].concat(ld.author).map(function (a) { return clean(a && a.name || (typeof a === 'string' ? a : '')); }).filter(Boolean).join(', ') : clean(r.byline);
  var d = document.querySelector('meta[name="description"]'), intro = clean(d && d.content).slice(0, 400);
  // The summary often repeats the opening lines: show it once.
  var words = function (s) { return s.toLowerCase().replace(/[^a-z0-9]/g, '').slice(0, 40); };
  var first = out.filter(function (b) { return b.t !== 'img'; }).slice(0, 3).filter(function (b) { return words(b.s) === words(intro); })[0];
  if (first && first.t === 'h') { intro = first.s; out.splice(out.indexOf(first), 1); } else if (first) intro = '';
  return JSON.stringify({title: title, by: by.slice(0, 120), date: String(ld.datePublished || r.publishedTime || ''), intro: intro, blocks: out.slice(0, 400), chars: chars});
}
