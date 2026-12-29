/* Targeted, deterministic repairs. Does not modify gameplay, rig names or clip lengths. */
const fs=require('node:fs'),assert=require('node:assert/strict');
const dir='src/main/resources/assets/shenronvoid/animations/entity/';
const shenronFile=dir+'shenron_phase1.animation.json',lindverFile=dir+'lindver.animation.json';
const shenronRaw=fs.readFileSync(shenronFile,'utf8'),lindverRaw=fs.readFileSync(lindverFile,'utf8');
const s=JSON.parse(shenronRaw),l=JSON.parse(lindverRaw);
const smooth=x=>{x=Math.max(0,Math.min(1,x));return x*x*x*(x*(x*6-15)+10);};
const mix=(a,b,f)=>a.map((v,i)=>Number((v+(b[i]-v)*f).toFixed(5)));
const vec=v=>Array.isArray(v)?v:v.vector;

// Basic melee: the server hits after six ticks. The controller contributes a
// two-tick entry blend, so contact belongs at 0.20s in the authored clip.
// Plant the lower body; negative Bedrock elbow X flexes toward local -Z.
const basic=s.animations['animation.shenron.attack'];
const meleeTimes=[0,.1,.2,.32,.5,.7,.8];
const melee={
 waist:[[0,0,0],[0,4,0],[0,-5,0],[0,-7,0],[0,-2,0],[0,0,0],[0,0,0]],
 body:[[0,0,0],[-2,12,-1],[4,-14,1],[3,-20,1],[1,-7,0],[0,0,0],[0,0,0]],
 chest:[[0,0,0],[0,4,0],[1,-4,0],[0,-5,0],[0,-1,0],[0,0,0],[0,0,0]],
 neck:[[0,0,0],[0,-5,0],[0,7,0],[0,10,0],[0,3,0],[0,0,0],[0,0,0]],
 head:[[0,0,0],[2,-15,0],[-3,16,0],[-2,22,0],[0,7,0],[0,0,0],[0,0,0]],
 right_shoulder:[[0,0,0],[0,4,0],[0,-3,0],[0,-4,0],[0,-1,0],[0,0,0],[0,0,0]],
 right_arm:[[0,0,0],[12,-12,10],[-82,6,8],[-84,8,10],[-24,2,8],[0,0,0],[0,0,0]],
 right_elbow:[[0,0,0],[-70,0,0],[-10,0,0],[-14,0,0],[-44,0,0],[0,0,0],[0,0,0]],
 right_wrist:[[0,0,0],[-4,0,0],[2,0,0],[5,0,0],[-3,0,0],[0,0,0],[0,0,0]],
 left_arm:[[0,0,0],[-22,5,-12],[-25,6,-14],[-24,6,-13],[-15,3,-8],[0,0,0],[0,0,0]],
 left_elbow:[[0,0,0],[-64,0,0],[-60,0,0],[-57,0,0],[-34,0,0],[0,0,0],[0,0,0]]
};
basic.bones={};
const bodyRig=JSON.parse(fs.readFileSync('src/main/resources/assets/shenronvoid/geo/entity/shenron_sovereign.geo.json'))['minecraft:geometry'][0].bones;
for(const bone of bodyRig.filter(b=>!b.name.startsWith('void_')&&!b.name.startsWith('sovereign_')&&!b.name.startsWith('death_'))) {
 basic.bones[bone.name]={rotation:melee[bone.name]?Object.fromEntries(meleeTimes.map((t,i)=>[
  t.toFixed(2),{vector:melee[bone.name][i],easing:i===2?'easeinquad':'easeinoutsine'}])):[0,0,0]};
}
basic.bones.root.position=[0,0,0];

