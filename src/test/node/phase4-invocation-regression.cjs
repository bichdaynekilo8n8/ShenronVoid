/* Existing gameplay remains authoritative; invocation changes live only in entity lifecycle/rendering. */
const fs=require('fs'),assert=require('assert'),crypto=require('crypto');
function method(source,name){const m=new RegExp('(?:public|private|protected) (?:static )?(?:final )?[\\w<>]+ '+name+'\\(').exec(source);if(!m)throw Error(name);const open=source.indexOf('{',m.index);let d=0;for(let i=open;i<source.length;i++){if(source[i]==='{')d++;if(source[i]==='}'&&--d===0)return source.slice(m.index,i+1);}throw Error(name);}
const hash=s=>crypto.createHash('sha256').update(s.replace(/\r/g,'')).digest('hex');
const expected={
  "ShenronBossEntity:enterPhaseThreeInsteadOfDying": "85d9fb8eb9ddc40638f92a3dfa8d4b0548f391056e4416e17e009ca3246d843f",
  "ShenronBossEntity:tickPhase3Awakening": "bdd0c592a336e9d841d83a2600be1efddbb25edb24e49c1f75f3ffaf695fd709",
  "ShenronBossEntity:spawnPhase3AwakeningEffects": "a94bd2405ae03056bd879ff42139f1277751393b5985c14b3616de2016719060",
  "ShenronBossEntity:finishPhase3Awakening": "dc4f018bcf011b44d97037a18ff76399d4bc32a2b4be15a93530ea135d6a79e5",
  "ShenronBossEntity:tickAwakening": "83a58591d0686971cf0c87bc6c24f4c2d491a5a6124a440106915cae1c53f713",
  "ShenronBossEntity:finishAwakening": "3f500aa7122952510997b9aae4aa5d82d4ea245f5a38b6178ed665d67bcc4dce",
  "ShenronBossEntity:performAwakeningShockwave": "3dffb008dd444ceef234527bb4eac3045adbc29cdc87de41e3260f6798530a63",
  // GD07B adds the actual Farewell origin snapshot and cue latch, preserving the gameplay handoff.
  "ShenronBossEntity:enterPhaseFive": "6bbaf4038cb885f5b8874c549a837db69ee40e9013939e2cfc3d7efb023c533f",
  "ShenronBossEntity:onLindverKilled": "040124926d008cc45e7c8d94dcb05558b907700d6c621ef8339d0db05f9b4a45",
  "ShenronBossEntity:onPhaseFourBodyDiscarded": "c1e6c4d23043be677dfd9469688aed8ae7704102d28e0a69889a33811aa2cae3",
  "LindverEntity:calculateMissingHealthPercent": "bfdb57ea593c6ac00d1095acd3ea350030be7b4afb17f22e7e464979fcf02583",
  "LindverEntity:refreshAcceleration": "904e0cd244eb0ae2728e92d8e18ec7bc1533c714694cd297e94973f4dc8cbf41",
  "LindverEntity:doHurtTarget": "247eb6cb7937c77a735118414ecb8d97bd7d0c64c5cedd94b6092f0855560d97",
  "LindverEntity:isInvulnerableTo": "565d86c57b63a88c570d9fde279d361661608782d5e6d488a21cc7c2f236b75f"
};
for(let [key,value]of Object.entries(expected)){let [file,name]=key.split(':');assert.equal(hash(method(fs.readFileSync('src/main/java/com/bich/shenron/entity/'+file+'.java','utf8'),name)),value,key+' changed');}
console.log('PASS: existing P2/P3/Phase5 transition, kill/discard and native Lindver damage/acceleration methods unchanged.');
