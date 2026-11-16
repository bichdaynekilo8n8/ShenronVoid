/* Offline FK bake and asset audit. Node/JDK toolchain only; no runtime IK or generated texture. */
const fs=require('fs'),assert=require('assert'),crypto=require('crypto');
const file='src/main/resources/assets/shenronvoid/animations/entity/shenron_phase1.animation.json';
const geoFile='src/main/resources/assets/shenronvoid/geo/entity/shenron_phase1.geo.json';
const doc=JSON.parse(fs.readFileSync(file,'utf8')),geo=JSON.parse(fs.readFileSync(geoFile,'utf8'))['minecraft:geometry'][0];
const original=doc.animations['animation.shenron.phase4_invocation']||doc.animations['animation.shenron.awaken'];
const smooth=x=>{x=Math.max(0,Math.min(1,x));return x*x*x*(x*(6*x-15)+10);};
const targets=[0,40,80,120,160,164,172,188,200],sources=[0,68,88,119,144,154,154,167,200];
function source(t){for(let i=1;i<targets.length;i++)if(t<=targets[i])return sources[i-1]+(sources[i]-sources[i-1])*smooth((t-targets[i-1])/(targets[i]-targets[i-1]));return 200;}
function sample(channel,t,fallback=[0,0,0]){if(!channel)return fallback.slice();if(Array.isArray(channel))return channel.slice();
 let keys=Object.entries(channel).map(([k,v])=>[Number(k),v]).sort((a,b)=>a[0]-b[0]);if(t<=keys[0][0])return keys[0][1].vector.slice();
 for(let i=1;i<keys.length;i++)if(t<=keys[i][0]){let a=keys[i-1][1],b=keys[i][1],x=(t-keys[i-1][0])/(keys[i][0]-keys[i-1][0]);if(b.easing==='easeinoutsine')x=(1-Math.cos(Math.PI*x))/2;return a.vector.map((v,j)=>v+(b.vector[j]-v)*x);}
 return keys.at(-1)[1].vector.slice();}
const I=()=>[[1,0,0],[0,1,0],[0,0,1]],mul=(a,b)=>a.map(row=>b[0].map((_,j)=>row.reduce((n,x,k)=>n+x*b[k][j],0))),mv=(m,v)=>m.map(r=>r.reduce((s,x,j)=>s+x*v[j],0)),tr=m=>m[0].map((_,i)=>m.map(r=>r[i]));
const add=(a,b)=>a.map((x,i)=>x+b[i]),sub=(a,b)=>a.map((x,i)=>x-b[i]),mag=v=>Math.hypot(...v);
function rot(v){let [x,y,z]=v.map((a,i)=>a*Math.PI/180*(i===2?1:-1));let cx=Math.cos(x),sx=Math.sin(x),cy=Math.cos(y),sy=Math.sin(y),cz=Math.cos(z),sz=Math.sin(z);
 return mul(mul([[cz,-sz,0],[sz,cz,0],[0,0,1]],[[cy,0,sy],[0,1,0],[-sy,0,cy]]),[[1,0,0],[0,cx,-sx],[0,sx,cx]]);}
function euler(m){let y=Math.asin(Math.max(-1,Math.min(1,-m[2][0]))),x=Math.atan2(m[2][1],m[2][2]),z=Math.atan2(m[1][0],m[0][0]);return [-x*180/Math.PI,-y*180/Math.PI,z*180/Math.PI];}
const byName=new Map(geo.bones.map(b=>[b.name,b])),pv=b=>b.pivot.map((x,i)=>i===0?-x:x);
function fk(pose){const out={};function bone(name){if(out[name])return out[name];let b=byName.get(name),par=b.parent?bone(b.parent):{r:I(),p:[0,0,0]},p=pv(b),local=pose[name]||{},R=mul(par.r,rot(local.rotation||b.rotation||[0,0,0]));
 let shift=(local.position||[0,0,0]).map((x,i)=>i===0?-x:x);
 let origin=add(par.p,mv(par.r,add(p,shift)));return out[name]={r:R,p:sub(origin,mv(R,p))};}for(let b of geo.bones)bone(b.name);return out;}
