/* Reproducible source archive + conservative GeckoLib 4.8.4 import.
 * node tools/import_lindver_animations.cjs --capture <extracted Ender_Dragon>
 * node tools/import_lindver_animations.cjs
 * Unknown expressions are recorded, never evaluated as JavaScript or silently zeroed.
 */
const fs = require('node:fs'), path = require('node:path'), zlib = require('node:zlib');
const crypto = require('node:crypto'), assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..');
const archive = path.join(__dirname, 'lindver-source');
const resources = path.join(root, 'src/main/resources/assets/shenronvoid');
const read = f => JSON.parse(fs.readFileSync(f, 'utf8').replace(/^\uFEFF/, ''));
const hash = bytes => crypto.createHash('sha256').update(bytes).digest('hex');
const write = (f, data) => { fs.mkdirSync(path.dirname(f), {recursive:true}); fs.writeFileSync(f,
  (JSON.stringify(data, null, 2)+'\n').replace(/\[\s+(-?[\d.eE+]+),\s+(-?[\d.eE+]+),\s+(-?[\d.eE+]+)\s+\]/g,'[$1, $2, $3]')); };
if (process.argv[2] === '--capture') {
  const source = path.resolve(process.argv[3]);
  const files = fs.readdirSync(path.join(source, 'animations'), {recursive:true})
    .filter(f => f.endsWith('.json')).map(f => 'animations/'+f.replaceAll('\\','/'));
  files.push('models/main.json', 'models/arm.json', 'models/arrow.json', 'controller/controller_ender_dragon.json', 'controller/projectiles/arrow.json', 'ysm.json');
  const manifest = [];
  for (const f of files) {
    const bytes = fs.readFileSync(path.join(source, f));
    const out = path.join(archive, f+'.gz');
    fs.mkdirSync(path.dirname(out), {recursive:true}); fs.writeFileSync(out,zlib.gzipSync(bytes));
    manifest.push({file:f,bytes:bytes.length,sha256:hash(bytes)});
  }
  write(path.join(archive,'manifest.json'),manifest);
  // Preserve timing only, not old keyframes. Existing gameplay owns these lengths.
  const old = read(path.join(resources,'animations/entity/lindver.animation.json')).animations;
  write(path.join(archive,'gameplay-timing.json'),Object.fromEntries(Object.entries(old).map(([n,c])=>[n,{animation_length:c.animation_length,loop:c.loop}])));
}
const manifest = read(path.join(archive,'manifest.json'));
const load = f => {
  const bytes = zlib.gunzipSync(fs.readFileSync(path.join(archive,f+'.gz')));
  assert.equal(hash(bytes),manifest.find(x=>x.file===f).sha256,f+' source changed');
  return JSON.parse(bytes.toString('utf8').replace(/^\uFEFF/,''));
};
const rig = new Map(read(path.join(resources,'geo/entity/lindver.geo.json'))['minecraft:geometry'][0].bones.map(b=>[b.name,b]));
const sourceRig = new Map(load('models/main.json')['minecraft:geometry'][0].bones.map(b=>[b.name,b]));
const entries = [], clips = {}, sourceClips = new Map();
const slug = s => Buffer.from(s,'utf8').toString('hex'); // Lossless even for Chinese and punctuation.
function category(file,name) {
  if(file.includes('projectiles'))return 'projectile';
  if(/^(tac|swem|carryon|parcool|arm)/.test(file))return 'utility';
  if(/slashblade|sword|swing|attacked/.test(file+name))return 'combat';
  if(/death|descend|stage/.test(name))return 'cinematic';
  if(/bow|fire|loading|angry/.test(name))return 'skill';
  if(/idle|walk|run|fly|jump|swim|climb|sneak/.test(name))return 'locomotion';
  return 'utility';
}
// Body binds match exactly. Tail correction parents are empty, coincident joints.
for(const [name,b] of rig)if(sourceRig.has(name)) {
  const s=sourceRig.get(name);
  assert.deepEqual(b.pivot,s.pivot,name+' pivot requires retarget');
  assert.deepEqual(b.rotation,s.rotation,name+' bind rotation requires retarget');
  assert(b.parent===s.parent || (b.parent===name+'_Dynamics' && rig.get(b.parent).parent===s.parent),name+' hierarchy');
}
function convertTrack(track, issues, at) {
  function scalar(v) {
    if(typeof v==='number' && Number.isFinite(v))return v;
    if(typeof v==='string' && /^[-+]?\d+(\.\d+)?$/.test(v.trim()))return Number(v);
    throw Error('unsupported expression: '+String(v));
  }
  function vector(v) { if(!Array.isArray(v))return [scalar(v),scalar(v),scalar(v)]; assert.equal(v.length,3);return v.map(scalar); }
  function frame(v) {
    if(Array.isArray(v)||typeof v!=='object')return vector(v);
    const result={};
    for(const [k,x] of Object.entries(v)) {
      if(['vector','pre','post'].includes(k))result[k]=vector(x);
      else if(['lerp_mode','easing','easingArgs'].includes(k))result[k]=x;
      else throw Error('unsupported keyframe field '+k);
    }
    assert(result.vector||result.pre||result.post);return result;
  }
  try {
    if(Array.isArray(track)||typeof track!=='object'||track.vector)return frame(track);
    const out={};for(const [t,v]of Object.entries(track).sort((a,b)=>Number(a[0])-Number(b[0]))) {
      assert(Number.isFinite(Number(t))&&Number(t)>=0);out[t]=frame(v);
    }
    // Remove only numerically redundant LINEAR frames (all three axes).
    // Never simplify Catmull-Rom/pre/post discontinuities, where neighbours matter.
    const keys=Object.keys(out);
    if(keys.length>2 && keys.every(k=>Array.isArray(out[k]))) {
      const keep=new Set([0,keys.length-1]);
      function reduce(a,b) {
        let best=-1,error=1e-7;
        for(let i=a+1;i<b;i++) {
          const u=(Number(keys[i])-Number(keys[a]))/(Number(keys[b])-Number(keys[a]));
          const d=Math.max(...out[keys[i]].map((v,j)=>Math.abs(v-(out[keys[a]][j]+(out[keys[b]][j]-out[keys[a]][j])*u))));
          if(d>error){best=i;error=d;}
        }
        if(best>=0){keep.add(best);reduce(a,best);reduce(best,b);}
      }
      reduce(0,keys.length-1);
      return Object.fromEntries(keys.filter((_,i)=>keep.has(i)).map(k=>[k,out[k]]));
    }
    return out;
  } catch(e) { issues.push({track:at,reason:e.message});return undefined; }
}
for (const {file} of manifest.filter(x=>x.file.startsWith('animations/'))) {
  const group=file.slice(11).replace('.animation.json','').replaceAll('/','.');
  for(const [name,clip]of Object.entries(load(file).animations)) {
    const id='animation.lindver.import.'+group+'.'+slug(name);
    const missing=[],issues=[],bones={};
    const separateRig=file.includes('/arm.')||file.includes('/projectiles/');
    for(const [bone,channels]of Object.entries(clip.bones||{})) {
      if(!rig.has(bone)||separateRig){missing.push(bone);continue;}
      const out={};for(const [channel,track]of Object.entries(channels)) {
        if(!['rotation','position','scale'].includes(channel)){issues.push({track:bone+'.'+channel,reason:'unsupported channel'});continue;}
        const converted=convertTrack(track,issues,bone+'.'+channel);
        if(converted!==undefined)out[channel]=converted;
      }
      if(Object.keys(out).length)bones[bone]=out;
    }
    const events=Object.fromEntries(Object.entries(clip).filter(([k])=>!['bones','loop','animation_length'].includes(k)));
    const playable=Object.keys(bones).length>0;
    const status=!playable?'blocked':missing.length||issues.length||Object.keys(events).length?'partial':'converted';
    const result={loop:clip.loop||false,bones};
    let maxKey=0;
    for(const channels of Object.values(bones))for(const track of Object.values(channels))
      if(!Array.isArray(track)&&!track.vector)for(const k of Object.keys(track))maxKey=Math.max(maxKey,Number(k));
    if(clip.animation_length>0 || maxKey>0)result.animation_length=Math.max(clip.animation_length||0,maxKey);
    if(playable)clips[id]=result;
    const entry={id,file,name,category:category(group,name),status,sourceLength:clip.animation_length??null,
      sourceLoop:clip.loop??false,outputLength:result.animation_length??null,
      resource:playable?'shenronvoid:animations/entity/lindver_import.animation.json':null,
      missingBones:missing,unsupportedTracks:issues,sourceEvents:events,
      reason:!playable?(separateRig?'separate first-person/projectile rig':Object.keys(clip.bones||{}).length?'no compatible tracks':'controller-only or empty source clip'):null};
    entries.push(entry);sourceClips.set(group+'/'+name,{entry,clip:result});
  }
}
assert.equal(entries.length,342);assert.equal(new Set(entries.map(x=>x.name)).size,332);
write(path.join(resources,'animations/entity/lindver_import.animation.json'),{format_version:'1.8.0',animations:clips});
write(path.join(resources,'lindver/animation-catalog.json'),{sourceFiles:manifest,entries});
// Source catalog deliberately excludes blocked clips. No empty fallback masquerades as conversion.
const counts=Object.fromEntries(['converted','partial','blocked'].map(s=>[s,entries.filter(x=>x.status===s).length]));
write(path.join(root,'docs/lindver-import-status.json'),{counts,visualVerification:false,entries});
console.log(JSON.stringify({inventory:entries.length,uniqueNames:332,counts,catalogClips:Object.keys(clips).length}));
module.exports={sourceClips,rig,resources,root,write,read};
