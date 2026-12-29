/* Offline GeckoLib 4 transform convention. No rendering/gameplay dependencies. */
const I=()=>[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1];
function mul(a,b){const c=new Array(16).fill(0);for(let r=0;r<4;r++)for(let k=0;k<4;k++)for(let col=0;col<4;col++)c[r*4+col]+=a[r*4+k]*b[k*4+col];return c;}
function translate(v){const m=I();m[3]=v[0];m[7]=v[1];m[11]=v[2];return m;}
function transform(m,v){return [0,1,2].map(r=>m[r*4]*v[0]+m[r*4+1]*v[1]+m[r*4+2]*v[2]+m[r*4+3]);}
function rotation(deg){const [x,y,z]=deg.map((a,i)=>a*Math.PI/180*(i<2?-1:1)),cx=Math.cos(x),sx=Math.sin(x),cy=Math.cos(y),sy=Math.sin(y),cz=Math.cos(z),sz=Math.sin(z);return [cz*cy,cz*sy*sx-sz*cx,cz*sy*cx+sz*sx,0,sz*cy,sz*sy*sx+cz*cx,sz*sy*cx-cz*sx,0,-sy,cy*sx,cy*cx,0,0,0,0,1];}
function ease(name,u){
 name=(name||'linear').toLowerCase();
 const pow={quad:2,cubic:3,quart:4,quint:5};
 if(name==='linear')return u;
 if(name==='easeinoutsine')return (1-Math.cos(Math.PI*u))/2;
 if(name==='easeinsine')return 1-Math.cos(u*Math.PI/2);
 if(name==='easeoutsine')return Math.sin(u*Math.PI/2);
 const match=name.match(/^ease(inout|in|out)(quad|cubic|quart|quint)$/);
 if(!match)throw Error('Unsupported easing '+name);
 const n=pow[match[2]];
 if(match[1]==='in')return u**n;
 if(match[1]==='out')return 1-(1-u)**n;
 return u<.5?(2*u)**n/2:1-(2-2*u)**n/2;
}
const expressions=new Map();
function expression(value){
 if(typeof value==='number')return value;
 if(expressions.has(value))return expressions.get(value);
 // Only the arithmetic/sin/cos/clamp subset present in the wing assets.
 const stripped=value.replace(/query\.(?:anim_time|life_time|lindver_flight_time)|math\.(?:sin|cos|clamp)/g,'');
 if(!/^[\d\s.,()+*/\-eE]+$/.test(stripped))throw Error('Unsupported Molang '+value);
 const code=value.replace(/query\.anim_time/g,'t').replace(/query\.life_time/g,'l')
  .replace(/query\.lindver_flight_time/g,'flight').replace(/math\.sin/g,'sin')
  .replace(/math\.cos/g,'cos').replace(/math\.clamp/g,'clamp');
 const run=new Function('t','l','flight','sin','cos','clamp','return ('+code+');');
 const fn=(t,l,flight)=>run(t,l,flight,x=>Math.sin(x*Math.PI/180),x=>Math.cos(x*Math.PI/180),(x,a,b)=>Math.max(a,Math.min(b,x)));
 expressions.set(value,fn);return fn;
}
function prepare(clip){
 const tracks={};
 for(const [bone,channels]of Object.entries(clip.bones||{})) {
  tracks[bone]={};
  for(const [channel,tr]of Object.entries(channels))if(['rotation','position','scale'].includes(channel)) {
   tracks[bone][channel]=Array.isArray(tr)?[[0,tr,'linear']]:Object.entries(tr).map(([t,k])=>[Number(t),Array.isArray(k)?k:k.vector||k.post,k.easing]).sort((a,b)=>a[0]-b[0]);
   for(const key of tracks[bone][channel])key[1]=key[1].map(expression);
  }
 }
 return tracks;
}
function sample(track,t,defaultValue,lifeTime=t,flightTime=lifeTime){
 if(!track)return defaultValue;
 const evaluate=v=>v.map(x=>typeof x==='function'?x(t,lifeTime,flightTime):x);
 if(t<=track[0][0])return evaluate(track[0][1]);
 if(t>=track.at(-1)[0])return evaluate(track.at(-1)[1]);
 let lo=0,hi=track.length-1;while(hi-lo>1){let mid=(lo+hi)>>1;if(track[mid][0]<=t)lo=mid;else hi=mid;}
 const [ta,a]=track[lo],[tb,b,easing]=track[hi],f=ease(easing,(t-ta)/(tb-ta));
 const av=evaluate(a),bv=evaluate(b);
 return av.map((v,i)=>v+(bv[i]-v)*f);
}
function frame(rig,tracks,time,lifeTime=time){
 const world=new Map(),joints=new Map();
 function bone(name){
  if(world.has(name))return world.get(name);
  const b=rig.get(name),tr=tracks[name]||{},pivot=(b.pivot||[0,0,0]).map((v,i)=>i===0?-v:v);
  const angles=sample(tr.rotation,time,[0,0,0],lifeTime).map((v,i)=>v+(b.rotation?.[i]||0));
  const pos=sample(tr.position,time,[0,0,0],lifeTime).map((v,i)=>i===0?-v:v),scale=sample(tr.scale,time,[1,1,1],lifeTime);
  let m=mul(mul(translate(pos),translate(pivot)),rotation(angles));
  const sm=I();sm[0]=scale[0];sm[5]=scale[1];sm[10]=scale[2];m=mul(mul(m,sm),translate(pivot.map(v=>-v)));
  if(b.parent)m=mul(bone(b.parent),m);
  world.set(name,m);joints.set(name,transform(m,pivot));return m;
 }
 for(const name of rig.keys())bone(name);
 return {world,joints};
}
function vertices(bone,cube,world){
 let m=world.get(bone);if(cube.rotation){const p=(cube.pivot||[0,0,0]).map((v,i)=>i===0?-v:v);m=mul(m,mul(mul(translate(p),rotation(cube.rotation)),translate(p.map(v=>-v))));}
 const inflate=cube.inflate||0;
 return Array.from({length:8},(_,i)=>transform(m,cube.origin.map((v,a)=>(v-inflate+((i>>a)&1)*(cube.size[a]+2*inflate))*(a===0?-1:1))));
}
// Separating-axis test for transformed cube pairs; contact alone is permitted.
function intersects(a,b,margin=.05){
 const sub=(a,b)=>a.map((v,i)=>v-b[i]),dot=(a,b)=>a.reduce((s,v,i)=>s+v*b[i],0);
 const cross=(a,b)=>[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]];
 const ea=[1,2,4].map(i=>sub(a[i],a[0])),eb=[1,2,4].map(i=>sub(b[i],b[0]));
 const axes=[...ea,...eb,...ea.flatMap(x=>eb.map(y=>cross(x,y)))];
 for(let axis of axes){const length=Math.hypot(...axis);if(length<1e-8)continue;axis=axis.map(v=>v/length);const pa=a.map(v=>dot(v,axis)),pb=b.map(v=>dot(v,axis));if(Math.min(Math.max(...pa),Math.max(...pb))-Math.max(Math.min(...pa),Math.min(...pb))<=margin)return false;}
 return true;
}
module.exports={prepare,sample,frame,vertices,intersects,ease,mul,rotation,transform};
