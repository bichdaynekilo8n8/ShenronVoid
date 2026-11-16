/* Nominal sendParticles budget and server scope audit, not a network packet benchmark. */
const fs=require('fs'),assert=require('assert'),crypto=require('crypto');
const names=['enterPhaseThreeInsteadOfDying','spawnPhase3AwakeningEffects','finishPhase3Awakening'];
const expected={
  // Rebased for GD07B's authorized Rebirth metadata/latch additions; P3 checks below stay strict.
  "outside": "020d877edded45a014211ce036abf24d695c8f7f154ba2dd814eaba75c0a632d",
  "entry": "ffde55128d3460b9f53161d48f54ab4a6db3c32257b0f7591180e4210fa27189",
  "finish": "20f68b6ab43120fdc057defc605cd824b294a445b74fbceb9d3ee01e11483f2f",
  "sound": "cc6ad01938d0bf0c0f29018101a9ba3729a3f47f2f3e1fd10b0c245a3a75d251"
};
function declared(source,name){
 const match=new RegExp('(?:public|private) (?:boolean|void) '+name+'\\(').exec(source);
 assert(match,'missing method '+name);let open=source.indexOf('{',match.index),depth=0;
 for(let i=open;i<source.length;i++){if(source[i]==='{')depth++;if(source[i]==='}'&&--depth===0)return source.slice(match.index,i+1);}
 throw Error(name);
}
const hash=s=>crypto.createHash('sha256').update(s).digest('hex');
const strip=s=>s.replace(/level\.sendParticles\([\s\S]*?;\n/g,'');
function scope(source){
 let outside=source;for(let n of names)outside=outside.replace(declared(outside,n),'');
 return {outside:hash(outside),entry:hash(strip(declared(source,names[0]))),finish:hash(strip(declared(source,names[2]))),
  sound:hash(declared(source,names[1]).match(/level\.playSound\([\s\S]*?;/)[0])};
}
const source=fs.readFileSync('src/main/java/com/bich/shenron/entity/ShenronBossEntity.java','utf8').replace(/\r/g,'');
if(process.argv.includes('--record-baseline')){
 const base=fs.readFileSync('build/phase3-baseline/ShenronBossEntity.java','utf8').replace(/\r/g,'');
 fs.writeFileSync(__filename,fs.readFileSync(__filename,'utf8').replace('const expected={};','const expected='+JSON.stringify(scope(base),null,2)+';'));
}else{
 assert.deepStrictEqual(scope(source),expected,'entity gameplay, unrelated method or milestone sound changed');
 assert.equal((names.map(n=>declared(source,n)).join('').match(/sendParticles/g)||[]).length,3);
 assert(!declared(source,names[1]).includes('sendParticles'));
 assert(/ParticleTypes\.FLASH,[\s\S]*?\n\s*1, 0\.0D/.test(declared(source,names[0])));
 assert(/ParticleTypes\.EXPLOSION_EMITTER,[\s\S]*?\n\s*1, 2\.5D/.test(declared(source,names[2])));
 assert(/ParticleTypes\.END_ROD,[\s\S]*?\n\s*24, 5\.5D/.test(declared(source,names[2])));
 let calls=3,particles=250; // Entry2 + finish8/240; add continuous branches below.
 for(let t=1;t<=400;t++){
  if(t%2===0){calls+=48;particles+=48;}
  if(t%4===0){let count=18+Math.floor(t/400*42);calls+=2;particles+=count+Math.floor(count/2);}
  if([80,180,300].includes(t)){calls++;particles+=3;}
  if(t>=320&&t%5===0){calls++;particles+=36;}
 }
 console.log(JSON.stringify({baseline:{sendParticlesCalls:calls,requestedCount:particles},after:{sendParticlesCalls:3,requestedCount:26},
  note:'nominal uninterrupted 400t ritual; emitter offspring and actual per-player network excluded'},null,2));
}
