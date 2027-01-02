// Runs in the story page the reader opened. Returns the article as plain pieces: text, headings and its own photos. Nothing is stored.
function readStory() {
  // Advert placeholders hold invisible characters. Text without a letter or number counts as empty.
  var clean = function (s) { s = (s || '').replace(/[\u00ad\u200b-\u200f\u2060-\u2064\ufeff]/g, '').replace(/\s+/g, ' ').trim(); return /[\p{L}\p{N}]/u.test(s) ? s : ''; };
  var body = document.body ? document.body.innerText || '' : '';
  if (body.length < 1500 && /not a robot|verify (that )?you|enable javascript/i.test(body)) return JSON.stringify({check: true});
  // A match page holds only its newest 15 updates. Ask the live-score service for the rest, as the page's own "Load more" button does.
  var feed = matchFeed();
  if (feed && !feed.done) return '';  // Read again in a moment
  var junk = /^(read (more|next)\b|see also\b|subscribe\b|advert(isement)?\b|article continues|click here|.*\bclick here to add\b|sign up\b|follow us\b|don't miss\b|view \d+ images?$|add us as|join (our|the)\b.*(whatsapp|newsletter|community|channel|group)|get (the|our|more|all)\b.*(newsletter|inbox|updates|from us)|(choose|make|add) .*(favourite|preferred source)|.*(whatsapp|newsletter).*(sign up|click|tap|join|subscribe)|(related|recommended)( articles| stories)?$|share( this)?$|comments?$|view post$|content cannot be displayed without consent\.?$|loading.*$|the post .* appeared first on)/i;
  var ld = {};
  document.querySelectorAll('script[type="application/ld+json"]').forEach(function (s) {
    try { var walk = function (o) { if (!o || typeof o !== 'object') return; if (Array.isArray(o)) return o.forEach(walk);
      if (/Article|BlogPosting/.test(String(o['@type']))) { if (!ld.headline) ld = o; } if (o['@graph']) walk(o['@graph']); }; walk(JSON.parse(s.textContent)); } catch (e) {}
  });
  // Story photos sit inside "tap to enlarge" buttons, which Readability deletes. Mark their places first.
  var copy = document.cloneNode(true), kept = [];
  // A live page's banner (LIVE, "Updated 1 min ago", headline, photo) is shown in other ways. Its caption goes with the main photo.
  var hero = copy.querySelector('header[class*="LiveEventHero"]'), heroCap = '';
  if (hero) {
    heroCap = caption(hero);
    hero.remove();
    copy.querySelectorAll('[data-testid="byline-content"]').forEach(function (b) { b.remove(); });
  }
  // Match updates come from a live-score service, with its own layout: read them piece by piece, not as loose words.
  var match = copy.querySelector('.tik4-live') ? live(copy.querySelector('.tik4-live'), feed && feed.events, feed && feed.score) : null;
  if (match && match.length) copy.querySelectorAll('tickaroo-liveblog, .tik4-live').forEach(function (b) { b.remove(); }); else match = null;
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
  // Updates as the live-score service sends them, newest first, in the same pieces as live() makes from the page.
  function updates(list) {
    var out = [], day = function (d) { return d.toLocaleDateString('en-GB', {timeZone: 'Europe/London', day: 'numeric', month: 'long'}); };
    var names = function (s, as) { return (s.players || []).filter(function (p) { return !as || p.event_player_type === as; }).map(function (p) { return clean(p.player && p.player.name); }).filter(Boolean).join(', '); };
    var who = function (s) {
      if (/substitution/.test(s.event_type)) return [names(s, 'in') && 'On: ' + names(s, 'in'), names(s, 'out') && 'Off: ' + names(s, 'out')].filter(Boolean).join('. ');
      var made = names(s, 'assist'), all = (s.players || []).filter(function (p) { return p.event_player_type !== 'assist'; });
      return [names({players: all}), made && 'Assist: ' + made].filter(Boolean).join('. ');
    };
    list.forEach(function (e) {
      var s = e.sport_event || {}, parts = [], kind = clean(s.title).toLowerCase().replace(/^./, function (c) { return c.toUpperCase(); }), phase = clean(s.phase && s.phase.name);
      (e.contents || []).forEach(function (c) {
        var type = String(c._type).split('::').pop();
        if (type === 'EmojiContentBlock') { var head = clean(new DOMParser().parseFromString(String(c.title || ''), 'text/html').body.textContent); if (head) parts.push({t: 'h', s: head}); }
        else if (type === 'RichTextContentBlock' || type === 'QuoteContentBlock') rich(new DOMParser().parseFromString(String(c.text || ''), 'text/html').body, parts, type[0] === 'Q');
        else if (type === 'SportEventContentBlock' && c.title) parts.push({t: 'p', s: [clean(c.title), who(c)].filter(Boolean).join(': ')});
        else if (type === 'MultiMediaContentBlock') (c.items || []).forEach(function (i) {
          var m = (e.media || []).filter(function (x) { return x.local_id === i.media_local_id && x.subtype === 'i'; })[0];
          if (m && /^imageservice:\/\//.test(m.url)) parts.push({t: 'img', s: 'https://cdn.tickaroo.com/mediagw/image/c_fill%2Cw_' + Math.min(m.width || 840, 840) + '%2Ch_' + Math.round(Math.min(m.width || 840, 840) * (m.height && m.width ? m.height / m.width : .66)) + '/f_webp/' + m.url, cap: clean(i.credit) ? '(Image: ' + clean(i.credit) + ')' : ''});
        });
      });
      var d = new Date(parseInt(e.sort, 16) * 1000 || e.created_at * 1000), when = clean(s.time_of_play) || phase;
      if (!when) when = (day(d) === day(new Date()) ? 'Today' : day(d)) + ' ' + d.toLocaleTimeString('en-GB', {timeZone: 'Europe/London', hour: '2-digit', minute: '2-digit'});
      var by = who(s);
      if (!parts.length && !kind && !phase) return;
      out.push({t: 'time', s: when, tag: kind, who: by, by: '', alone: !parts.length});
      out = out.concat(parts);
    });
    return out;
  }
  function rich(r, parts, quote) {
    r.querySelectorAll('br').forEach(function (x) { x.replaceWith('\n'); });
    var pieces = r.querySelectorAll('p, li, h1, h2, h3, h4, blockquote'); if (!pieces.length) pieces = r.children.length && ![].some.call(r.childNodes, function (n) { return n.nodeType === 3 && clean(n.nodeValue); }) ? r.children : [r];
    [].forEach.call(pieces, function (p) { p.textContent.split(/\n\s*\n/).forEach(function (s) { s = clean(s); if (s && !(s.length < 260 && junk.test(s))) parts.push({t: p.tagName === 'LI' ? 'li' : /^H\d/.test(p.tagName) ? 'h' : quote || p.tagName === 'BLOCKQUOTE' ? 'q' : 'p', s: s}); }); });
  }
  function live(box, list, now) {
    var out = [], at = function (e, c) { var x = e.querySelector(c); return x ? clean(x.textContent) : ''; }, sb = box.querySelector('.tik4-sb');
    if (sb) {
      var home = at(sb, '.tik4-sb__t--ht .tik4-sb__t__n__n') || at(sb, '.tik4-sb__t--ht .tik4-sb__t__n__sn'), away = at(sb, '.tik4-sb__t--at .tik4-sb__t__n__n') || at(sb, '.tik4-sb__t--at .tik4-sb__t__n__sn');
      var hs = at(sb, '.tik4-sb__s--ht'), as = at(sb, '.tik4-sb__s--at'), note = at(sb, '.tik4-sbli__l');
      if (now && clean(now.home_score) && clean(now.away_score)) { hs = clean(now.home_score); as = clean(now.away_score); }
      if (home && away) out.push({t: 'score', s: home + (hs && as ? ' ' + hs + '-' + as + ' ' : ' v ') + away + (note ? ' (' + note + ')' : ''), home: home, away: away, hs: hs, as: as, note: note});
    }
    if (list && list.length) return out.concat(updates(list));
    box.querySelectorAll('.tik4-event').forEach(function (e) {
      var parts = [], kind = (e.className.match(/tik4-event--sport--[a-z]+-([a-z-]+)/) || [])[1] || '';
      kind = /^(pause|resume|start|end|begin|finish)\b/.test(kind) ? '' : kind === 'goal-opportunity' ? 'Scoring chance' : kind.replace(/-/g, ' ').replace(/^./, function (c) { return c.toUpperCase(); });
      e.querySelectorAll('.tik4-content-block').forEach(function (b) {
        b.querySelectorAll('.tik4-rich-text').forEach(function (r) {
          rich(r, parts);
        });
        b.querySelectorAll('.tik4-media-list img').forEach(function (i) { parts.push({i: i, cap: caption(i.closest('figure'))}); });
      });
      var when = (at(e, '.tik4-meta__ts__date') + ' ' + (at(e, '.tik4-meta__ts__time__val') || at(e, '.tik4-meta__ts__time'))).trim();
      if (!parts.length && !kind && /\d/.test(when)) return;
      if (when || kind) out.push({t: 'time', s: when || kind, tag: when ? kind : '', by: at(e, '.tik4-author__name__t'), alone: !parts.length});
      out = out.concat(parts);
    });
    return out;
  }
  function caption(f) {
    var c = f && f.querySelector('figcaption'); if (!c) return '';
    var head = c.querySelector('[data-testid="caption-header"]'), count = head ? clean(head.textContent) : '';
    var parts = [].map.call(c.querySelectorAll('span'), function (x) { return x.querySelector('span') ? '' : clean(x.textContent); }).filter(Boolean), all = clean(c.textContent);
    var text = parts.length > 1 && parts.join('').replace(/\s/g, '') === all.replace(/\s/g, '') ? parts.join(' ') : all.replace(/(\S)\(Image:/, '$1 (Image:');
    // A gallery numbers its photos: keep that apart from the words.
    return count && /^\d+ of \d+$/.test(count) && text.indexOf(count) === 0 ? count + ' \u00b7 ' + clean(text.slice(count.length)) : text;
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
  if (match) {
    var score = match[0].t === 'score' ? match.shift() : null, writer = [].concat(ld.author || []).map(function (a) { return clean(a && a.name); });
    if (score) out.unshift(score);
    match.forEach(function (b) { if (b.i) { img(b.i, b.cap); return; } if (b.t === 'time' && writer.indexOf(b.by) >= 0) b.by = ''; out.push(b); if (b.t !== 'time' && b.t !== 'img') chars += b.s.length; });
  }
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
    photo(og.content, cap || heroCap); if (out.length > n) out.unshift(out.pop());
  }
  // A time with nothing under it is an update that held only an embed.
  out = out.filter(function (b, i) { return b.t !== 'time' || b.alone || out[i + 1] && out[i + 1].t !== 'time'; });
  var by = ld.author ? [].concat(ld.author).map(function (a) { return clean(a && a.name || (typeof a === 'string' ? a : '')); }).filter(Boolean).join(', ') : clean(r.byline);
  var d = document.querySelector('meta[name="description"]'), intro = clean(d && d.content).slice(0, 400);
  // The summary often repeats the opening lines: show it once.
  var words = function (s) { return s.toLowerCase().replace(/[^a-z0-9]/g, '').slice(0, 40); };
  var first = out.filter(function (b) { return b.t !== 'img'; }).slice(0, 3).filter(function (b) { return words(b.s) === words(intro); })[0];
  if (first && first.t === 'h') { intro = first.s; out.splice(out.indexOf(first), 1); } else if (first) intro = '';
  // Some photos have their caption beside them instead of inside.
  out = out.filter(function (b, i) { var p = out[i - 1]; if (b.t !== 'p' || !p || p.t !== 'img' || p.cap || b.s.length > 300 || !/\((Image|Picture|Photo): ?[^)]*\)$/.test(b.s)) return true; p.cap = b.s.replace(/(\S)\((Image|Picture|Photo):/, '$1 ($2:'); return false; });
  // On some sites the caption sits outside the photo's own box: look each missing one up on the page, and don't show it again as text.
  var beside = {};
  document.querySelectorAll('[data-testid="leadimage"],[data-testid^="imageembed"]').forEach(function (e) { var c = caption(e); if (c) e.querySelectorAll('img').forEach(function (i) { [i.getAttribute('data-src'), i.getAttribute('src')].forEach(function (u) { if (u && !beside[key(u)]) beside[key(u)] = c; }); }); });
  out.forEach(function (b) { if (b.t === 'img' && !b.cap) b.cap = beside[key(b.s)] || ''; });
  var bare = function (x) { return String(x).replace(/\s/g, ''); }, caps = out.filter(function (b) { return b.t === 'img' && b.cap; }).map(function (b) { return bare(b.cap); });
  out = out.filter(function (b) { return !(b.t === 'p' && b.s.length > 15 && caps.indexOf(bare(b.s)) >= 0); });
  // A gallery shows only its first photos until it is opened. The rest are listed in the page's own data: add them after the last one on show.
  var at = {}, last = -1; out.forEach(function (b, i) { if (b.t === 'img') at[key(b.s)] = i; });
  var rest = gallery().filter(function (g) { return /^https:\/\/i2-prod\./.test(g.s); });
  rest.forEach(function (g) { if (key(g.s) in at) last = Math.max(last, at[key(g.s)]); });
  if (last >= 0) { rest = rest.filter(function (g) { var k = key(g.s); if (!(k in at)) return true; delete at[k]; return false; }); out.splice.apply(out, [last + 1, 0].concat(rest)); }
  // Say so when older updates are missing.
  var total = 0, shown = document.querySelectorAll('[data-testid="live-event-copylink"]').length, cut = !!(feed && feed.cut);
  if (shown) document.querySelectorAll('script:not([src])').forEach(function (s) { var m = s.textContent.match(/totalEntries\\?":(\d+)/); if (m) total = +m[1]; });
  return JSON.stringify({title: title, by: by.slice(0, 120), date: String(ld.datePublished || r.publishedTime || ''), intro: intro, blocks: out.slice(0, 2000), chars: chars, cut: cut || total > shown});
}
// All updates of the match on this page, newest first. Gives up after four seconds, and then the page's own 15 are shown.
function matchFeed() {
  var tag = document.querySelector('tickaroo-liveblog[liveblogid][clientid]'); if (!tag) return null;
  if (window.allUpdates) { if (!allUpdates.done && Date.now() - allUpdates.began > 4000) { allUpdates.done = true; allUpdates.cut = !!document.querySelector('.tik4-load-more-bottom__button'); } return allUpdates; }
  var f = window.allUpdates = {began: Date.now(), done: false, cut: false, events: null}, got = [], seen = {}, asked = 0;
  var end = function () { if (f.done) return; f.done = true; if (got.length) f.events = got; else f.cut = !!document.querySelector('.tik4-load-more-bottom__button'); };
  var ask = function (after) {
    asked++;
    fetch('https://cdn.tickaroo.com/api/v6/ticker/show.json?id=' + encodeURIComponent(tag.getAttribute('liveblogid')) + '&limit=50' + (after ? '&continue_event_id=' + encodeURIComponent(after) : '') + '&client_id=' + encodeURIComponent(tag.getAttribute('clientid')), {credentials: 'omit'})
      .then(function (r) { if (!r.ok) throw 0; return r.json(); }).then(function (j) {
        var fresh = (j.events || []).filter(function (e) { return e.local_id && !seen[e.local_id] && (seen[e.local_id] = 1); }).sort(function (a, b) { return a.sort < b.sort ? 1 : a.sort > b.sort ? -1 : 0; });
        got = got.concat(fresh);
        f.score = f.score || ((j.game || {}).scoreboard || {}).score;
        var all = (((j.game || {}).summary || {}).event_cnt || 0);
        if (fresh.length && got.length < all && asked < 8) ask(fresh[fresh.length - 1].local_id); else { f.cut = got.length < all; end(); }
      }).catch(function () { f.cut = true; end(); });
  };
  ask('');
  return f;
}
// The open gallery's photos, as listed in the data that came with the page. Nothing is asked for.
function gallery() {
  var box = document.querySelector('[data-testid="gallery"],[data-testid="image-count-label"]'); if (!box) return [];
  var all = '', best = [];
  document.querySelectorAll('script:not([src])').forEach(function (s) { var m = s.textContent.match(/^\s*self\.__next_f\.push\(\[1,("[\s\S]*")\]\)\s*;?\s*$/); if (m) try { all += JSON.parse(m[1]); } catch (e) { } });
  for (var from = all.indexOf('"images":['); from >= 0; from = all.indexOf('"images":[', from + 10)) {
    var i = from + 9, deep = 0, quoted = false;
    for (; i < all.length; i++) { var ch = all[i]; if (quoted) { if (ch === '\\') i++; else if (ch === '"') quoted = false; } else if (ch === '"') quoted = true; else if (ch === '[' || ch === '{') deep++; else if ((ch === ']' || ch === '}') && !--deep) break; }
    try {
      var list = JSON.parse(all.slice(from + 9, i + 1)).filter(function (x) { return x && typeof x.src === 'string' && x.data; });
      if (list.length > best.length && list.some(function (x) { return x.imageId && document.querySelector('[data-testid="imageembed-' + x.imageId + '"]'); })) best = list;
    } catch (e) { }
  }
  return best.map(function (x, n) {
    var t = String(x.data.captionTitle || '').replace(/\s+/g, ' ').trim(), c = String(x.data.captionCredit || '').replace(/\s+/g, ' ').trim();
    return {t: 'img', s: x.src, cap: [(n + 1) + ' of ' + best.length, [t, c && '(Image: ' + c + ')'].filter(Boolean).join(' ')].filter(Boolean).join(' \u00b7 '), more: true};
  });
}