// The other two basic attacks must use the SAME elbow hinge convention.
// Re-author their upper bodies; the previous clips folded forearms backwards
// and then blended that reverse bend into the corrected melee clip.
const armRepairs=['abyss_strike','void_pulse','idle','walk','hover','fly'];
for(const name of ['abyss_strike','void_pulse']) {
 const clip=s.animations['animation.shenron.'+name],pulse=name==='void_pulse';
 const times=pulse?[0,.16,.36,.60,.78,1.10,1.20]:[0,.15,.35,.60,.78,1.00,1.10];
 const poses={
  body:pulse?[[0,0,0],[-3,0,0],[-5,0,0],[6,0,0],[3,0,0],[0,0,0],[0,0,0]]:
   [[0,0,0],[-2,10,0],[-4,16,0],[6,-16,1],[4,-20,1],[0,0,0],[0,0,0]],
  chest:pulse?[[0,0,0],[-2,0,0],[-2,0,0],[2,0,0],[1,0,0],[0,0,0],[0,0,0]]:
   [[0,0,0],[0,3,0],[0,4,0],[1,-4,0],[0,-3,0],[0,0,0],[0,0,0]],
  neck:[[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0]],
  head:pulse?[[0,0,0],[3,0,0],[5,0,0],[-6,0,0],[-3,0,0],[0,0,0],[0,0,0]]:
   [[0,0,0],[2,-13,0],[3,-20,0],[-5,20,0],[-3,23,0],[0,0,0],[0,0,0]],
  right_arm:[[0,0,0],[-18,-5,12],[-36,-8,16],[-78,3,12],[-64,4,14],[0,0,0],[0,0,0]],
  right_elbow:[[0,0,0],[-32,0,0],[-48,0,0],[-8,0,0],[-20,0,0],[0,0,0],[0,0,0]],
  left_arm:pulse?[[0,0,0],[-18,5,-12],[-36,8,-16],[-78,-3,-12],[-64,-4,-14],[0,0,0],[0,0,0]]:
   [[0,0,0],[-18,5,-12],[-24,8,-14],[-22,5,-14],[-18,3,-10],[0,0,0],[0,0,0]],
  left_elbow:pulse?[[0,0,0],[-32,0,0],[-48,0,0],[-8,0,0],[-20,0,0],[0,0,0],[0,0,0]]:
   [[0,0,0],[-40,0,0],[-60,0,0],[-56,0,0],[-44,0,0],[0,0,0],[0,0,0]]
 };
 for(const [bone,values]of Object.entries(poses))clip.bones[bone]={rotation:Object.fromEntries(times.map((t,i)=>[
  t.toFixed(2),{vector:values[i],easing:i===3?'easeinquad':'easeinoutsine'}]))};
 for(const side of ['right','left'])for(const joint of ['shoulder','forearm','wrist','hand'])
  clip.bones[side+'_'+joint]={rotation:[0,0,0]};
}
for(const name of ['idle','walk','hover','fly'])for(const side of ['right','left']) {
 const channel=s.animations['animation.shenron.'+name].bones[side+'_elbow'].rotation;
 for(const key of Object.values(channel))vec(key)[0]=-Math.abs(vec(key)[0]);
}

// Keep the original supported kneel. Re-author only compression/release of the arms.
// Same-side roll throughout: no 169-degree cross-body sweep at the release marker.
const awaken=s.animations['animation.shenron.phase5_awaken'];
const armPoses={
 right_arm:[[-10,-8,72],[-78,-12,28],[-4,-8,84]],
 left_arm:[[-10,8,-72],[-72,12,-32],[-4,8,-84]],
 right_elbow:[[12,0,0],[92,0,0],[5,0,0]],
 left_elbow:[[12,0,0],[100,0,0],[5,0,0]],
 right_wrist:[[-8,-12,10],[-10,-8,4],[-8,-12,10]],
 left_wrist:[[-8,12,-10],[-12,8,-4],[-8,12,-10]]
};
for(const [bone,[spread,compress,release]] of Object.entries(armPoses)) {
 for(const [time,key] of Object.entries(awaken.bones[bone].rotation)) {
  const t=Number(time)*20;
  if(t>=300 && t<=380) key.vector=mix(spread,compress,smooth((t-300)/76));
  else if(t>380 && t<=386) key.vector=mix(compress,release,smooth((t-380)/6));
 }
}
// The awakening must meet the corrected flight guard without reversing elbows
// at the controller handoff. The generator already reads the hover endpoint.
for(const side of ['right','left'])
 awaken.bones[side+'_elbow'].rotation['20.0'].vector=[...vec(Object.values(s.animations['animation.shenron.hover'].bones[side+'_elbow'].rotation)[0])];

