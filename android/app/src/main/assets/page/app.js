const $=i=>document.getElementById(i),el=(t,s,c)=>{const e=document.createElement(t);if(s)e.textContent=s;if(c)e.className=c;return e};
let data=null,cur='Headlines',lastText='',newsY=0,artY=0,mode='news',art=null,upd=null;
// Settings stay on this phone.
paint();
// English or Welsh. The app's own words come from cy.json; news text is translated on the phone by Google's translator.
let lang=set.get('lang','en'),welsh='',CY={},memo=new Map();try{memo=new Map(JSON.parse(set.get('memo','[]')))}catch{}
const W=(s,v)=>{const r=lang==='cy'&&CY[s]||s;return v===undefined?r:r.replace('{}',v)};
const wait=new Map(),line=[];let running=0;
function toWelsh(s){if(memo.has(s))return Promise.resolve(memo.get(s));if(!wait.has(s))wait.set(s,new Promise(ok=>{line.push([s,ok]);next()}));return wait.get(s)}
function next(){while(running<3&&line.length){const [s,ok]=line.shift();running++;fetch('/api/tr?t='+encodeURIComponent(s)).then(async r=>{if(!r.ok)throw 0;const w=await r.text();memo.set(s,w);if(memo.size>600)memo.delete(memo.keys().next().value);ok(w)}).catch(()=>ok(s)).finally(()=>{running--;wait.delete(s);if(!line.length&&!running)set.put('memo',JSON.stringify([...memo].filter(m=>m[0].length<300).slice(-250)));next()})}}
// Shows news text now, and swaps in the Welsh when it is ready.
function tx(e,s){if(lang!=='cy'||welsh!=='ready')e.textContent=s;else if(memo.has(s))e.textContent=memo.get(s);else{e.textContent=s;toWelsh(s).then(w=>{if(lang==='cy')e.textContent=w})}return e}
function words2(){document.documentElement.lang=lang==='cy'?'cy':'en-GB';document.querySelectorAll('[data-w]').forEach(n=>n.textContent=W(n.dataset.w));document.querySelectorAll('[data-label]').forEach(n=>n.setAttribute('aria-label',W(n.dataset.label)));
 document.querySelectorAll('#lang button').forEach(b=>b.setAttribute('aria-checked',b.dataset.l===lang));if(lang==='cy')$('short').textContent='Y ffeithiau';$('legal').hidden=lang!=='cy';credit()}
function credit(){const dark=document.documentElement.dataset.theme==='dark'||!document.documentElement.dataset.theme&&matchMedia('(prefers-color-scheme:dark)').matches,ok=welsh==='ready';$('credit').hidden=lang!=='cy'||mode==='settings'||!welsh;$('badge').hidden=!ok;$('badge').src='google-'+(dark?'dark':'light')+'.png';
 $('credmsg').textContent=W(ok?'It can contain mistakes.':welsh==='failed'?"Couldn't download Welsh. Check your connection, then tap here.":'Getting Welsh ready (about 30 MB). You can carry on reading.');$('credmsg').disabled=welsh!=='failed'}
