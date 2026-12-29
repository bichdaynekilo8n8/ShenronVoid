/* Extract the EXISTING polearm. Translation only: UVs, proportions and cubes stay intact. */
const fs=require('node:fs'),path=require('node:path');
const base='src/main/resources/assets/shenronvoid/';
const geo=JSON.parse(fs.readFileSync(base+'geo/entity/lindver.geo.json'))['minecraft:geometry'][0];
const source=geo.bones.find(b=>b.name==='Weapen');if(!source)throw Error('Lindver Weapen missing');
const names=new Set([source.name]);let changed=true;
while(changed){changed=false;for(const b of geo.bones)if(names.has(b.parent)&&!names.has(b.name)){names.add(b.name);changed=true;}}
const grip=source.pivot,shift=v=>v.map((x,i)=>x-grip[i]);
const bones=structuredClone(geo.bones.filter(b=>names.has(b.name)));
for(const b of bones){b.pivot=shift(b.pivot);if(b.name===source.name)delete b.parent;
 for(const cube of b.cubes||[]){cube.origin=shift(cube.origin);if(cube.pivot)cube.pivot=shift(cube.pivot);}}
const math=require('./animation_math.cjs'),rig=new Map(bones.map(b=>[b.name,b]));
const frame=math.frame(rig,{},0);let vertices=[];
for(const b of bones)for(const cube of b.cubes||[])vertices.push(...math.vertices(b.name,cube,frame.world));
const min=[0,1,2].map(i=>Math.min(...vertices.map(v=>v[i]))),max=[0,1,2].map(i=>Math.max(...vertices.map(v=>v[i])));
const description={...geo.description,identifier:'geometry.shenronvoid.lindver_weapon',
 visible_bounds_width:16,visible_bounds_height:24,visible_bounds_offset:[0,4,0]};
fs.writeFileSync(base+'geo/entity/lindver_weapon.geo.json',JSON.stringify({format_version:'1.12.0','minecraft:geometry':[{description,bones}]},null,2)+'\n');
fs.writeFileSync(base+'animations/entity/lindver_weapon.animation.json',JSON.stringify({format_version:'1.8.0',animations:{}},null,2)+'\n');
const meta={source:'geo/entity/lindver.geo.json',root:source.name,gripBone:'BladeLocator',texture:'textures/entity/lindver.png',
 grip,modelBounds:{min,max},nativeTip:max[1]/16,nativeHeel:-min[1]/16,bones:bones.length,cubes:bones.reduce((s,b)=>s+(b.cubes?.length||0),0)};
fs.mkdirSync(base+'lindver',{recursive:true});fs.writeFileSync(base+'lindver/weapon.json',JSON.stringify(meta,null,2)+'\n');
console.log(JSON.stringify(meta));