// Synchronize the seekable Java table with JSON; never leave two divergent poses.
const tableFile='src/main/java/com/bich/shenron/client/animation/ShenronPhase5Pose.java';
let java=fs.readFileSync(tableFile,'utf8');
const names=JSON.parse(java.match(/BONES = (\{[^;]+\});/)[1].replace('{','[').replace('}',']'));
const ticks=java.match(/TICKS = \{([^}]+)\}/)[1].split(',').map(x=>Number(x.replace('F','')));
const rows=names.map(b=>ticks.flatMap(t=>{
 const key=Object.entries(awaken.bones[b].rotation).find(([k])=>Math.abs(Number(k)*20-t)<1e-5);
 assert(key,`${b} ${t}`);return vec(key[1]);
}));
java=java.replace(/private static final float\[\]\[\] ROTATIONS = \{([\s\S]*?)\n    \};/,(_,body)=>{
 const lines=body.split('\n');
 for(let i=0;i<names.length;i++)if(names[i] in armPoses)
  lines[i+1]='        {'+rows[i].map(x=>x+'F').join(',')+'}'+(i<names.length-1?',':'');
 return 'private static final float[][] ROTATIONS = {'+lines.join('\n')+'\n    };';
});
fs.writeFileSync(tableFile,java);

// Keep the original 80t anticipation/84t impact/100t recovery markers.
// Follow through after impact instead of reloading the fist at 89t.
const punch=s.animations['animation.shenron.injury_punch'];
for(const channels of Object.values(punch.bones)) {
 const rotation=channels.rotation;
 if(rotation) {
  if(rotation['4'])rotation['4.0']=structuredClone(rotation['4']);
  delete rotation['4']; delete rotation['5'];
  rotation['4.45']={vector:mix(vec(rotation['4.2']),vec(Object.values(rotation)[0]),.3),easing:'easeinoutsine'};
  rotation['5.0']={vector:[...vec(Object.values(rotation)[0])],easing:'easeinoutsine'};
  channels.rotation=Object.fromEntries(Object.entries(rotation).sort((a,b)=>Number(a[0])-Number(b[0])));
 }
}

// The synchronized Java pose owns the live charge; give the fallback clip the
// same asymmetric gather/resolve stages instead of a 10.7-second frozen arm.
const annihilation=s.animations['animation.shenron.absolute_annihilation'];
for(const [bone,channels]of Object.entries(annihilation.bones)) {
 const initial=vec(Object.values(channels.rotation)[0]);
 const peak=vec(Object.values(channels.rotation).at(-1));
 channels.rotation=Object.fromEntries([0,.4,1.1,2.5,4.5,6.5,8.5,10.5,11.8,12].map(t=>{
  let v=mix(initial,peak,smooth(t/1.1));
  const weight=smooth(t/1.1),pressure=smooth((t-1.5)/9),gather=smooth((t-2.75)/3.5),resolve=smooth((t-9)/2.9);
  const breath=Math.sin(t*20*.085)*2;
  if(bone==='right_arm')v=[(-126-7*pressure-breath)*weight,(-4.6-4*gather+3.4*resolve)*weight,-10.3*weight];
  if(bone==='left_arm')v=[(18+15*gather-10*resolve+breath)*weight,5.7*weight,(10.3+6.9*gather)*weight];
  if(bone==='chest')v=[(4.6+4.3*pressure-breath*.35)*weight,-2.9*gather*(1-resolve),-1.4*gather];
  if(bone==='head')v=[(11.5+9.2*pressure)*weight,2.9*gather,0];
  return [Number.isInteger(t)?t.toFixed(1):String(t),{vector:v.map(x=>Number(x.toFixed(5))),easing:'easeinoutsine'}];
 }));
}

// Replace only the two visibly unstable hair branches. Their children retain
// their original follow-through, pivots and bind rotations. Delay the hanging tip.
const spear=l.animations['animation.lindver.spear_attack'];
for(const [bone,offsets]of Object.entries({
 RightMidSideHair1_1:[[0,0,0],[-5,-8,-3],[-12,-18,6],[-6,-10,4],[3,5,-2],[0,0,0]],
 RightSideHangHair_1_3:[[0,0,0],[2,-2,2],[-7,-5,9],[-16,-3,12],[5,2,-4],[0,0,0]]
})) {
 const initial=vec(Object.values(spear.bones[bone].rotation)[0]);
 const times=[0,.0667,.1333,.2333,.3667,.5];
 spear.bones[bone].rotation=Object.fromEntries(times.map((t,i)=>[String(t),{
  vector:initial.map((v,a)=>Number((v+offsets[i][a]).toFixed(5))),easing:'easeinoutsine'
 }]));
}

