/* Offline validation without Python/Pillow dependencies. No asset mutation. */
const fs=require('fs'),path=require('path'),assert=require('assert'),zlib=require('zlib');
const root='src/main/resources',assets=root+'/assets/shenronvoid';
function walk(p){return fs.readdirSync(p,{withFileTypes:true}).flatMap(e=>e.isDirectory()?walk(path.join(p,e.name)):[path.join(p,e.name)]);}
let json=0,png=0;
function crc(buf){let c=0xffffffff;for(const b of buf){c^=b;for(let i=0;i<8;i++)c=(c>>>1)^((c&1)?0xedb88320:0);}return(c^0xffffffff)>>>0;}
for(const file of walk(root)){
 if(file.endsWith('.json')){JSON.parse(fs.readFileSync(file));json++;}
 if(!file.endsWith('.png'))continue;
 const b=fs.readFileSync(file);assert.equal(b.subarray(0,8).toString('hex'),'89504e470d0a1a0a',file);
 let data=[],ended=false;
 for(let o=8;o<b.length;){let n=b.readUInt32BE(o),kind=b.toString('ascii',o+4,o+8);assert(o+12+n<=b.length,file);
  assert.equal(crc(b.subarray(o+4,o+8+n)),b.readUInt32BE(o+8+n),file+' CRC');
  if(kind==='IDAT')data.push(b.subarray(o+8,o+8+n));if(kind==='IEND')ended=true;o+=12+n;
 }
 assert(ended&&zlib.inflateSync(Buffer.concat(data)).length>0,file);png++;
}
for(const [rig,anim,name,seconds,boneCount]of[
 ['shenron_sovereign','shenron_phase1','animation.shenron.phase5_awaken',20,34],
 ['lindver','lindver','animation.lindver.phase4_farewell',3,80]]){
 const g=JSON.parse(fs.readFileSync(`${assets}/geo/entity/${rig}.geo.json`))['minecraft:geometry'][0];
 const bones=new Map(g.bones.map(b=>[b.name,b]));assert.equal(bones.size,g.bones.length);
 for(const b of g.bones){let seen=new Set(),at=b;while(at.parent){assert(bones.has(at.parent)&&!seen.has(at.name));seen.add(at.name);at=bones.get(at.parent);}}
 const clip=JSON.parse(fs.readFileSync(`${assets}/animations/entity/${anim}.animation.json`)).animations[name];
 assert.equal(clip.animation_length,seconds);assert.equal(Object.keys(clip.bones).length,boneCount);
 for(const [name,tracks]of Object.entries(clip.bones)){
  assert(bones.has(name),name);
  for(const [channel,keys]of Object.entries(tracks)){
   const times=Object.keys(keys).map(Number).sort((a,b)=>a-b);assert.equal(times[0],0);assert.equal(times.at(-1),seconds);
   for(const key of Object.values(keys)){assert.equal(key.vector.length,3);assert(key.vector.every(Number.isFinite));if(channel==='scale')assert(key.vector.every(v=>v>0));}
  }
 }
}
const manifest=JSON.parse(fs.readFileSync(assets+'/sounds.json'));
for(const name of ['fracture','rebirth','heartbeat','armor_lock','charge','release']){
 const id='sovereign_'+name;assert(manifest[id]);const file=fs.readFileSync(`${assets}/sounds/ritual/${id}.ogg`);
 assert.equal(file.toString('ascii',0,4),'OggS');assert(file.includes(Buffer.from('vorbis')),id);
}
const java='src/main/java/com/bich/shenron/';
const server=fs.readFileSync(java+'combat/ShenronPhase5Ritual.java','utf8').replace(/\/\*[\s\S]*?\*\/|\/\/[^\n]*/g,'');
for(const forbidden of ['.hurt(','.explode(','.setBlock(','.setWeatherParameters(','.setDayTime(','.addFreshEntity(','.knockback(','.setDeltaMovement('])assert(!server.includes(forbidden),forbidden);
assert(!fs.readFileSync(java+'client/event/ShenronPhase5SkyEvents.java','utf8').includes('setDayTime('));
console.log(`PASS: ${json} JSON, ${png} PNG CRC/inflate, 34/80 bone bindings, six supplied Ogg/Vorbis assets and harmless cinematic API boundaries.`);