// The app says which language is on and whether the Welsh is ready.
function language(l,state){if(l===lang&&state===welsh)return;lang=l;welsh=state;set.put('lang',l);redraw()}
// The app's name and logo, as the phone app has them.
let who={name:false,logo:false,asked:false};
function brand(b){who=b;const l=$('logo');l.replaceChildren(el('b',b.name?'Cymru':'Wales'),b.name?'All-lein':'Offline');l.classList.toggle('cy',b.name);document.title=l.textContent;if(mode==='settings')settings()}
function redraw(){words2();if(data){tabs();draw()}if(art&&mode==='article'){const y=scrollY;showArticle(art);scrollTo(0,y)}if(mode==='settings')settings();if(upd)appUpdate(upd)}
document.querySelectorAll('#lang button').forEach(b=>b.onclick=()=>{if(b.dataset.l===lang)return;if(b.dataset.l==='cy'&&!who.asked&&!memo.size){$('wname').checked=$('wlogo').checked=false;$('welcome').showModal();return}location.href='walesai://lang/'+b.dataset.l});
// The first time only: what Welsh involves, and whether to use the Welsh name and logo too.
$('wno').onclick=()=>$('welcome').close();$('wyes').onclick=()=>{$('welcome').close();location.href='walesai://lang/cy?name='+($('wname').checked?1:0)+'&logo='+($('wlogo').checked?1:0)};
$('credmsg').onclick=()=>location.href='walesai://lang/cy';
matchMedia('(prefers-color-scheme:dark)').addEventListener('change',()=>credit());
fetch('/cy.json').then(r=>r.json()).then(j=>{CY=j;if(lang==='cy')redraw()});
// Everything is added as plain text, so nothing in a headline or a story can run as code.
function inline(e,s){s.split(/\*\*(.+?)\*\*/).forEach((p,i)=>p&&e.append(i%2?el('b',p):p));return e}
function show(md){const o=$('facttext');o.replaceChildren();let ul=null;for(const l of md.split('\n')){const s=l.trim();let m;if(!s)continue;
 if(m=s.match(/^[-*•]\s+(.*)/)){if(!ul){ul=el('ul');o.append(ul)}ul.append(inline(el('li'),m[1]));continue}
 ul=null;if(m=s.match(/^#\s+(.*)/))o.append(inline(el('h1'),m[1]));else if(m=s.match(/^#{2,}\s+(.*)/))o.append(inline(el('h3'),m[1]));else o.append(inline(el('p'),s))}}
const hold=(n,big)=>{const f=document.createDocumentFragment();if(big)f.append(el('div','','ph big'));for(let i=0;i<n;i++)f.append(el('div','','ph l'),el('div','','ph l s'));return f};
function view(v){if(mode==='news')newsY=scrollY;if(mode==='article')artY=scrollY;mode=v;for(const n of ['news','article','facts','settings'])$(n).hidden=n!==v;bars();credit();choices();scrollTo(0,v==='news'?newsY:v==='article'?artY:0);offerUpdate()}
// The tabs and buttons at the top: a section opened from a red label has Back instead.
function bars(){const top=mode==='news'&&!trail.length;$('lang').hidden=$('nav').hidden=$('gear').hidden=!top;$('back').hidden=top}
// The phone app calls these two: one while the story loads, one with the clean article read from the page the reader opened.
// The list already knows the headline and photo, so those show at once.
let early=null;const photoId=u=>(u.match(/article(\d+)\.ece/)||[])[1]||u.split('?')[0];
function openArticle(u){art=null;artY=0;early=null;const x=u&&data&&[...Object.values(data.sections),...Object.values(more)].flat().find(x=>x.link.split(/[?#]/)[0]===u.split(/[?#]/)[0]);
 if(x){const f=el('figure'),i=pic(x);if(i){i.loading='eager';f.append(i);early={id:photoId(x.img),i}}$('story').replaceChildren(tx(el('h1'),x.title),x.summary?tx(el('p','','intro'),x.summary):'',i?f:'',hold(4))}else $('story').replaceChildren(hold(1,true),hold(4));ready=false;$('short').hidden=true;$('amsg').textContent=W('Opening story…');view('article');artY=0;scrollTo(0,0)}
// A story photo with its caption. It disappears if the photo can't load.
function photo(b,i){const f=el('figure');if(!i){i=el('img');i.referrerPolicy='no-referrer';i.src=b.s}i.alt=b.cap||'';i.onerror=()=>f.remove();f.append(i);if(b.cap)f.append(tx(el('figcaption'),b.cap));return f}
const photos=()=>art?art.blocks.filter(b=>b.t==='img'&&/^https:/.test(b.s)):[];
function showArticle(o){if(mode!=='article'&&!(mode==='news'&&o.force))return;if(mode!=='article')view('article');art=o;$('amsg').textContent='';const s=$('story');s.replaceChildren(tx(el('h1'),o.title));
 if(o.intro&&!o.blocks.some(b=>b.s===o.intro))s.append(tx(el('p','','intro'),o.intro));
 const d=new Date(o.date),t=[o.by&&W('By {}',o.by),isNaN(d)?'':date(d,true)+', '+hm(d/1000)].filter(Boolean).join(' · ');if(t)s.append(el('p',t,'by'));
 let ul=null;for(const b of o.blocks){if(b.t==='li'){if(!ul){ul=el('ul');s.append(ul)}ul.append(tx(el('li'),b.s));continue}ul=null;
  if(b.t==='img'){if(!/^https:/.test(b.s))continue;const same=early&&early.i.complete&&early.i.naturalWidth>=600&&early.id===photoId(b.s);s.append(photo(b,same&&early.i))}
  else if(b.t==='time'){const w=el('div','','when');w.append(el('span',W(b.s.split(' ')[0])+b.s.slice(b.s.split(' ')[0].length),'tag'));if(b.key)w.append(el('b',W('Key event')));if(b.by)w.append(el('span',b.by));s.append(w)}
  else s.append(tx(el(b.t==='h'?'h2':b.t==='q'?'blockquote':'p'),b.s))}
 ready=true;choices();scrollTo(0,0)}
const words=()=>[art.title,art.date&&'Published '+art.date,art.intro,...art.blocks.filter(b=>b.t!=='img').map(b=>b.s)].filter(Boolean).join('\n');
// The phone's own AI writes the facts. The phone app says what it can do through phoneAI().
let ready=false,from='news',phone={state:'checking',on:false};
const factsOn=()=>phone.on&&phone.state!=='no'&&phone.state!=='checking';
function choices(){$('short').hidden=mode!=='article'||!ready||!factsOn()}
function phoneAI(p){phone=p;choices();if(mode==='settings')settings()}
async function phoneFacts(r){if(mode!=='facts')return;if(r.error){$('facttext').replaceChildren(r.code?el('p',W('Error code: {}',r.code),'note'):'');$('msg').textContent=W(r.error);$('retry').hidden=false;return}
 let md=r.text;
 if(lang==='cy'&&welsh==='ready'){md=(await Promise.all(md.split('\n').map(async l=>{const m=l.match(/^(\s*(?:[-*•]|#+)?\s*)(.*)$/);return m[2]?m[1]+await toWelsh(m[2]):l}))).join('\n');if(mode!=='facts')return}
 show(md);$('msg').textContent='';$('facttext').append(el('p',W("Written by your phone's AI. It can get details wrong."),'note'));$('out').append(...photos().slice(1).map(b=>photo(b)))}
$('short').onclick=()=>{if(art)tidy(words())};
function settings(){const r=(on,t,f)=>{const b=el('button',t);b.type='button';b.setAttribute('role','radio');b.setAttribute('aria-checked',on);b.onclick=f;return b};
 $('theme').replaceChildren(...[['phone','Phone'],['light','Light'],['dark','Dark']].map(([k,n])=>r(set.get('theme','phone')===k,W(n),()=>{set.put('theme',k);paint();credit();settings();location.href='walesai://theme/'+k})));
 const pick=(name,logo)=>location.href='walesai://brand/set?name='+(name?1:0)+'&logo='+(logo?1:0),face=c=>{const b=r(who.logo===c,'',()=>pick(who.name,c)),i=el('img');i.src=c?'logo-c.png':'logo-w.png';i.alt=c?'C':'W';b.append(i);return b};
 $('brand').hidden=lang!=='cy'&&!who.name&&!who.logo;$('bname').replaceChildren(r(!who.name,'WalesOffline',()=>pick(false,who.logo)),r(who.name,'CymruAll-lein',()=>pick(true,who.logo)));$('blogo').replaceChildren(face(false),face(true));
 $('fb').hidden=!who.facebook;$('fbname').textContent=W('Open them in {}',$('logo').textContent);
 $('factson').checked=factsOn();$('factson').disabled=phone.state==='no'||phone.state==='checking';
 $('aistate').textContent=phone.state==='getting'?W('Getting ready {}. You can carry on reading.',phone.pct?phone.pct+'%':'').replace(' .','.'):W({checking:'Checking what this phone can do…',no:"This phone doesn't have the built-in AI this needs."}[phone.state]||"Uses your phone's own AI. Free, no login, and stories stay on your phone.")}
$('factson').onchange=e=>{const on=e.target.checked;phone.on=on;location.href='walesai://facts/'+(on?'on':'off');settings()};
$('gear').onclick=()=>{from=mode;settings();view('settings')};
function tidy(text){lastText=text;if(location.hash!=='#facts')history.pushState(null,'','#facts');view('facts');
 $('msg').textContent=W('Your phone is reading the story…');$('retry').hidden=true;
 // The headline and main photo show at once; the facts go under them, then the story's other photos.
 const t=el('div');t.id='facttext';t.append(hold(4));$('out').replaceChildren(art&&art.title?tx(el('h1'),art.title):'',...photos().slice(0,1).map(b=>photo(b)),t);location.href='walesai://facts/ask'}
$('retry').onclick=()=>tidy(lastText);$('back').onclick=()=>goBack();
// Also called by the phone app's Back button. Says whether there was anything to go back from.
function goBack(){for(const d of DIALOGS)if($(d).open){$(d).close();return true}if(mode==='news')return leaveLabel();if(mode==='settings'){view(from);return true}history.replaceState(null,'',location.pathname);view(mode==='facts'&&art?'article':'news');return true}
addEventListener('popstate',()=>view(location.hash==='#facts'?'facts':art?'article':'news'));
const hm=t=>new Date(t*1000).toLocaleTimeString('en-GB',{hour:'2-digit',minute:'2-digit'}),when=t=>(new Date(t*1000).toDateString()===new Date().toDateString()?'':date(new Date(t*1000))+', ')+hm(t);
function date(d,year){if(lang!=='cy')return d.toLocaleDateString('en-GB',year?{day:'numeric',month:'short',year:'numeric'}:{weekday:'short',day:'numeric',month:'short'});
 const m=d.getDate()+' '+['Ion','Chwe','Maw','Ebr','Mai','Meh','Gorff','Awst','Medi','Hyd','Tach','Rhag'][d.getMonth()];return year?m+' '+d.getFullYear():['Sul','Llun','Maw','Mer','Iau','Gwe','Sad'][d.getDay()]+', '+m}
function pic(x){if(!x.img)return'';const i=el('img');i.src=x.img;i.alt='';i.loading='lazy';i.referrerPolicy='no-referrer';i.onerror=()=>i.remove();return i}
// The red label under a headline opens that section, from its own feed. Labels that match a tab use the tab's feed; the story's address has the rest.
const TAB={'Local News':'Local','Rugby News':'Rugby','Football News':'Football'};let trail=[],title='',more={},moreAt={};
function target(x){const t=TAB[x.cat]||x.cat;if(Object.hasOwn(data.sections,t))return t;const m=x.link.match(/^https:\/\/www\.walesonline\.co\.uk((?:\/[a-z0-9-]+){1,4}\/)[^\/]+$/);return m&&!/\/(gallery|video)\//.test(m[1])?m[1]:''}
function openLabel(k,name){trail.push({cur,title,y:scrollY});cur=k;title=name;bars();draw();load();scrollTo(0,0)}
function leaveLabel(){const t=trail.pop();if(!t)return false;cur=t.cur;title=t.title;bars();draw();load();scrollTo(0,t.y);return true}
function meta(x){const m=el('div','','meta'),k=target(x);if(!x.cat||trail.length&&(k===cur||x.cat===title)){m.append(when(x.time));return m}
 if(!k||k===cur){m.append(tx(el('b'),x.cat),when(x.time));return m}
 const b=el('button','','label');b.type='button';b.append(tx(el('b'),x.cat));b.onclick=()=>openLabel(k,x.cat);m.append(b,when(x.time));return m}
function draw(){if(!data)return;const l=data.sections[cur]||more[cur]||[],bad=data.failed.includes(cur),at=data.checked[cur]||moreAt[cur];
 $('sect').hidden=!trail.length;$('sect').replaceChildren(tx(el('span'),title));
 $('status').textContent=bad?W("Couldn't refresh this section.")+(at?' '+W('Last checked {}.',hm(at)):''):l.length?'':W(at?'No stories here yet.':'Getting the headlines…');
 $('list').replaceChildren(...l.map((x,i)=>{const r=el('div','',i?'row':'lead'),h=el(i?'h2':'h1'),a=tx(el('a'),x.title);a.href=x.link;a.target='_blank';a.rel='noopener noreferrer';h.append(a);
  if(i){const d=el('div');d.append(h,meta(x));r.append(d,pic(x))}else r.append(pic(x),h,x.summary?tx(el('p'),x.summary):'',meta(x));return r}));
 if(!l.length&&!at&&!bad)$('list').replaceChildren(hold(4,true))}
function tabs(){$('nav').replaceChildren(...Object.keys(data.sections).map(n=>{const b=el('button',W(n));if(n===cur)b.setAttribute('aria-current','page');b.onclick=()=>section(n);return b}))}
function section(n){cur=n;tabs();draw();load();scrollTo(0,0);$('nav').querySelector('[aria-current]').scrollIntoView({inline:'center',block:'nearest'})}
// Swipe left or right on the news to change section. A mostly up-and-down or slow drag is not a swipe.
let swipe=null;const N=$('news');
N.addEventListener('touchstart',e=>{swipe=data&&e.touches.length===1?[e.touches[0].clientX,e.touches[0].clientY,Date.now()]:null},{passive:true});
N.addEventListener('touchcancel',()=>swipe=null);
N.addEventListener('touchend',e=>{if(!swipe)return;const t=e.changedTouches[0],x=t.clientX-swipe[0],y=Math.abs(t.clientY-swipe[1]),ms=Date.now()-swipe[2];swipe=null;if(mode!=='news'||trail.length||pulling||Math.abs(x)<60||Math.abs(x)<y*1.8||ms>700)return;
 const all=Object.keys(data.sections),n=all[all.indexOf(cur)+(x<0?1:-1)];if(!n)return;section(n);const l=$('list');l.className='';void l.offsetWidth;l.className=x<0?'next':'prev'});
// The app answers /api/items itself: "quick" gives what it saved last time, otherwise it reads that section's feed if it is over 10 minutes old.
let seen='';async function load(quick,pulled){const n=cur;try{const t=await(await fetch('/api/items?s='+encodeURIComponent(n)+(quick?'&quick=1':pulled?'&pulled=1':''))).text();if(t===seen)return;const first=!data;seen=t;data=JSON.parse(t);if(data.more){more[n]=data.more;moreAt[n]=data.moreAt}if(first)tabs();draw()}
 catch{seen='';$('status').textContent=W("Couldn't get the headlines. Check your connection.")}}
// Pull down at the top to refresh: the open section's headlines, or the story on screen.
let pullFrom=null,pulling=false;const P=$('pull'),spin=P.firstChild,far=70;
function refreshed(){pulling=false;P.classList.remove('go');P.style.height='';P.hidden=true;$('amsg').textContent=''}
function refresh(){pulling=true;P.hidden=false;P.style.height='56px';P.classList.add('go');spin.style.transform='';if(mode==='news'){const t=Date.now();load(false,true).then(()=>setTimeout(refreshed,Math.max(0,500-(Date.now()-t))))}else{$('amsg').textContent=W('Refreshing story…');location.href='walesai://story/reload'}}
addEventListener('touchstart',e=>{pullFrom=!pulling&&e.touches.length===1&&scrollY<=0&&(mode==='news'||mode==='article'&&ready)&&!e.target.closest('header')?[e.touches[0].clientX,e.touches[0].clientY]:null},{passive:true});
addEventListener('touchmove',e=>{if(!pullFrom)return;const y=e.touches[0].clientY-pullFrom[1],x=Math.abs(e.touches[0].clientX-pullFrom[0]);if(P.hidden&&(y<0||x>y)){if(x>10||y<-10)pullFrom=null;return}
 if(y<10)return;if(e.cancelable)e.preventDefault();const h=Math.min(90,(y-10)*.5);P.hidden=false;P.style.height=h+'px';P.classList.toggle('ready',h>=far);spin.style.transform='rotate('+h*4+'deg)'},{passive:false});
const drop=()=>{if(!pullFrom||P.hidden){pullFrom=null;return}pullFrom=null;const ok=parseFloat(P.style.height)>=far;P.classList.remove('ready');if(ok)refresh();else refreshed()};
addEventListener('touchend',drop);addEventListener('touchcancel',()=>{if(pullFrom){pullFrom=null;refreshed()}});
// The phone app tells the page about its own updates.
function appUpdate(u){upd=u;const work=u.state==='getting'||u.state==='installing',say=u.state==='getting'?W('Downloading {}',u.pct?u.pct+'%':'…'):u.state==='installing'?W('Installing. The app will close for a moment.'):u.state==='failed'?W(u.why):'';
 $('upd').hidden=!u.next;$('updmsg').textContent=say||W('Version {} is ready.',u.next);$('updgo').hidden=work;
 $('ver').textContent=W('Version {}',u.now);$('verstate').textContent=say||(u.state==='checking'?W('Checking…'):u.next?W('Version {} is ready.',u.next):u.checked?W('You have the latest version.'):'');
 $('vergo').textContent=W(u.next?'Update':'Check now');$('vergo').hidden=work;$('vergo').disabled=u.state==='checking';$('vergo').onclick=()=>location.href='walesai://update/'+(u.next?'now':'check');offerUpdate()}
$('updgo').onclick=()=>location.href='walesai://update/now';
// Facebook keeps links to itself until a box in its settings is ticked. Asked once; the steps stay in the settings.
const DIALOGS=['welcome','newver','fbask','fbsteps'];
function facebookAsk(){if(mode==='news'&&!DIALOGS.some(n=>$(n).open))$('fbask').showModal()}
function facebookSteps(){$('fbol').replaceChildren(...['Tap **Open Facebook settings** below','Scroll down and tap **Media**','Go to the bottom and tick this box:'].map(s=>{const l=el('li');l.append(inline(el('span'),W(s)));return l}));if(!$('fbsteps').open)$('fbsteps').showModal()}
$('fbask').onclose=()=>location.href='walesai://facebook/asked';$('fano').onclick=()=>$('fbask').close();$('fayes').onclick=()=>{$('fbask').close();facebookSteps()};
$('fsno').onclick=()=>$('fbsteps').close();$('fsgo').onclick=()=>location.href='walesai://facebook/open';$('fbhow').onclick=()=>location.href='walesai://facebook/how';
// Says so once for each new version, on the news page. After that the bar at the top stays until the update is done.
let told='';function offerUpdate(){const d=$('newver'),v=upd&&upd.next;if(d.open&&(!v||upd.state&&upd.state!=='checking'))d.close();if(!v||upd.state||mode!=='news'||DIALOGS.some(n=>$(n).open)||told===v||set.get('later','')===v)return;told=v;
 $('nvmsg').textContent=W('Version {} is ready. It takes a few seconds, and your settings are kept.',v);d.showModal()}
$('newver').onclose=()=>{if(upd&&upd.next)set.put('later',upd.next)};$('nvno').onclick=()=>$('newver').close();$('nvyes').onclick=()=>{$('newver').close();location.href='walesai://update/now'};
words2();
{const h=location.hash;if(h)history.replaceState(null,'',location.pathname);if(h==='#settings')$('gear').onclick()}
$('list').replaceChildren(hold(4,true));load(true).then(()=>load());setInterval(()=>document.hidden||load(),60000);addEventListener('visibilitychange',()=>document.hidden||load());
