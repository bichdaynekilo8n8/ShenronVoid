/* GD07B baseline: unchanged clocks, combat gates and native Phase 4 transition. */
const fs=require('fs'),assert=require('assert'),crypto=require('crypto');
const hash=s=>crypto.createHash('sha256').update(s.replace(/\r/g,'')).digest('hex');
const root='src/main/java/com/bich/shenron/';
function method(source,name){const m=new RegExp('(?:public|private|protected) (?:static )?(?:final )?[\\w<>]+ '+name+'\\(').exec(source);assert(m,name);const open=source.indexOf('{',m.index);let d=0;for(let i=open;i<source.length;i++){if(source[i]==='{')d++;if(source[i]==='}'&&--d===0)return source.slice(m.index,i+1);}throw Error(name);}
const files={
 'combat/ShenronPhase5Rules.java':'ebd311ce4be4f45766d5ff2eac57559dc9b544eb6764516cf6910806013c4331',
 'client/animation/ShenronPhase5Pose.java':'c646cb0831000792321fe9827c37089b0c8c12e2cd849d0b0781f37c82f0f7ce',
 'client/animation/LindverFarewellPose.java':'53376a4d7e70d6b9731f1a400bf2c116befeb9df37663ef938d8429a8f3f81e2'
};
for(const [file,expected]of Object.entries(files))assert.equal(hash(fs.readFileSync(root+file,'utf8')),expected,file);
const entity=fs.readFileSync(root+'entity/ShenronBossEntity.java','utf8');
const methods={
 tickPhaseFiveAwakening:'85f1b3ccf534188e29454f668f76bdcf36a54cf1b55205c20e549aee8482b738',
 enterPhaseFourInsteadOfDying:'790e4fd1af113fa83353e5126359b4ab8b0d9768854bf82b6e40828a0409d043',
 tickPhaseFour:'db9ac8f0ac85b079761a119fac32a09d4090502d730ea83548a974124c2acb20',
 onLindverKilled:'040124926d008cc45e7c8d94dcb05558b907700d6c621ef8339d0db05f9b4a45',
 canUseFullPhase5Skills:'8cdd5f3790dd51f893f20569b7126f5abb57e64752f697f47f05e4c1923ac719'
};
for(const [name,expected]of Object.entries(methods))assert.equal(hash(method(entity,name)),expected,name);
assert(entity.includes('PHASE_FIVE_MAX_HEALTH = 6400.0F')&&entity.includes('PHASE_FIVE_MAX_SHIELD = 64000.0F'));
console.log('PASS: complete Phase5Rules and 34/80-bone pose tables unchanged; exact 400t handoff, combat gate, native Phase4 lifecycle and death receipt preserved.');
