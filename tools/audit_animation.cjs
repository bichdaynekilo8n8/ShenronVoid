/* Read-only inventory and numerical review candidates. Run from the project root. */
const fs = require('node:fs');
const base = 'src/main/resources/assets/shenronvoid/';
const sources = [
  ['Shenron', 'animations/entity/shenron_phase1.animation.json', 'geo/entity/shenron_sovereign.geo.json'],
  ['Lindver', 'animations/entity/lindver.animation.json', 'geo/entity/lindver.geo.json']
];
function vector(v) {
  if (Array.isArray(v)) return v;
  if (typeof v === 'number') return [v,v,v];
  return v && (v.vector || v.post || v.pre);
}
function keys(track) {
  if (Array.isArray(track) || typeof track === 'number') return [[0,vector(track)]];
  return Object.entries(track).map(([t,v])=>[Number(t),vector(v)]).sort((a,b)=>a[0]-b[0]);
}
const report = [];
for (const [owner,file,geo] of sources) {
  const rig = new Map(JSON.parse(fs.readFileSync(base+geo))['minecraft:geometry'][0].bones.map(b=>[b.name,b]));
  for (const b of rig.values()) {
    const seen = new Set([b.name]); let parent = b.parent;
    while (parent) {
      if (!rig.has(parent) || seen.has(parent)) throw Error('Invalid hierarchy: '+b.name);
      seen.add(parent); parent = rig.get(parent).parent;
    }
  }
  for (const [id,clip] of Object.entries(JSON.parse(fs.readFileSync(base+file)).animations)) {
    const row = {owner,id,length:clip.animation_length,loop:clip.loop ?? false,keys:0,missing:[],large:[],jumps:[],holds:[],loopSeams:[]};
    for (const [bone,channels] of Object.entries(clip.bones || {})) {
      if (!rig.has(bone)) row.missing.push(bone);
      for (const [channel,track] of Object.entries(channels)) {
        if (!['rotation','position','scale'].includes(channel)) continue;
        const k=keys(track); row.keys+=k.length;
        for(let i=0;i<k.length;i++) {
          const [t,v]=k[i];
          if(!Number.isFinite(t) || t<0 || (clip.animation_length!=null && t>clip.animation_length+1e-5)) throw Error(id+' invalid timestamp '+t);
          if(!v || v.length!==3) throw Error(id+' invalid vector '+bone);
          for (const x of v) if(typeof x==='number' && !Number.isFinite(x)) throw Error(id+' nonfinite');
          if(channel==='rotation' && v.some(x=>typeof x==='number' && Math.abs(x)>180)) row.large.push([bone,t,v]);
          if(i && v.every(Number.isFinite) && k[i-1][1].every(Number.isFinite)) {
            const distance=Math.max(...v.map((x,a)=>Math.abs(x-k[i-1][1][a])));
            if(channel==='rotation' && distance>180) row.jumps.push([bone,k[i-1][0],t,distance]);
            if(distance===0 && t-k[i-1][0]>=2 && channel==='rotation') row.holds.push([bone,k[i-1][0],t]);
          }
        }
        if(clip.loop===true && k.length>1 && k[0][1].every(Number.isFinite) && k.at(-1)[1].every(Number.isFinite)) {
          const gap=Math.max(...k[0][1].map((x,a)=>Math.abs(x-k.at(-1)[1][a])));
          if(gap>.05) row.loopSeams.push([bone,channel,gap]);
        }
      }
    }
    report.push(row);
  }
}
if(require.main===module) {
 if(process.argv.includes('--json')) console.log(JSON.stringify(report,null,2));
 else for(const r of report) console.log(`${r.owner} ${r.id}: ${r.length}s ${r.keys} keys; missing=${r.missing.length}, >180=${r.large.length}, jumps=${r.jumps.length}, holds=${r.holds.length}, loop seams=${r.loopSeams.length}`);
}
function assertUnchangedAnimations(animations,file,exceptions=[]) {
 const assert=require('node:assert/strict'),cp=require('node:child_process');
 const baseline=JSON.parse(cp.execFileSync('git',['show','HEAD:'+file],{maxBuffer:32*1024*1024})).animations;
 const allowed=new Set([...exceptions,...['attack','abyss_strike','void_pulse','idle','walk','hover','fly'].map(n=>'animation.shenron.'+n),'animation.shenron.phase5_awaken','animation.shenron.injury_punch',
  'animation.shenron.absolute_annihilation','animation.shenron.giant_sword','animation.lindver.spear_attack']);
 for(const [id,clip]of Object.entries(baseline))if(!allowed.has(id))assert.deepEqual(normalizeClip(animations[id]),normalizeClip(clip),id+' unexpected edit');
 assert.deepEqual(Object.keys(animations).sort(),Object.keys(baseline).sort(),'animation IDs changed');
}
// Timestamp spelling/order repairs preserve the intended time/value mapping.
function normalizeClip(clip) {
 const result=structuredClone(clip);
 for(const channels of Object.values(result.bones))for(const [channel,tr]of Object.entries(channels))
  if(tr&&typeof tr==='object'&&!Array.isArray(tr))
   channels[channel]=Object.fromEntries(Object.entries(tr).map(([t,k])=>[String(Number(t)),k]));
 return result;
}
module.exports={keys,vector,report,sources,assertUnchangedAnimations,normalizeClip};
