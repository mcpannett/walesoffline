// Runs in the story page the reader opened. Returns the article as plain pieces: text, headings and its own photos. Nothing is stored.
function readStory() {
  // Advert placeholders hold invisible characters. Text without a letter or number counts as empty.
  var clean = function (s) { s = (s || '').replace(/[\u00ad\u200b-\u200f\u2060-\u2064\ufeff]/g, '').replace(/\s+/g, ' ').trim(); return /[\p{L}\p{N}]/u.test(s) ? s : ''; };
  var body = document.body ? document.body.innerText || '' : '';
  if (body.length < 1500 && /not a robot|verify (that )?you|enable javascript/i.test(body)) return JSON.stringify({check: true});
  var junk = /^(read (more|next)\b|see also\b|subscribe\b|advert(isement)?\b|article continues|click here|sign up\b|follow us\b|don't miss\b|view \d+ images?$|add us as|join (our|the)\b.*(whatsapp|newsletter|community|channel|group)|get (the|our|more|all)\b.*(newsletter|inbox|updates|from us)|(choose|make|add) .*(favourite|preferred source)|.*(whatsapp|newsletter).*(sign up|click|tap|join|subscribe)|(related|recommended)( articles| stories)?$|share( this)?$|comments?$|loading.*$|the post .* appeared first on)/i;
  var ld = {};
  document.querySelectorAll('script[type="application/ld+json"]').forEach(function (s) {
    try { var walk = function (o) { if (!o || typeof o !== 'object') return; if (Array.isArray(o)) return o.forEach(walk);
      if (/Article|BlogPosting/.test(String(o['@type']))) { if (!ld.headline) ld = o; } if (o['@graph']) walk(o['@graph']); }; walk(JSON.parse(s.textContent)); } catch (e) {}
  });
  // Story photos sit inside "tap to enlarge" buttons, which Readability deletes. Mark their places first.
  var copy = document.cloneNode(true), kept = [];
  copy.querySelectorAll('button').forEach(function (b) {
    if (!b.querySelector('img') || clean(b.textContent).length > 600) return;
    var p = copy.createElement('p'); p.textContent = 'STORYPHOTO' + kept.length + 'X'; kept.push(b); b.replaceWith(p);
  });
  var r = new Readability(copy, {serializer: function (e) { return e; }}).parse();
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
  function caption(f) {
    var c = f && f.querySelector('figcaption'); if (!c) return '';
    var parts = [].map.call(c.querySelectorAll('span'), function (x) { return x.querySelector('span') ? '' : clean(x.textContent); }).filter(Boolean), all = clean(c.textContent);
    return parts.length > 1 && parts.join('').replace(/\s/g, '') === all.replace(/\s/g, '') ? parts.join(' ') : all.replace(/(\S)\(Image:/, '$1 (Image:');
  }
  // Live pages mark each update with a line such as "Today18:02 GMT" or "20:42KEY EVENT", sometimes with the reporter's name.
  var month = '(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|June?|July?|Aug(?:ust)?|Sept?(?:ember)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)', dayName = '(?:(?:Mon|Tue|Tues|Wed|Wednes|Thu|Thur|Thurs|Fri|Sat|Satur|Sun)(?:day)?)';
  var stamp = new RegExp('^(?:(Today|Yesterday|' + dayName + '|(?:' + dayName + ',? )?(?:\\d{1,2}(?:st|nd|rd|th)? ' + month + '|' + month + ' \\d{1,2})(?:,? \\d{4})?)|\\d+ \\w+ ago)?,? ?((?:[01]\\d|2[0-3]):[0-5]\\d) ?(GMT|BST)?,? ?(?:(KEY EVENT|Key [Ee]vent)|([A-Z][\\p{L}\'\u2019.-]*(?: [A-Z][\\p{L}\'\u2019.-]*){1,3}))?$', 'u');
  function time(s) {
    var m = s.length < 90 && s.match(stamp); if (!m) return false;
    out.push({t: 'time', s: (m[1] ? m[1] + ' ' : '') + m[2] + (m[3] ? ' ' + m[3] : ''), key: !!m[4], by: m[5] || ''}); return true;
  }
  function text(t, e) {
    var s = clean(e.textContent), mark = s.match(/^STORYPHOTO(\d+)X$/);
    if (mark) { kept[+mark[1]].querySelectorAll('img').forEach(function (i) { img(i, caption(i.closest('figure')) || caption(i.closest('[data-testid^="imageembed"]') || kept[+mark[1]])); }); return; } if (!s || (s.length < 260 && junk.test(s))) return;
    if (t === 'p' && time(s)) return;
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
      if (g === 'FIGURE') { var cap = caption(c); c.querySelectorAll('img').forEach(function (i) { img(i, cap); }); continue; }
      if (/^(P|H[1-6]|LI|BLOCKQUOTE)$/.test(g)) { c.querySelectorAll('img').forEach(function (i) { img(i, ''); }); text(g[0] === 'H' ? 'h' : g === 'LI' ? 'li' : g === 'BLOCKQUOTE' ? 'q' : 'p', c); continue; }
      if (c.children.length || /^(A|SPAN|DIV)$/.test(g) === false) { walk(c); continue; }
      text('p', c);
    }
  })(r.content);
  var h1 = document.querySelector('h1'), title = clean(ld.headline || (h1 && h1.textContent) || r.title);
  while (out.length && /^(h|p)$/.test(out[0].t) && out[0].s === title) out.shift();
  // The writer's name and the time are shown separately.
  out = out.filter(function (b, i) { return !(i < 5 && b.t === 'p' && b.s.length < 200 && /\d\d:\d\d,? \d{1,2} \w{3,9} \d{4}/.test(b.s)); });
  var og = document.querySelector('meta[property="og:image"]');
  for (var at = 1; at < 4 && at < out.length; at++) if (out[0].t !== 'img' && out[at].t === 'img' && (at === 1 || og && key(og.content || '') === key(out[at].s))) out.unshift(out.splice(at, 1)[0]);
  // The main photo often sits above the story text, where Readability drops it: put it back, with its caption.
  if (og && og.content && !(out[0] && out[0].t === 'img')) {
    var n = out.length, k = key(og.content), cap = '';
    document.querySelectorAll('figure').forEach(function (f) { var i = f.querySelector('img'); if (!cap && i && [i.getAttribute('data-src'), i.getAttribute('src')].some(function (u) { return u && key(u) === k; })) cap = caption(f); });
    photo(og.content, cap); if (out.length > n) out.unshift(out.pop());
  }
  // A time with nothing under it is an update that held only an embed.
  out = out.filter(function (b, i) { return b.t !== 'time' || out[i + 1] && out[i + 1].t !== 'time'; });
  var by = ld.author ? [].concat(ld.author).map(function (a) { return clean(a && a.name || (typeof a === 'string' ? a : '')); }).filter(Boolean).join(', ') : clean(r.byline);
  var d = document.querySelector('meta[name="description"]'), intro = clean(d && d.content).slice(0, 400);
  // The summary often repeats the opening lines: show it once.
  var words = function (s) { return s.toLowerCase().replace(/[^a-z0-9]/g, '').slice(0, 40); };
  var first = out.filter(function (b) { return b.t !== 'img'; }).slice(0, 3).filter(function (b) { return words(b.s) === words(intro); })[0];
  if (first && first.t === 'h') { intro = first.s; out.splice(out.indexOf(first), 1); } else if (first) intro = '';
  return JSON.stringify({title: title, by: by.slice(0, 120), date: String(ld.datePublished || r.publishedTime || ''), intro: intro, blocks: out.slice(0, 400), chars: chars});
}
