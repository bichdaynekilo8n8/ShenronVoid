/* Offline invocation bake: real rigs, numeric B0, source clips remain untouched. */
const fs=require('fs'),assert=require('assert'),crypto=require('crypto');
const root='src/main/resources/assets/shenronvoid/',sf=root+'animations/entity/shenron_phase1.animation.json',lf=root+'animations/entity/lindver.animation.json';
const sd=JSON.parse(fs.readFileSync(sf)),ld=JSON.parse(fs.readFileSync(lf));
const geo=JSON.parse(fs.readFileSync(root+'geo/entity/shenron_day19_phase2.geo.json'))['minecraft:geometry'][0];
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

const expected=["e532c06b6a6d8ff5cf09902b3fd83aa59fd55a52b28fe4affe8ecbea52ae1646","1e56eeb301c93fbf268068c8aec4686b8896f4cb83d145b46c6a6f7a6b30afbd"];
const ticks=[0,20,60,100,120,140],channels={
 root:{position:[[0,0,0],[0,-.5,0],[0,-.3,0],[0,-.3,0],[0,-.3,0],[0,0,0]]},
 body:{rotation:[[0,0,0],[-4,0,0],[-3,-8,0],[-2,-8,0],[-2,-5,0],[0,0,0]]},
 chest:{rotation:[[0,0,0],[-5,0,0],[-6,-6,0],[-8,-6,0],[-4,-3,0],[0,0,0]]},
 head:{rotation:[[0,0,0],[12,0,0],[2,-8,0],[-6,-8,0],[-4,-5,0],[0,0,0]]},
 right_shoulder:{rotation:[[0,0,0],[-8,8,-6],[-6,0,-8],[-8,0,-10],[-8,0,-10],[0,0,0]]},
 right_arm:{rotation:[[0,0,0],[-38,-22,-18],[-82,-8,-8],[-88,-8,-10],[-76,-6,-8],[-20,0,-6]]},
 right_elbow:{rotation:[[8,0,0],[112,0,0],[24,0,0],[18,0,0],[28,0,0],[22,0,0]]},
 right_wrist:{rotation:[[0,0,0],[-12,8,0],[-18,0,0],[-24,0,0],[-12,0,0],[0,0,0]]},
 left_arm:{rotation:[[0,0,0],[-12,8,20],[-56,12,26],[-62,12,30],[-38,8,20],[-8,0,6]]},
 left_elbow:{rotation:[[8,0,0],[35,0,0],[58,0,0],[65,0,0],[45,0,0],[12,0,0]]},
 left_wrist:{rotation:[[0,0,0],[-5,0,0],[-20,0,0],[-25,0,0],[-10,0,0],[0,0,0]]}
};
function blend(values,knots,t,mode='shenron'){
 let i=knots.findIndex(x=>x>=t);if(i===0)return values[0].slice();if(i<0)return values.at(-1).slice();
 let u=(t-knots[i-1])/(knots[i]-knots[i-1]);
 u=mode==='lindver'&&knots[i-1]===20?Math.sin(u*Math.PI/2):mode==='shenron'&&knots[i-1]>=60?u*u*(3-2*u):(1-Math.cos(Math.PI*u))/2;
 return values[i-1].map((x,j)=>x+(values[i][j]-x)*u);
}
const base=Object.fromEntries(Object.keys(sd.animations['animation.shenron.phase3_awaken'].bones).map(n=>[n,{rotation:[0,0,0],position:[0,0,0],scale:[1,1,1]}]));
const rest=fk(base);
function shenronPose(t){
 let p=structuredClone(base);for(let[n,cs]of Object.entries(channels))for(let[c,v]of Object.entries(cs))p[n][c]=blend(v,ticks,t);
 // Offline ankle contact correction prevents the authored root compression sliding the feet.
 for(let side of ['right','left']){
  let f=fk(p),hip=side+'_hip',leg=side+'_leg',knee=side+'_knee',lower=side+'_lower_leg',ankle=side+'_ankle';
  let origin=point(f[hip],pv(byName.get(hip))),goal=point(rest[ankle],pv(byName.get(ankle))),v=mv(tr(f.pelvis.r),sub(goal,origin));
  let d=mag(v),roll=Math.atan2(v[0],-v[1]),v2=mv(tr(rot([0,0,roll*180/Math.PI])),v);
  assert(d<=11.001);let q=Math.acos(Math.max(-1,Math.min(1,(d*d-61)/60))),pitch=Math.atan2(v2[2],-v2[1])-Math.atan2(5*Math.sin(q),6+5*Math.cos(q));
  p[leg].rotation=euler(mul(tr(rot(p[hip].rotation)),rot([pitch*180/Math.PI,0,roll*180/Math.PI])));
  p[knee].rotation[0]=q*180/Math.PI;f=fk(p);p[ankle].rotation=euler(mul(tr(f[lower].r),rest[side+'_foot'].r));
 }
 return p;
}
const mt=[0,10,20,30,36,40],delta={
 AllBody:[[8,-10,4],[6,-8,3],[2,-4,1],[-2,0,0],[-1,0,0],[0,0,0]],
 UpperBody:[[6,0,0],[4,0,0],[0,0,0],[-5,0,0],[-2,0,0],[0,0,0]],
 Head:[[18,10,-3],[12,8,-2],[0,3,0],[-6,0,0],[-2,0,0],[0,0,0]],
 LeftArm:[[12,0,-8],[8,0,-6],[0,0,-4],[-8,0,-12],[-3,0,-5],[0,0,0]],
 RightArm:[[8,0,6],[6,0,4],[0,0,2],[-6,0,8],[-2,0,3],[0,0,0]],
 LeftForeArm:[[-14,0,0],[-10,0,0],[-4,0,0],[0,0,0],[0,0,0],[0,0,0]],
 RightForeArm:[[-8,0,0],[-6,0,0],[-2,0,0],[0,0,0],[0,0,0],[0,0,0]],
 LeftLeg:[[-6,0,-2],[-4,0,-1],[-2,0,0],[0,0,0],[0,0,0],[0,0,0]],
 RightLeg:[[-4,0,2],[-3,0,1],[-1,0,0],[0,0,0],[0,0,0],[0,0,0]],
 LeftLowerLeg:[[10,0,0],[7,0,0],[3,0,0],[0,0,0],[0,0,0],[0,0,0]],
 RightLowerLeg:[[10,0,0],[7,0,0],[3,0,0],[0,0,0],[0,0,0],[0,0,0]],
 LeftFoot:[[-4,0,0],[-3,0,0],[-1,0,0],[0,0,0],[0,0,0],[0,0,0]],
 RightFoot:[[-4,0,0],[-3,0,0],[-1,0,0],[0,0,0],[0,0,0],[0,0,0]],
 Left_Wing_Root:[[-5,14,-4],[-5,14,-4],[-3,10,-3],[10,-22,10],[4,-8,4],[0,0,0]],
 Right_Wing_Root:[[-5,-14,4],[-5,-14,4],[-3,-10,3],[10,22,-10],[4,8,-4],[0,0,0]],
 Left_Wing_1:[[8,0,-4],[8,0,-4],[6,0,-2],[-22,0,8],[-8,0,3],[0,0,0]],
 Right_Wing_1:[[8,0,4],[8,0,4],[6,0,2],[-22,0,-8],[-8,0,-3],[0,0,0]]
};
function first(channel){
 let value=Array.isArray(channel)?channel:channel[Object.keys(channel).sort((a,b)=>Number(a)-Number(b))[0]];
 return (value.vector||value.post||value).slice();
}
const B0=Object.fromEntries(Object.entries(ld.animations['animation.lindver.idle'].bones).map(([n,b])=>[n,Object.fromEntries(Object.entries(b).map(([c,v])=>[c,first(v)]))]));
function lindverPose(t){let p=structuredClone(B0);
 for(let[n,v]of Object.entries(delta))p[n].rotation=add(p[n].rotation||[0,0,0],blend(v,mt,t,'lindver'));
 for(let side of ['Left','Right'])for(let i=2;i<=5;i++){
  let n=side+'_Wing_'+i;if(!p[n])continue;
  let follow=3*Math.sin(Math.PI*Math.max(0,Math.min(1,(t-24)/16)));
  p[n].rotation=(p[n].rotation||[0,0,0]).map((x,j)=>x+(j===2?(side==='Left'?1:-1)*follow:0));
 }return p;
}
function bake(names,length,pose){let bones={};
 const ts=Array.from({length:length*10+1},(_,i)=>i*2);
 for(let n of names){bones[n]={};let samplePose=pose(0)[n];
  for(let kind of Object.keys(samplePose)){
   let values=ts.map(t=>pose(t)[n][kind]);
   bones[n][kind]=values.every(v=>JSON.stringify(v)===JSON.stringify(values[0]))?values[0]:Object.fromEntries(ts.map((t,i)=>[(t/20).toFixed(8),{vector:values[i].map(v=>+v.toFixed(7)),easing:'linear'}]));
  }
 }return {loop:false,animation_length:length,bones};
}
function append(file,key,clip){let doc=JSON.parse(fs.readFileSync(file));if(doc.animations[key])return;
 let text=fs.readFileSync(file,'utf8'),end=text.lastIndexOf('}'),close=text.lastIndexOf('}',end-1);
 fs.writeFileSync(file,text.slice(0,close).trimEnd()+',\n    '+JSON.stringify(key)+': '+JSON.stringify(clip,null,2).split('\n').join('\n    ')+'\n  '+text.slice(close));
}
if(process.argv.includes('--bake')){
 append(sf,'animation.shenron.phase4_summon',bake(Object.keys(base),7,shenronPose));
 append(lf,'animation.lindver.phase4_materialize',bake(Object.keys(B0),2,lindverPose));
}
for(let [index,file,key,length,rig]of [[0,sf,'animation.shenron.phase4_summon',7,geo],[1,lf,'animation.lindver.phase4_materialize',2,JSON.parse(fs.readFileSync(root+'geo/entity/lindver.geo.json'))['minecraft:geometry'][0]]]){
 let animations=JSON.parse(fs.readFileSync(file)).animations,clip=animations[key],names=new Set(rig.bones.map(b=>b.name));
 assert(clip);assert.equal(clip.animation_length,length);assert.equal(clip.loop,false);
 assert.equal(crypto.createHash('sha256').update(JSON.stringify(Object.fromEntries(Object.entries(animations).filter(([n])=>n!==key)))).digest('hex'),expected[index],'existing clip changed');
 for(let [n,b]of Object.entries(clip.bones)){assert(names.has(n),'missing bone '+n);for(let ch of Object.values(b)){
  if(Array.isArray(ch)){assert(ch.every(Number.isFinite));continue;}let prev=-1;
  for(let[t,v]of Object.entries(ch)){assert(Number(t)>=prev&&Number(t)<=length);prev=Number(t);assert(v.vector.every(Number.isFinite));}
 }}
 if(index===1)for(let[n,b]of Object.entries(B0))for(let[c,v]of Object.entries(b)){
  let end=clip.bones[n][c],value=Array.isArray(end)?end:Object.values(end).at(-1).vector;assert.deepStrictEqual(value,v,'B0 endpoint '+n+'.'+c);
 }
 console.log(JSON.stringify({clip:key,ticks:length*20,bones:Object.keys(clip.bones).length,existingClipsHash:expected[index]}));
}
const rendered=JSON.parse(fs.readFileSync(sf)).animations['animation.shenron.phase4_summon'];let slip=0,sink=0;
for(let t=0;t<=140;t+=.25){let pose=poseAt(rendered,t/20),f=fk(pose);
 for(let side of ['right','left']){let cube=byName.get(side+'_foot').cubes[0];
  for(let x of [cube.origin[0],cube.origin[0]+cube.size[0]])for(let z of [cube.origin[2],cube.origin[2]+cube.size[2]]){
   let p=[-x,cube.origin[1],z],a=point(f[side+'_foot'],p),b=point(rest[side+'_foot'],p);
   slip=Math.max(slip,Math.hypot(a[0]-b[0],a[2]-b[2])*1.2/16);sink=Math.max(sink,(b[1]-a[1])*1.2/16);
  }
 }
}
assert(slip<=.02);assert(sink<=.015);console.log(JSON.stringify({shenronFlatFootFK:{maxSlipBlocks:slip,maxExtraSinkBlocks:sink}}));
