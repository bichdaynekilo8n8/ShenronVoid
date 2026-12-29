/* Gameplay adapters use existing action durations. No damage/cooldown/AI edits. */
const {sourceClips,rig,resources,root,write,read}=require('./import_lindver_animations.cjs');
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const archive=path.join(__dirname,'lindver-source');
const target=path.join(resources,'animations/entity/lindver.animation.json');
const timing=read(path.join(archive,'gameplay-timing.json'));
// These existing synchronized/procedural poses require visual authoring before replacement.
const retainedFile=path.join(archive,'retained-gameplay.json');
if(!fs.existsSync(retainedFile))write(retainedFile,Object.fromEntries(Object.entries(read(target).animations)
  .filter(([n])=>/\.wings_|\.phase4_|\.wing_parry$/.test(n))));
const retained=read(retainedFile), output={...retained}, mappings=[];
const map={
 idle:'main/idle',walk:'main/walk',run:'main/run',fly:'main/fly',death:'main/death',
 spear_attack:'main/hold_sword_attack_1',claw_1:'main/hold_sword_attack_1',claw_2:'main/hold_sword_attack_2',
 claw_3:'main/hold_sword_attack_3',claw_4:'main/hold_sword_fall_attack',impale:'main/hold_sword_attack_3',
 power_buff:'main/hold_sword_attack_1_reset',air_slash:'main/hold_sword_attack_2',dragon_charge:'main/hold_sword_idle',
 dragon_release:'main/hold_sword_attack_3_reset',shadow_vanish:'main/hold_sword_idle',
 chain_dash_long:'main/hold_sword_attack_1',chain_dash_cross:'main/hold_sword_attack_2',chain_dive:'main/hold_sword_fall_attack',
 storm_rise:'main/jump_up',storm_hover:'main/fly',falling_charge:'main/hold_sword_idle',falling_release:'main/hold_sword_attack_3_reset',
 dive_flight:'main/hold_sword_fly',dive_strike:'main/hold_sword_fall_attack',dive_land:'main/hold_sword_attack_3_reset',
 frenzy_one:'main/hold_sword_attack_1',frenzy_two:'main/hold_sword_attack_2',frenzy_three:'main/hold_sword_attack_3',
 frenzy_pounce:'main/hold_sword_fall_attack',frenzy_land:'main/hold_sword_attack_3_reset',
 trap_step:'main/hold_sword_walk',trap_decoy:'main/hold_sword_idle',barrage_rise:'main/jump_up',
 barrage_hover:'main/hold_sword_idle',barrage_dive:'main/hold_sword_fall_attack',barrage_land:'main/hold_sword_attack_3_reset',
 impale_rush:'main/hold_sword_attack_1',impale_hold:'main/hold_sword_idle',impale_throw:'main/hold_sword_attack_3',
 aerial_orbit:'main/hold_sword_fly',aerial_dash:'main/hold_sword_fly',aerial_shot:'main/hold_sword_idle',aerial_land:'main/hold_sword_attack_3_reset',
 ultimate_charge:'main/hold_sword_attack_1_reset',ultimate_fire:'main/hold_sword_idle'
};
const clone=x=>JSON.parse(JSON.stringify(x));
function vectors(track,fn) {
 if(Array.isArray(track))return fn(track);
 return Object.fromEntries(Object.entries(track).map(([k,v])=>[k,
  ['vector','pre','post'].includes(k)?fn(v):typeof v==='object'?vectors(v,fn):v]));
}
function retime(track,ratio,duration) {
 if(Array.isArray(track)||track.vector)return clone(track);
 return Object.fromEntries(Object.entries(track).map(([t,v])=>[Math.min(duration,Number(t)*ratio).toFixed(7),clone(v)]));
}
function continuous(track,loop,length,rotation) {
 if(Array.isArray(track))return rotation?track.map(x=>((x+180)%360+360)%360-180):track;
 let previous;
 // Unwrap equivalent Euler representations to avoid a 360-degree reset between adjacent frames.
 let result=vectors(track,v=>{
   if(!rotation)return v;
   const out=v.map((x,i)=>previous?x+360*Math.round((previous[i]-x)/360):((x+180)%360+360)%360-180);
   previous=out;return out;
 });
 if(loop) {
   const keys=Object.keys(result),at=v=>Array.isArray(v)?v:v.post||v.vector||v.pre;
   const start=at(result[keys[0]]),end=at(result[keys.at(-1)]);
   result=Object.fromEntries(keys.map(k=>[k,vectors(result[k],v=>v.map((x,i)=>x-(end[i]-start[i])*Number(k)/length))]));
   result[length.toFixed(7)]=clone(start);
 }
 return result;
}
for(const [short,source]of Object.entries(map)) {
 const name='animation.lindver.'+short, duration=timing[name];assert(duration,name);
 const selected=sourceClips.get(source);assert(selected,source);
 const src=selected.clip;assert(Object.keys(src.bones).length,source);
 // A complete baseline prevents missing channels retaining the preceding action pose.
 const baseline=sourceClips.get('main/idle').clip;
 const bones={};
 for(const [bone,b]of rig) {
  // Existing continuous flight controller owns all wing bones; custom model owns look/tail correction joints.
  if(/^(Left_Wing|Right_Wing)/.test(bone)||bone.endsWith('_Dynamics')||['Root_Molang','Head_Molang'].includes(bone))continue;
  bones[bone]={rotation:[0,0,0],position:[0,0,0],scale:[1,1,1]};
  for(const [channel,track]of Object.entries(baseline.bones[bone]||{})) {
   const first=Array.isArray(track)?track:Object.values(track)[0];
   bones[bone][channel]=clone(Array.isArray(first)?first:first.post||first.vector||first.pre);
  }
  for(const [channel,track]of Object.entries(src.bones[bone]||{}))
   bones[bone][channel]=retime(track,duration.animation_length/(src.animation_length||duration.animation_length),duration.animation_length);
  // Authored body shifts become bounded local balance, never extra travel beside the server hitbox.
  if(['Root','AllBody_Molang','AllBody'].includes(bone)) {
   bones[bone].position=vectors(bones[bone].position,v=>[0,Math.max(-1,Math.min(1,v[1])),0]);
   bones[bone].rotation=vectors(bones[bone].rotation,v=>v.map((x,i)=>Math.max(-[35,65,25][i],Math.min([35,65,25][i],x))));
   bones[bone].scale=[1,1,1];
  }
  if(bone.startsWith('Tail'))bones[bone].rotation=vectors(bones[bone].rotation,v=>v.map(x=>Math.max(-25,Math.min(25,x))));
  if(bone==='Head'||bone==='AllHead')bones[bone].rotation=vectors(bones[bone].rotation,v=>v.map((x,i)=>Math.max(-[35,55,25][i],Math.min([35,55,25][i],x))));
  // Never allow YSM's visibility/size switches to remove the Lindver body or weapon.
  bones[bone].scale=[1,1,1];
  for(const channel of ['rotation','position'])bones[bone][channel]=continuous(
    bones[bone][channel],duration.loop===true,duration.animation_length,channel==='rotation');
 }
 output[name]={...duration,bones};
 mappings.push({state:short,animation:name,source: selected.entry.id,sourceName:source,
  seconds:duration.animation_length,sourceStatus:selected.entry.status,visualVerification:false,
  limitations:['Contact timing and collision require client review','Root/head/tail excursions bounded; YSM events not executed']});
}
for(const name of Object.keys(retained))mappings.push({state:name.split('.').at(-1),animation:name,
 source:null,seconds:retained[name].animation_length,retained:true,visualVerification:false,
 limitations:['Existing synchronized/procedural pose retained; source replacement incomplete']});
assert.equal(Object.keys(output).length,Object.keys(timing).length);
write(target,{format_version:'1.8.0',animations:output});
write(path.join(resources,'lindver/gameplay-animation-mapping.json'),mappings);
const rows=mappings.map(m=>`| ${m.state} | ${m.sourceName||'RETAINED (incomplete)'} | ${m.seconds} |`);
fs.writeFileSync(path.join(root,'docs/LINDVER_GAMEPLAY_MAPPING.md'),
 '# Lindver source animation adapters\n\nGenerated by tools/retarget_lindver_gameplay.cjs. Visual acceptance is pending.\n\n'+
 '| State / skill pose | Source | Seconds |\n|---|---|---|\n'+rows.join('\n')+'\n\n'+
 'Death Mark is a passive attached to confirmed impacts, not a separate cast. Rage is a server resource with an existing particle aura. Neither has a new independent animation trigger. Ultimate charge keeps 5 seconds (100 ticks); fire remains a looping pose during the existing 60 tick server phase. No new recovery phase has been added.\n');
console.log(`Gameplay source adapters: ${Object.keys(map).length}; retained: ${Object.keys(retained).length}`);
