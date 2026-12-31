// Runs before anything is drawn, so a dark page never flashes white.
const set={get:(k,d)=>{try{return localStorage.getItem(k)??d}catch{return d}},put:(k,v)=>{try{localStorage.setItem(k,v)}catch{}}};
function paint(){const t=set.get('theme','phone');if(t!=='phone')document.documentElement.dataset.theme=t;else delete document.documentElement.dataset.theme}
paint();
