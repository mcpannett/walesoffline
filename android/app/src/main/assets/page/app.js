const $=i=>document.getElementById(i),el=(t,s,c)=>{const e=document.createElement(t);if(s)e.textContent=s;if(c)e.className=c;return e};
let data=null,cur='Headlines',lastText='',newsY=0,artY=0,mode='news',art=null;
// Settings stay on this phone.
const set={get:(k,d)=>{try{return localStorage.getItem(k)??d}catch{return d}},put:(k,v)=>{try{localStorage.setItem(k,v)}catch{}}};
function paint(){const t=set.get('theme','phone');if(t!=='phone')document.documentElement.dataset.theme=t;else delete document.documentElement.dataset.theme}
paint();
// Everything is added as plain text, so nothing in a headline or a story can run as code.
function inline(e,s){s.split(/\*\*(.+?)\*\*/).forEach((p,i)=>p&&e.append(i%2?el('b',p):p));return e}
function show(md){const o=$('out');o.replaceChildren();let ul=null;for(const l of md.split('\n')){const s=l.trim();let m;if(!s)continue;
 if(m=s.match(/^[-*•]\s+(.*)/)){if(!ul){ul=el('ul');o.append(ul)}ul.append(inline(el('li'),m[1]));continue}
 ul=null;if(m=s.match(/^#\s+(.*)/))o.append(inline(el('h1'),m[1]));else if(m=s.match(/^#{2,}\s+(.*)/))o.append(inline(el('h3'),m[1]));else o.append(inline(el('p'),s))}}
const hold=(n,big)=>{const f=document.createDocumentFragment();if(big)f.append(el('div','','ph big'));for(let i=0;i<n;i++)f.append(el('div','','ph l'),el('div','','ph l s'));return f};
function view(v){if(mode==='news')newsY=scrollY;if(mode==='article')artY=scrollY;mode=v;for(const n of ['news','article','facts','settings'])$(n).hidden=n!==v;
 $('nav').hidden=v!=='news';$('back').hidden=v==='news';$('gear').hidden=v==='settings'||v==='facts'||(v==='article'&&!ready);if(v==='article')choices();scrollTo(0,v==='news'?newsY:v==='article'?artY:0)}
// The phone app calls these two: one while the story loads, one with the clean article read from the page the reader opened.
// The list already knows the headline and photo, so those show at once.
let early=null;const photoId=u=>(u.match(/article(\d+)\.ece/)||[])[1]||u.split('?')[0];
function openArticle(u){art=null;artY=0;early=null;const x=u&&data&&Object.values(data.sections).flat().find(x=>x.link.split(/[?#]/)[0]===u.split(/[?#]/)[0]);
 if(x){const f=el('figure'),i=pic(x);if(i){i.loading='eager';f.append(i);early={id:photoId(x.img),i}}$('story').replaceChildren(el('h1',x.title),x.summary?el('p',x.summary,'intro'):'',i?f:'',hold(4))}else $('story').replaceChildren(hold(1,true),hold(4));ready=false;$('short').hidden=true;$('amsg').textContent='Opening story…';view('article');artY=0;scrollTo(0,0)}
function showArticle(o){if(mode!=='article'&&!(mode==='news'&&o.force))return;if(mode!=='article')view('article');art=o;$('amsg').textContent='';const s=$('story');s.replaceChildren(el('h1',o.title));
 if(o.intro&&!o.blocks.some(b=>b.s===o.intro))s.append(el('p',o.intro,'intro'));
 const d=new Date(o.date),t=[o.by&&'By '+o.by,isNaN(d)?'':d.toLocaleString('en-GB',{day:'numeric',month:'short',year:'numeric',hour:'2-digit',minute:'2-digit'})].filter(Boolean).join(' · ');if(t)s.append(el('p',t,'by'));
 let ul=null;for(const b of o.blocks){if(b.t==='li'){if(!ul){ul=el('ul');s.append(ul)}ul.append(el('li',b.s));continue}ul=null;
  if(b.t==='img'){if(!/^https:/.test(b.s))continue;const f=el('figure'),same=early&&early.i.complete&&early.i.naturalWidth>=600&&early.id===photoId(b.s),i=same?early.i:el('img');if(!same){i.referrerPolicy='no-referrer';i.loading=s.querySelector('figure')?'lazy':'eager';i.src=b.s}i.alt=b.cap||'';i.onerror=()=>f.remove();f.append(i);if(b.cap)f.append(el('figcaption',b.cap));s.append(f)}
  else s.append(el(b.t==='h'?'h2':b.t==='q'?'blockquote':'p',b.s))}
 ready=true;choices();scrollTo(0,0)}
const words=()=>[art.title,art.date&&'Published '+art.date,art.intro,...art.blocks.filter(b=>b.t!=='img').map(b=>b.s)].filter(Boolean).join('\n');
// The phone's own AI writes the facts. The phone app says what it can do through phoneAI().
let ready=false,from='news',phone={state:'checking',on:false};
const factsOn=()=>phone.on&&phone.state!=='no'&&phone.state!=='checking';
function choices(){if(ready&&mode==='article')$('gear').hidden=false;$('short').hidden=!ready||!factsOn()}
function phoneAI(p){phone=p;choices();if(mode==='settings')settings()}
function phoneFacts(r){if(mode!=='facts')return;if(r.error){$('out').replaceChildren();$('msg').textContent=r.error;$('retry').hidden=false;return}
 show((art&&art.title?'# '+art.title+'\n':'')+r.text);$('msg').textContent='';$('out').append(el('p',"Written by your phone's AI. It can get details wrong.",'note'))}
$('shortgo').onclick=()=>{if(art)tidy(words())};
function settings(){const r=(on,t,f)=>{const b=el('button',t);b.type='button';b.setAttribute('role','radio');b.setAttribute('aria-checked',on);b.onclick=f;return b};
 $('theme').replaceChildren(...[['phone','Phone'],['light','Light'],['dark','Dark']].map(([k,n])=>r(set.get('theme','phone')===k,n,()=>{set.put('theme',k);paint();settings();location.href='walesai://theme/'+k})));
 $('factson').checked=factsOn();$('factson').disabled=phone.state==='no'||phone.state==='checking';
 $('aistate').textContent={checking:'Checking what this phone can do…',no:"This phone doesn't have the built-in AI this needs.",getting:'Getting ready'+(phone.pct?' '+phone.pct+'%':'')+'. You can carry on reading.'}[phone.state]||"Uses your phone's own AI. Free, no login, and stories stay on your phone."}
$('factson').onchange=e=>{const on=e.target.checked;phone.on=on;location.href='walesai://facts/'+(on?'on':'off');settings()};
$('gear').onclick=()=>{from=mode;settings();view('settings')};
function tidy(text){lastText=text;if(location.hash!=='#facts')history.pushState(null,'','#facts');view('facts');
 $('msg').textContent='Your phone is reading the story…';$('retry').hidden=true;$('out').replaceChildren(hold(4));location.href='walesai://facts/ask'}
$('retry').onclick=()=>tidy(lastText);$('back').onclick=()=>goBack();
// Also called by the phone app's Back button. Says whether there was anything to go back from.
function goBack(){if(mode==='news')return false;if(mode==='settings'){view(from);return true}history.replaceState(null,'',location.pathname);view(mode==='facts'&&art?'article':'news');return true}
addEventListener('popstate',()=>view(location.hash==='#facts'?'facts':art?'article':'news'));
const hm=t=>new Date(t*1000).toLocaleTimeString('en-GB',{hour:'2-digit',minute:'2-digit'}),when=t=>(new Date(t*1000).toDateString()===new Date().toDateString()?'':new Date(t*1000).toLocaleDateString('en-GB',{weekday:'short',day:'numeric',month:'short'})+', ')+hm(t);
function pic(x){if(!x.img)return'';const i=el('img');i.src=x.img;i.alt='';i.loading='lazy';i.referrerPolicy='no-referrer';i.onerror=()=>i.remove();return i}
function meta(x){const m=el('div','','meta');m.append(el('b',x.cat),when(x.time));return m}
function draw(){if(!data)return;const l=data.sections[cur]||[],bad=data.failed.includes(cur);
 $('status').textContent=bad?"Couldn't refresh this section."+(data.checked[cur]?' Last checked '+hm(data.checked[cur])+'.':''):l.length?'':data.checked[cur]?'No stories here yet.':'Getting the headlines…';
 $('list').replaceChildren(...l.map((x,i)=>{const a=el('a','',i?'row':'lead');a.href=x.link;a.target='_blank';a.rel='noopener noreferrer';
  if(i){const d=el('div');d.append(el('h2',x.title),meta(x));a.append(d,pic(x))}else a.append(pic(x),el('h1',x.title),x.summary?el('p',x.summary):'',meta(x));return a}));
 if(!l.length&&!data.checked[cur])$('list').replaceChildren(hold(4,true))}
function tabs(){$('nav').replaceChildren(...Object.keys(data.sections).map(n=>{const b=el('button',n);if(n===cur)b.setAttribute('aria-current','page');b.onclick=()=>{cur=n;tabs();draw();load();scrollTo(0,0);$('nav').querySelector('[aria-current]').scrollIntoView({inline:'center',block:'nearest'})};return b}))}
// The app answers /api/items itself: "quick" gives what it saved last time, otherwise it reads that section's feed if it is over 10 minutes old.
let seen='';async function load(quick,pulled){const n=cur;try{const t=await(await fetch('/api/items?s='+encodeURIComponent(n)+(quick?'&quick=1':pulled?'&pulled=1':''))).text();if(t===seen)return;const first=!data;seen=t;data=JSON.parse(t);if(first)tabs();draw()}
 catch{seen='';$('status').textContent="Couldn't get the headlines. Check your connection."}}
// Pull down at the top to refresh: the open section's headlines, or the story on screen.
let pullFrom=null,pulling=false;const P=$('pull'),spin=P.firstChild,far=70;
function refreshed(){pulling=false;P.classList.remove('go');P.style.height='';P.hidden=true;$('amsg').textContent=''}
function refresh(){pulling=true;P.hidden=false;P.style.height='56px';P.classList.add('go');spin.style.transform='';if(mode==='news'){const t=Date.now();load(false,true).then(()=>setTimeout(refreshed,Math.max(0,500-(Date.now()-t))))}else{$('amsg').textContent='Refreshing story…';location.href='walesai://story/reload'}}
addEventListener('touchstart',e=>{pullFrom=!pulling&&e.touches.length===1&&scrollY<=0&&(mode==='news'||mode==='article'&&ready)&&!e.target.closest('header')?[e.touches[0].clientX,e.touches[0].clientY]:null},{passive:true});
addEventListener('touchmove',e=>{if(!pullFrom)return;const y=e.touches[0].clientY-pullFrom[1],x=Math.abs(e.touches[0].clientX-pullFrom[0]);if(P.hidden&&(y<0||x>y)){if(x>10||y<-10)pullFrom=null;return}
 if(y<10)return;if(e.cancelable)e.preventDefault();const h=Math.min(90,(y-10)*.5);P.hidden=false;P.style.height=h+'px';P.classList.toggle('ready',h>=far);spin.style.transform='rotate('+h*4+'deg)'},{passive:false});
const drop=()=>{if(!pullFrom||P.hidden){pullFrom=null;return}pullFrom=null;const ok=parseFloat(P.style.height)>=far;P.classList.remove('ready');if(ok)refresh();else refreshed()};
addEventListener('touchend',drop);addEventListener('touchcancel',()=>{if(pullFrom){pullFrom=null;refreshed()}});
// The phone app tells the page about its own updates.
function appUpdate(u){const work=u.state==='getting'||u.state==='installing',say=u.state==='getting'?'Downloading'+(u.pct?' '+u.pct+'%':'…'):u.state==='installing'?'Installing. The app will close for a moment.':u.state==='failed'?u.why:'';
 $('upd').hidden=!u.next;$('updmsg').textContent=say||'Version '+u.next+' is ready.';$('updgo').hidden=work;
 $('ver').textContent='Version '+u.now;$('verstate').textContent=say||(u.state==='checking'?'Checking…':u.next?'Version '+u.next+' is ready.':u.checked?'You have the latest version.':'');
 $('vergo').textContent=u.next?'Update':'Check now';$('vergo').hidden=work;$('vergo').disabled=u.state==='checking';$('vergo').onclick=()=>location.href='walesai://update/'+(u.next?'now':'check')}
$('updgo').onclick=()=>location.href='walesai://update/now';
if(location.hash==='#facts')history.replaceState(null,'',location.pathname);
$('list').replaceChildren(hold(4,true));load(true).then(()=>load());setInterval(()=>document.hidden||load(),60000);addEventListener('visibilitychange',()=>document.hidden||load());
