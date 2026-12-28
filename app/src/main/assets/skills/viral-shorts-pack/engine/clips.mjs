#!/usr/bin/env node
// archive.org ki public domain purani footage.
//   node clips.mjs search "india railway"
//   node clips.mjs get IDENTIFIER 62 6 clips/train.mp4      (62s se 6 second)
import fs from 'node:fs';import path from 'node:path';import{spawnSync}from'node:child_process';
const[cmd,...a]=process.argv.slice(2),J=async u=>{const r=await fetch(u,{headers:{'user-agent':'AILearningShortsSkill/1.1 (https://theailearning.in)'}});if(!r.ok)throw Error('archive.org: '+r.status);return r.json()};
const pd=l=>/publicdomain/i.test(l||'');
if(cmd==='search'&&a[0]){const u='https://archive.org/advancedsearch.php?'+new URLSearchParams([['q',`mediatype:movies AND licenseurl:*publicdomain* AND year:[1890 TO 1970] AND (${a[0]})`],['fl[]','identifier'],['fl[]','title'],['fl[]','licenseurl'],['fl[]','year'],['rows','12'],['output','json']]);const d=(await J(u)).response.docs.filter(x=>pd(x.licenseurl));if(!d.length)console.log('Kuch nahi mila. English me 1-2 words se search karo.');d.forEach(x=>console.log(`${x.identifier}  |  ${x.title}  ${x.year||''}\n   pehle dekho, sahi video aur license hai ya nahi: https://archive.org/details/${x.identifier}`))}
else if(cmd==='get'&&a.length===4){const[id,ss,t,out]=a;if(!/^[\w.-]+$/.test(id)||!(+ss>=0)||!(+t>0&&+t<=15)){console.error('❌ Identifier sahi likho, aur length 15 second tak rakho');process.exit(1)}const m=await J('https://archive.org/metadata/'+id);if(!pd(m.metadata?.licenseurl)){console.error('❌ Is video par public domain license nahi likha, isliye nahi liya.');process.exit(1)}
 const f=m.files.filter(x=>/\.mp4$/i.test(x.name)).sort((x,y)=>x.size-y.size)[0];if(!f){console.error('❌ MP4 nahi mila');process.exit(1)}const{default:ff}=await import('ffmpeg-static').catch(()=>({}));fs.mkdirSync(path.dirname(path.resolve(out)),{recursive:true});
 const r=spawnSync(ff&&fs.existsSync(ff)?ff:'ffmpeg',['-y','-loglevel','error','-ss',ss,'-i',`https://archive.org/download/${id}/${f.name.split('/').map(encodeURIComponent).join('/')}`,'-t',t,'-an','-c:v','libx264','-crf','18','-pix_fmt','yuv420p',out],{stdio:'inherit'});if(r.status){console.error('❌ Clip nahi bana');process.exit(1)}
 fs.appendFileSync(path.join(path.dirname(out),'CREDITS.txt'),`${path.basename(out)} | "${m.metadata.title}" | Internet Archive, public domain | https://archive.org/details/${id}\n`);console.log('✅ '+out)}
else{console.error('node clips.mjs search "india railway"\nnode clips.mjs get IDENTIFIER start_second kitne_second clips/naam.mp4');process.exit(1)}
