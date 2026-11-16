/* Offline P3 authoring/FK audit. Transform math matches the P2 asset audit; no runtime IK. */
const fs=require('fs'),assert=require('assert'),crypto=require('crypto');
const file='src/main/resources/assets/shenronvoid/animations/entity/shenron_phase1.animation.json';
const doc=JSON.parse(fs.readFileSync(file,'utf8'));
const geo=JSON.parse(fs.readFileSync('src/main/resources/assets/shenronvoid/geo/entity/shenron_day19_phase2.geo.json','utf8'))['minecraft:geometry'][0];
const original=doc.animations['animation.shenron.phase3_awaken'],hover=doc.animations['animation.shenron.hover'];
const unaffectedHash='ba1af679cde66ba69b5320b8f8049960d2b8d34f935b73b38b377497612e0a79';
function sample(channel,t,fallback=[0,0,0]){if(!channel)return fallback.slice();if(Array.isArray(channel))return channel.slice();
 let keys=Object.entries(channel).map(([k,v])=>[Number(k),v]).sort((a,b)=>a[0]-b[0]);if(t<=keys[0][0])return keys[0][1].vector.slice();
 for(let i=1;i<keys.length;i++)if(t<=keys[i][0]){let a=keys[i-1][1],b=keys[i][1],x=(t-keys[i-1][0])/(keys[i][0]-keys[i-1][0]);if(b.easing==='easeinoutsine')x=(1-Math.cos(Math.PI*x))/2;else if(b.easing==='easeoutcubic')x=1-Math.pow(1-x,3);return a.vector.map((v,j)=>v+(b.vector[j]-v)*x);}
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
const nodes=[
 [0,0,[0,0,0,0],[0,0],0,[0,0],0,[8,8],[4,4]],
 [60,-2.95,[-2.5,-5.75,-14.5,-2.25],[4.6,22.4],6.7,[22,29],5.3,[24,18],[39,39]],
 [80,-2.60,[-2.3,-5.3,-13.3,-2.1],[3.6,17.4],12,[20,24],10,[20,18],[34,34]],
 [120,0,[-.6,-1.38,-3.48,-.54],[-1.2,-5.8],20,[14,14],16,[14,14],[6,8]],
 [180,0,[-.6,-1.38,-3.48,-1],[-2.4,-11.6],30,[17,17],24,[12,12],[8,10]],
 [200,0,[-.8,-1.84,-4.64,-1],[-2.5,-12.5],28,[14,14],22,[16,16],[8,10]],
 [260,0,[-1,-2.3,-5.8,-1.2],[-1,-4],16,[-32,-32],10,[48,48],[10,12]],
 [300,0,[-1.2,-2.76,-6.96,-1.4],[1,5],12,[-45,-45],8,[60,60],[12,14]],
 [332,0,[-1.3,-2.99,-7.54,-1.4],[1.4,7],10,[-48,-48],7,[64,64],[12,14]],
 [344,0,[-1.3,-2.99,-7.54,-1.4],[1.4,7],10,[-48,-48],7,[64,64],[12,14]],
 [360,0,[-1.3,-2.99,-7.54,-1.4],[1.4,7],10,[-48,-48],7,[64,64],[12,14]],
 [368,0,[-1.1,-2.53,-6.38,-1.2],[-4.4,-21.6],36.4,[17,17],28.6,[10,10],[10,12]],
 [384,0,[-.7,-1.61,-4.06,-.63],[-2.7,-13.3],25.2,[12,12],19.8,[12,12],[8,10]],
 [392,0,[-.3,-.69,-1.74,-.27],[-1.36,-6.64],12.9,[10,10],10.1,[11,11],[8,10]]
];
const H=x=>(1-Math.cos(Math.PI*Math.max(0,Math.min(1,x))))/2;
const base=Object.fromEntries(Object.keys(original.bones).map(n=>[n,{rotation:[0,0,0],position:[0,0,0],scale:[1,1,1]}]));
function authored(node){
 const [t,y,spine,head,shoulder,arm,armZ,elbow,knee]=node,p=structuredClone(base);
 p.root.position=[0,y,0];
 for(let [i,n] of ['pelvis','waist','body','chest'].entries())p[n].rotation[0]=spine[i];
 p.neck.rotation[0]=head[0];p.head.rotation[0]=head[1];
 for(let [i,side] of ['right','left'].entries()){
  let sign=i===0?-1:1,compression=t<=200?0:t<300?H((t-200)/100):t<=360?1:0;
  p[side+'_shoulder'].rotation=[-1,sign*(2+6*compression),sign*shoulder];
  p[side+'_arm'].rotation=[arm[i],sign*(2+10*compression),sign*armZ];
  p[side+'_elbow'].rotation=[elbow[i],0,0];
  p[side+'_forearm'].rotation=[-.055*elbow[i],0,sign];
  p[side+'_wrist'].rotation=[-.14*elbow[i],0,2*sign];
  p[side+'_hand'].rotation=[0,0,2*sign];
  p[side+'_hip'].rotation=[0,0,sign*2];
  let leg=t<120?18*H(t/60)*(1-H((t-60)/60)):i*2+3*H((t-120)/180)*(1-H((t-360)/24));
  p[side+'_leg'].rotation=[leg,0,sign*3];p[side+'_knee'].rotation=[knee[i],0,0];
  p[side+'_lower_leg'].rotation=[-.055*knee[i],0,0];p[side+'_ankle'].rotation=[-.32*knee[i],0,0];
 }
 return p;
}
const anchors=nodes.map(n=>[n[0],authored(n)]);
// The movement controller is STOP throughout this cinematic; its next stationary hover starts at 0.
// Both the clip and test read the actual hover asset, rather than hard-coding example endpoint angles.
const hover0=poseAt(hover,0);anchors.push([400,hover0]);
function target(t){
 let i=anchors.findIndex(([tick])=>tick>=t);if(i===0)return structuredClone(anchors[0][1]);if(i<0)i=anchors.length-1;
 const [a,pa]=anchors[i-1],[b,pb]=anchors[i];let x=(t-a)/(b-a);x=a===360?1-Math.pow(1-x,3):H(x);
 const p=structuredClone(base);
 for(let n of Object.keys(p))for(let kind of ['rotation','position']){
  let av=pa[n]?.[kind]||[0,0,0],bv=pb[n]?.[kind]||[0,0,0];p[n][kind]=av.map((v,j)=>v+(bv[j]-v)*x);
 }
 // The release after 120 comes only from the existing server movement.
 if(t>=120)p.root.position=[0,0,0];return p;
}
const feet=['right','left'],rest=fk(base);
function corrected(t){
 let p=target(t);if(t>=120){
  if(t<128){let contact=corrected(119.999),air=target(128),u=H((t-120)/8);
   for(let side of feet)for(let part of ['leg','knee','ankle'])p[side+'_'+part].rotation=contact[side+'_'+part].rotation.map((v,i)=>v+(air[side+'_'+part].rotation[i]-v)*u);
  }return p;
 }
 for(let side of feet){
  let f=fk(p),hip=side+'_hip',leg=side+'_leg',knee=side+'_knee',lower=side+'_lower_leg',ankle=side+'_ankle',foot=side+'_foot';
  let parent=f.pelvis,origin=point(f[hip],pv(byName.get(hip))),goal=point(rest[ankle],pv(byName.get(ankle))),v=mv(tr(parent.r),sub(goal,origin));
  let d=mag(v);assert(d<=11.001,'unreachable ankle '+t);
  let roll=Math.atan2(v[0],-v[1]),v2=mv(tr(rot([0,0,roll*180/Math.PI])),v);
  let q=Math.acos(Math.max(-1,Math.min(1,(d*d-61)/60))),pitch=Math.atan2(v2[2],-v2[1])-Math.atan2(5*Math.sin(q),6+5*Math.cos(q));
  p[leg].rotation=euler(mul(tr(rot(p[hip].rotation)),rot([pitch*180/Math.PI,0,roll*180/Math.PI])));
  p[knee].rotation[0]=q*180/Math.PI-p[lower].rotation[0];
  assert(p[knee].rotation[0]<=95&&Math.abs(p[leg].rotation[0])<=45,'joint limit '+t);
  f=fk(p);p[ankle].rotation=euler(mul(mul(tr(f[lower].r),rest[foot].r),tr(rot(p[foot].rotation))));
 }return p;
}
if(process.argv.includes('--bake')){
 let clip={loop:false,animation_length:20,bones:structuredClone(base)};
 let dense=[...new Set([...Array.from({length:65},(_,i)=>i*2),119,119.9,120,...nodes.map(n=>n[0]),400])].sort((a,b)=>a-b);
 for(let n of Object.keys(clip.bones)){
  for(let kind of ['rotation','position']){
   let correctedChannel=kind==='rotation'&&/_(leg|knee|ankle)$/.test(n);
   let ticks=correctedChannel?dense:[...nodes.map(n=>n[0]),400];
   let values=ticks.map(t=>corrected(t)[n][kind].map(v=>+v.toFixed(7)));
   clip.bones[n][kind]=values.every(v=>JSON.stringify(v)===JSON.stringify(values[0]))?values[0]:Object.fromEntries(ticks.map((t,i)=>[(t/20).toFixed(8),{vector:values[i],easing:correctedChannel?'linear':t===368?'easeoutcubic':'easeinoutsine'}]));
  }
  clip.bones[n].scale=[1,1,1];
 }
 // Replace only this key, leaving all other clips byte-for-byte intact.
 let text=fs.readFileSync(file,'utf8'),open=text.indexOf('{',text.indexOf('"animation.shenron.phase3_awaken"')),depth=0,end;
 for(let i=open;i<text.length;i++){if(text[i]==='{')depth++;if(text[i]==='}'&&--depth===0){end=i+1;break;}}
 fs.writeFileSync(file,text.slice(0,open)+JSON.stringify(clip,null,2).split('\n').join('\n    ')+text.slice(end));
}
const current=JSON.parse(fs.readFileSync(file,'utf8')).animations,clip=current['animation.shenron.phase3_awaken'];
assert.equal(crypto.createHash('sha256').update(JSON.stringify(Object.fromEntries(Object.entries(current).filter(([k])=>k!=='animation.shenron.phase3_awaken'&&k!=='animation.shenron.phase4_summon')))).digest('hex'),unaffectedHash,'another phase clip changed');
assert.equal(clip.animation_length,20);assert.equal(clip.loop,false);assert.equal(Object.keys(clip.bones).length,32);
for(let [n,b] of Object.entries(clip.bones)){
 assert(byName.has(n),'missing bone '+n);assert.deepStrictEqual(b.scale,[1,1,1]);
 for(let channel of [b.rotation,b.position]){if(Array.isArray(channel)){assert(channel.every(Number.isFinite));continue;}let previous=-1;for(let [tick,key] of Object.entries(channel)){
  assert(Number(tick)>=previous&&Number(tick)<=20,'key order '+n);previous=Number(tick);assert(key.vector.every(Number.isFinite));
 }}
}
let maxSlip=0,maxSink=0;
for(let t=0;t<120;t+=.25){let p=poseAt(clip,t/20),f=fk(p);for(let side of feet){let cube=byName.get(side+'_foot').cubes[0];
 for(let x of [cube.origin[0],cube.origin[0]+cube.size[0]])for(let z of [cube.origin[2],cube.origin[2]+cube.size[2]]){
  let v=[-x,cube.origin[1],z],a=point(f[side+'_foot'],v),b=point(rest[side+'_foot'],v);
  maxSlip=Math.max(maxSlip,Math.hypot(a[0]-b[0],a[2]-b[2])*1.2/16);maxSink=Math.max(maxSink,(b[1]-a[1])*1.2/16);
 }
}}
assert(maxSlip<=.02,'foot slip '+maxSlip);assert(maxSink<=.015,'sole sink '+maxSink);
for(let t=120;t<=400;t+=.5)assert(sample(clip.bones.root.position,t/20).every(x=>Math.abs(x)<1e-5),'double root lift');
for(let t=344;t<=360;t++)for(let n of Object.keys(clip.bones))assert.deepStrictEqual(poseAt(clip,t/20)[n],poseAt(clip,344/20)[n],'hush pose moved '+n);
console.log(JSON.stringify({bones:32,duration:400,maxSlipBlocks:maxSlip,maxExtraSinkBlocks:maxSink,unaffectedHash},null,2));

