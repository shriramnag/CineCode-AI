// Voice timing: har scene ki "say" line ko words ki timing se jodta hai.
export const norm=s=>String(s).toLowerCase().replace(/[\s।,.!?;:'"“”‘’()\-–—]/g,'');
export const split=s=>String(s||'').trim().split(/\s+/).filter(w=>norm(w));
const weight=w=>{const n=[...w.replace(/[\u093e-\u094d\u0900-\u0903]/g,'')].length;return 1.2+n*.55+(w.match(/\d/g)||[]).length*1.25+(/[।.?!]$/.test(w)?3:/[,;:]$/.test(w)?1.2:0)};
export function timing(spec,words,audioDur){
  const all=[];spec.scenes.forEach((s,i)=>{for(const w of split(s.say))all.push({w,scene:i})});
  const gap=spec.scenes.map(s=>split(s.say).length?0:(s.duration||2.5));
  if(words?.length&&all.length){ // asli timing (edge-tts ya whisper)
    const same=words.length===all.length;
    all.forEach((a,i)=>{const f=same?i:i*words.length/all.length,k=Math.min(words.length-1,Math.floor(f)),x=words[k];
      if(same){a.s=x.s;a.e=x.e}else{const g=f-k,n=words[Math.min(words.length-1,k+1)];a.s=x.s+g*((k+1<words.length?n.s:x.e)-x.s);a.e=a.s+.3}});
    if(!same)all.forEach((a,i)=>{if(all[i+1])a.e=Math.max(a.s+.05,all[i+1].s)});
  }else{ // andaza: length ke hisaab se
    const W=all.reduce((a,x)=>a+weight(x.w),0),D=audioDur?audioDur-.3:W*.108;let t=.12;
    for(const a of all){a.s=t;t+=D*weight(a.w)/(W||1);a.e=t-(/[।.?!]$/.test(a.w)?.25:.03)}
  }
  // bina voice wale scene apni jagah leke aage ki timing khiskate hain sirf jab audio nahi hai
  let shift=0;const scenes=[];
  spec.scenes.forEach((s,i)=>{const ws=all.filter(a=>a.scene===i);
    if(!audioDur&&!words?.length)ws.forEach(a=>{a.s+=shift;a.e+=shift});
    if(!ws.length){const p=scenes[i-1];const st=p?(p.words.length?p.words.at(-1).e+.15:p.start+p.dur):0;scenes.push({start:st,dur:gap[i],words:[]});if(!audioDur&&!words?.length)shift+=gap[i]}
    else scenes.push({start:Math.max(0,ws[0].s-.18),words:ws})});
  if(scenes[0])scenes[0].start=0;
  const last=scenes.at(-1),endWord=all.length?all.at(-1).e:0;
  const total=Math.max(audioDur||0,endWord,last.words.length?0:last.start+last.dur)+.9;
  scenes.forEach((s,i)=>s.dur=(scenes[i+1]?.start??total)-s.start);
  return{scenes,total};
}
export function when(at,scene,i,n){ // "at": shabd, second, ya khaali
  if(typeof at==='number')return at;
  if(at){const q=split(at).map(norm);for(let k=0;k<scene.words.length;k++)if(q.every((x,j)=>scene.words[k+j]&&norm(scene.words[k+j].w).startsWith(x)))return Math.max(0,scene.words[k].s-scene.start-.15);return null}
  return .25+i*Math.max(.25,(scene.dur*.72)/Math.max(1,n));
}
const io=k=>{k=Math.min(1,Math.max(0,k));return k<.5?4*k*k*k:1-(-2*k+2)**3/2};
export function camera(sc,S,t){const a=sc.from,b=sc.to||a,st=sc.moveAt!=null?when(sc.moveAt,S,0,1)??.2:.25,mv=sc.move||Math.min(2.6,S.dur*.65),k=io((t-st)/mv),L=(x,y)=>x+(y-x)*k,far=Math.hypot(b.lon-a.lon,b.lat-a.lat);
  const lg=L(Math.log(a.span),Math.log(b.span))+Math.sin(Math.PI*k)*Math.min(1.1,Math.log(1+far/(a.span+b.span)));return{lon:L(a.lon,b.lon),lat:L(a.lat,b.lat),span:Math.exp(lg)*(1-.05*Math.min(1,t/S.dur)),k}}
const mx=l=>(l+180)/360,my=l=>.5-Math.log(Math.tan(Math.PI/4+l*Math.PI/360))/(2*Math.PI);
export const zoomFor=span=>Math.min(13,Math.ceil(Math.log2(360/span*1080/256)-.35));
export function tilesFor(cam,z,W=1080,H=1920,CY=820){const n=2**z,w=cam.span/360,x0=mx(cam.lon)-w/2,y0=my(cam.lat)-CY/W*w,o=[];for(let x=Math.floor(x0*n);x<=Math.floor((x0+w)*n);x++)for(let y=Math.max(0,Math.floor(y0*n));y<=Math.min(n-1,Math.floor((y0+H/W*w)*n));y++)o.push({z,x,wx:((x%n)+n)%n,y,px:(x/n-x0)/w*W,py:(y/n-y0)/w*W,s:W/n/w});return o}
