// Kisi bhi awaaz (apni recording, ElevenLabs, Gemini) ki timing uske pauses se nikalta hai. Kuch install nahi karna.
import{spawnSync}from'node:child_process';import{split}from'./timing.mjs';
const wt=w=>1.2+[...w.replace(/[\u093e-\u094d\u0900-\u0903]/g,'')].length*.55+(w.match(/\d/g)||[]).length*1.25;
export function fromPauses(ff,voice,dur,spec){
  const W=spec.scenes.flatMap(s=>split(s.say));if(!W.length)return null;
  const raw=spawnSync(ff,['-v','error','-i',voice,'-ac','1','-ar','8000','-f','s16le','-'],{maxBuffer:1<<28}).stdout;const a=new Int16Array(raw.buffer,raw.byteOffset,raw.length>>1),H=80,n=Math.floor(a.length/H),e=new Float32Array(n);
  for(let i=0;i<n;i++){let s=0;for(let j=0;j<H;j++)s+=a[i*H+j]**2;e[i]=Math.sqrt(s/H)}
  const so=[...e].sort((x,y)=>x-y),lo=so[Math.floor(n*.05)],hi=so[Math.floor(n*.9)],th=lo+(hi-lo)*.09;
  const P=[];let st=-1;for(let i=0;i<=n;i++){const q=i<n&&e[i]<th;if(q&&st<0)st=i;if(!q&&st>=0){if(i-st>=9)P.push([st/100,i/100]);st=-1}}
  let t0=0,t1=dur;if(P[0]?.[0]<.05)t0=P.shift()[1];if(P.length&&P.at(-1)[1]>n/100-.06)t1=P.pop()[0];
  // vaakya ke tukde: viram chinh par todo
  const C=[];let c=[];W.forEach((w,i)=>{c.push(w);if(/[।.?!,;:…]["'”’]?$/.test(w)||i===W.length-1){C.push({w:c,x:c.reduce((s,z)=>s+wt(z),0),big:/[।.?!…]["'”’]?$/.test(w)});c=[]}});
  const tot=C.reduce((s,z)=>s+z.x,0),speech=(i,j)=>{let s=j-i;for(const p of P)if(p[0]>=i-1e-6&&p[1]<=j+1e-6)s-=p[1]-p[0];return s},rate=speech(t0,t1)/tot;
  // har boundary ko ek pause do (DP), ya bina pause ke chhodo
  const m=C.length-1,cand=P.map(p=>({a:p[0],b:p[1],d:p[1]-p[0]}));let best=[{k:-1,t:t0,cost:0,path:[]}];
  for(let i=0;i<=m;i++){const nx=new Map;for(const s of best){const want=C[i].x*rate;const put=(k,end,start,extra)=>{const got=speech(s.t,end);if(got<=0)return;const r=Math.log(got/want),cost=s.cost+r*r*Math.min(3,want)*2+extra,key=k+'|'+start.toFixed(2),o=nx.get(key);if(!o||o.cost>cost)nx.set(key,{k,t:start,cost,path:[...s.path,[s.t,end]]})};
      if(i===m){put(cand.length,t1,t1,0);continue}for(let k=s.k+1;k<cand.length;k++)put(k,cand[k].a,cand[k].b,-Math.min(cand[k].d,.8)*(C[i].big?1.1:.6));if(!C[i].big){const e2=Math.min(t1-.05,s.t+want);put(s.k,e2,e2,.35)}else{const e2=Math.min(t1-.05,s.t+want);put(s.k,e2,e2,.9)}}
    best=[...nx.values()].sort((x,y)=>x.cost-y.cost).slice(0,60);if(!best.length)return null}
  const out=[];best[0].path.forEach(([s,e3],i)=>{const inn=P.filter(p=>p[0]>s+.02&&p[1]<e3-.02),sp=speech(s,e3);let acc=0;const at=f=>{let r=f*sp,t=s;for(const p of inn){if(t+r<=p[0]+1e-6)return t+r;r-=p[0]-t;t=p[1]}return t+r};for(const w of C[i].w){const b=at(acc/C[i].x);acc+=wt(w);out.push({w,s:+b.toFixed(3),e:+Math.max(b+.05,at(acc/C[i].x)-.02).toFixed(3)})}});return out}