// The sword clip is baked at 20 Hz. Remove only exactly collinear LINEAR keys.
// Leaving each run's endpoints preserves its entire interpolated curve, not just ticks.
const sword=s.animations['animation.shenron.giant_sword'];
let removed=0;
for(const channels of Object.values(sword.bones))for(const channel of ['rotation','position','scale']) {
 const track=channels[channel];if(!track || Array.isArray(track))continue;
 const entries=Object.entries(track).sort((a,b)=>Number(a[0])-Number(b[0]));
 const keep=[];
 for(const entry of entries) {
  keep.push(entry);
  while(keep.length>=3) {
   const [a,b,c]=keep.slice(-3);if([a,b,c].some(([,v])=>v.easing&&v.easing!=='linear'))break;
   const f=(Number(b[0])-Number(a[0]))/(Number(c[0])-Number(a[0]));
   if(!vec(b[1]).every((x,i)=>Math.abs(x-(vec(a[1])[i]+(vec(c[1])[i]-vec(a[1])[i])*f))<1e-9))break;
   keep.splice(-2,1);removed++;
  }
 }
 channels[channel]=Object.fromEntries(keep);
}
// Preserve formatting and unrelated clips; JSON numeric keys otherwise reorder.
function replaceSubtree(text,path,value) {
 let start=0,end=text.length;
 for(const key of path) {
  const token=JSON.stringify(key)+':',at=text.indexOf(token,start);
  assert(at>=start&&at<end,key);start=at+token.length;
  while(/\s/.test(text[start]))start++;
  let depth=0,string=false,escape=false;
  for(let i=start;i<text.length;i++) {
   const c=text[i];
   if(string){if(escape)escape=false;else if(c==='\\')escape=true;else if(c==='"')string=false;}
   else if(c==='"')string=true;
   else if(c==='{'||c==='[')depth++;
   else if((c==='}'||c===']')&&--depth===0){end=i+1;break;}
  }
 }
 const indent=text.slice(text.lastIndexOf('\n',start)+1,start).match(/^ */)[0];
 return text.slice(0,start)+JSON.stringify(value,null,2).replace(/\n/g,'\n'+indent)+text.slice(end);
}
let shenronOut=shenronRaw,lindverOut=lindverRaw;
for(const bone of Object.keys(armPoses))shenronOut=replaceSubtree(shenronOut,['animations','animation.shenron.phase5_awaken','bones',bone,'rotation'],awaken.bones[bone].rotation);
for(const clip of ['attack',...armRepairs,'injury_punch','giant_sword','absolute_annihilation'])shenronOut=replaceSubtree(shenronOut,['animations','animation.shenron.'+clip],s.animations['animation.shenron.'+clip]);
for(const bone of ['RightMidSideHair1_1','RightSideHangHair_1_3'])lindverOut=replaceSubtree(lindverOut,['animations','animation.lindver.spear_attack','bones',bone,'rotation'],spear.bones[bone].rotation);
// GeckoLib 4.8.4 consumes object insertion order without sorting timestamps.
// JS index keys ("5") otherwise jump before fractional keys when serialized.
let orderedTracks=0;
for(const [id,clip]of Object.entries(s.animations))for(const [bone,channels]of Object.entries(clip.bones))
 for(const [channel,track]of Object.entries(channels)) {
  if(Array.isArray(track)||typeof track!=='object')continue;
  const entries=Object.entries(track);
  if(!entries.some(([t],i)=>i&&Number(t)<Number(entries[i-1][0])))continue;
  const sorted=Object.fromEntries(entries.sort((a,b)=>Number(a[0])-Number(b[0]))
   .map(([t,v])=>[/^\d+$/.test(t)?t+'.0':t,v]));
  shenronOut=replaceSubtree(shenronOut,['animations',id,'bones',bone,channel],sorted);orderedTracks++;
 }
fs.writeFileSync(shenronFile,shenronOut);
fs.writeFileSync(lindverFile,lindverOut);
console.log(`Repaired motion clips; removed ${removed} redundant sword keys; ordered ${orderedTracks} timestamp tracks.`);