function poseAt(clip,t){return Object.fromEntries(Object.entries(clip.bones).map(([n,b])=>[n,Object.fromEntries(Object.entries(b).map(([c,v])=>[c,sample(v,t,c==='scale'?[1,1,1]:[0,0,0])]))]));}
function point(state,p){return add(state.p,mv(state.r,p));}
const rest=fk(poseAt(original,0)),feet=['right','left'];
function corrected(t){let p=poseAt(original,source(t)/20);p.root.position=t>=120?[0,0,0]:p.root.position;
 if(t>=40&&t<=80){let w=smooth((t-40)/8)*(1-smooth((t-72)/8));p.body.rotation[0]+=.25*Math.sin(t*.55)*w;p.head.rotation[2]+=.2*Math.sin(t*.43)*w;}
 for(let side of feet){if(t>=120){for(let [n,x] of [['leg',0],['knee',4],['lower_leg',-.22],['ankle',-1.28]])p[side+'_'+n].rotation[0]=x;continue;}
 let f=fk(p),hip=side+'_hip',leg=side+'_leg',knee=side+'_knee',lower=side+'_lower_leg',ankle=side+'_ankle',foot=side+'_foot';
 let parent=f.pelvis,origin=point(f[hip],pv(byName.get(hip))),target=point(rest[ankle],pv(byName.get(ankle))),v=mv(tr(parent.r),sub(target,origin));
 let d=mag(v);assert(d<=11.001,'unreachable ankle '+t);let roll=Math.atan2(v[0],-v[1]),v2=mv(tr(rot([0,0,roll*180/Math.PI])),v);
 let q=Math.acos(Math.max(-1,Math.min(1,(d*d-61)/60))),pitch=Math.atan2(v2[2],-v2[1])-Math.atan2(5*Math.sin(q),6+5*Math.cos(q));
 let combined=rot([pitch*180/Math.PI,0,roll*180/Math.PI]);p[leg].rotation=euler(mul(tr(rot(p[hip].rotation)),combined));
 p[knee].rotation[0]=q*180/Math.PI-p[lower].rotation[0];assert(p[knee].rotation[0]<=105 && Math.abs(p[leg].rotation[0])<=55,'joint constraint '+t);
 f=fk(p);let beforeAnkle=mul(f[lower].r,I());p[ankle].rotation=euler(mul(mul(tr(beforeAnkle),rest[foot].r),tr(rot(p[foot].rotation))));
 }
 for(let b of Object.values(p))b.scale=[1,1,1];return p;
}
function bake(){let clip=JSON.parse(JSON.stringify(original));
 // Keep source time (and every untouched source axis). The controller retimes P2 only.
 let channels=['root','body','head',...feet.flatMap(s=>['leg','knee','ankle'].map(n=>s+'_'+n))];
 for(let n of channels){let kind=n==='root'?'position':'rotation',keys={};
  let ts=[...new Set([...Array.from({length:101},(_,i)=>i*2),119,119.9,120,164,172,194,199,200])].sort((a,b)=>a-b);
  for(let t of ts){let seconds=source(t)/20,key=seconds.toFixed(8);keys[key]={vector:corrected(t)[n][kind].map(v=>Number(v.toFixed(7))),easing:'linear'};}
  clip.bones[n][kind]=keys;
 }
 for(let side of feet)clip.bones[side+'_lower_leg'].rotation=Object.fromEntries(Object.keys(clip.bones[side+'_ankle'].rotation).map(key=>[key,{vector:corrected(inverseSource(Number(key)*20))[side+'_lower_leg'].rotation,easing:'linear'}]));
 for(let n of Object.keys(clip.bones)){
  clip.bones[n].scale=[1,1,1];
  // GeckoLib 4.8.4 preserves JSON iteration order. Avoid JS's integer-index key promotion.
  for(let [kind,channel] of Object.entries(clip.bones[n]))if(!Array.isArray(channel))
   clip.bones[n][kind]=Object.fromEntries(Object.entries(channel).sort((a,b)=>Number(a[0])-Number(b[0])).map(([k,v])=>[Number(k).toFixed(8),v]));
 }
 return clip;
}
function inverseSource(s){let a=0,b=200;for(let i=0;i<50;i++){let m=(a+b)/2;if(source(m)<s)a=m;else b=m;}return (a+b)/2;}
if(process.argv.includes('--bake')){
 const clip=bake();let text=fs.readFileSync(file,'utf8'),needle='"animation.shenron.awaken"',start=text.indexOf(needle),open=text.indexOf('{',start),depth=0,end;
 for(let i=open;i<text.length;i++){if(text[i]==='{')depth++;if(text[i]==='}'&&--depth===0){end=i+1;break;}}
 const indent='    ',format=c=>JSON.stringify(c,null,2).split('\n').join('\n'+indent);
 text=text.slice(0,open)+format(clip)+text.slice(end);
 if(!doc.animations['animation.shenron.phase4_invocation']){let pos=text.indexOf(needle),begin=text.indexOf('{',pos),d=0,finish;for(let i=begin;i<text.length;i++){if(text[i]==='{')d++;if(text[i]==='}'&&--d===0){finish=i+1;break;}}text=text.slice(0,finish)+',\n    "animation.shenron.phase4_invocation": '+format(original)+text.slice(finish);}
 fs.writeFileSync(file,text);console.log('Baked P2 source-time corrections; invocation retained.');
}
const current=JSON.parse(fs.readFileSync(file,'utf8')).animations,clip=current['animation.shenron.awaken'];
assert.equal(clip.animation_length,10);assert.equal(clip.loop,false);assert.deepStrictEqual(current['animation.shenron.phase4_invocation'],original);
const hash=x=>crypto.createHash('sha256').update(JSON.stringify(x)).digest('hex');
assert.equal(hash(current['animation.shenron.phase4_invocation']),'b8964c13d4633b438c4aa681377e6c3e8d7743f6473e09375ed4d5952afbfb5c','Phase 4 original source changed');
assert.equal(hash(Object.fromEntries(Object.entries(current).filter(([k])=>!['animation.shenron.awaken','animation.shenron.phase4_invocation','animation.shenron.phase3_awaken','animation.shenron.phase4_summon'].includes(k)))),
 '669e1982d3966a1361d5991d60ee211b5e4efd8a6b5834f560fdba2cc678fac4','an unrelated animation changed');
for(let [name,b] of Object.entries(clip.bones)){assert(byName.has(name),'missing bone '+name);for(let c of Object.values(b)){if(Array.isArray(c))continue;let last=-1;for(let [t,k] of Object.entries(c)){assert(Number(t)>=last,'GeckoLib keyframe order '+name);last=Number(t);assert(Number(t)>=0 && Number(t)<=10);assert(k.vector.every(Number.isFinite));assert(['linear','easeinoutsine'].includes(k.easing));}}}
let maxSlip=0,maxSink=0;
for(let t=0;t<120;t+=.25){let p=poseAt(clip,source(t)/20),f=fk(p);for(let side of feet){let b=byName.get(side+'_foot'),cube=b.cubes[0];for(let x of [cube.origin[0],cube.origin[0]+cube.size[0]])for(let z of [cube.origin[2],cube.origin[2]+cube.size[2]]){let v=[-x,cube.origin[1],z],a=point(f[side+'_foot'],v),b=point(rest[side+'_foot'],v);maxSlip=Math.max(maxSlip,Math.hypot(a[0]-b[0],a[2]-b[2])*1.2/16);maxSink=Math.max(maxSink,(b[1]-a[1])*1.2/16);}}}
assert(maxSlip<=.02,'foot slip '+maxSlip);assert(maxSink<=.015,'extra sole penetration '+maxSink);
for(let t=120;t<=200;t+=.5)assert(sample(clip.bones.root.position,source(t)/20).every(x=>Math.abs(x)<1e-5),'double root lift');
for(let type of ['cracked','shield'])for(let i=0;i<24;i++)for(let suffix of ['','_glowmask']){let p=`src/main/resources/assets/shenronvoid/textures/entity/shenron_void_${type}_${String(i).padStart(2,'0')}${suffix}.png`;let png=fs.readFileSync(p);assert.equal(png.readUInt32BE(16),128);assert.equal(png.readUInt32BE(20),128);}
console.log(JSON.stringify({bones:Object.keys(clip.bones).length,duration:10,phase4Hash:crypto.createHash('sha256').update(JSON.stringify(original)).digest('hex'),maxSlipBlocks:maxSlip,maxExtraSinkBlocks:maxSink,atlases:96},null,2));
