"""Rebuild the two authored clips, matching absolute-time Java pose tables and Phase-5 rig.
Uses only the supplied models. Run from any directory. Java tables are generated, not a second animation design.
"""
from pathlib import Path
import json, math, copy
ROOT=Path(__file__).resolve().parents[1]
RES=ROOT/'src/main/resources/assets/shenronvoid'
JAVA=ROOT/'src/main/java/com/bich/shenron/client/animation'
def read(p):return json.loads((RES/p).read_text())
def write(p,j):(RES/p).write_text(json.dumps(j,ensure_ascii=False,indent=2)+'\n')
def smooth(x):
 x=max(0,min(1,x));return x*x*x*(x*(x*6-15)+10)
def mix(a,b,f):return [round(x+(y-x)*f,5) for x,y in zip(a,b)]
# Exact Bedrock local rotations: positive knee bends, independent asymmetric arms.
times=[0,60,80,100,110,126,140,152,160,170,180,190,200,210,216,220,236,248,280,300,320,352,376,380,386,392,400]
body_names=['root','pelvis','waist','body','chest','neck','head','jaw','right_shoulder','left_shoulder','right_arm','left_arm','right_elbow','left_elbow','right_forearm','left_forearm','right_wrist','left_wrist','right_hand','left_hand','right_hip','left_hip','right_leg','left_leg','right_knee','left_knee','right_lower_leg','left_lower_leg','right_ankle','left_ankle','right_foot','left_foot','right_toe','left_toe']
zero={b:[0,0,0] for b in body_names}
kneel=copy.deepcopy(zero);kneel.update({'pelvis':[0,0,-2], 'waist':[32,-2,0], 'body':[32,0,0], 'chest':[16,0,0], 'neck':[-35,0,0], 'head':[20,0,-3], 'right_leg':[-78,0,-5], 'right_knee':[116,0,0], 'right_ankle':[-38,0,0], 'left_leg':[47,0,4], 'left_knee':[43,0,0], 'left_ankle':[-85,0,0], 'right_arm':[-103.213,0,-46.461], 'right_elbow':[106.466,0,0], 'right_wrist':[-12,0,4], 'left_arm':[-78,4,-6], 'left_elbow':[4,0,0], 'left_wrist':[-6,0,-6]})
# Right hand rests on the raised knee; left hand supports the body on the ground.
core=copy.deepcopy(kneel);core.update({'head':[-8,0,0],'chest':[16,0,0]})
stand=copy.deepcopy(zero);stand.update({'body':[-3,0,0],'chest':[-3,0,0],'head':[-6,0,0], 'right_arm':[-14,-8,22],'left_arm':[-12,8,-22], 'right_elbow':[14,0,0],'left_elbow':[16,0,0],'right_leg':[0,0,-3],'left_leg':[0,0,3]})
spread=copy.deepcopy(stand);spread.update({'body':[-4,0,0],'head':[-10,0,0], 'right_arm':[-10,-8,72],'left_arm':[-10,8,-72], 'right_elbow':[12,0,0],'left_elbow':[12,0,0], 'right_wrist':[-8,-12,10], 'left_wrist':[-8,12,-10], 'right_leg':[5,0,2],'left_leg':[4,0,-2], 'right_knee':[16,0,0],'left_knee':[20,0,0], 'right_ankle':[-10,0,0],'left_ankle':[-12,0,0]})
compress=copy.deepcopy(spread);compress.update({'body':[6,0,0],'chest':[5,0,0],'head':[18,0,0],'right_arm':[-78,-12,28],'left_arm':[-72,12,-32],'right_elbow':[92,0,0],'left_elbow':[100,0,0],'right_wrist':[-10,-8,4],'left_wrist':[-12,8,-4]})
release=copy.deepcopy(spread);release.update({'body':[-9,0,0],'chest':[-5,0,0],'head':[-4,0,0],'right_arm':[-4,-8,84],'left_arm':[-4,8,-84],'right_elbow':[5,0,0],'left_elbow':[5,0,0]})
hover_clip=read('animations/entity/shenron_phase1.animation.json')['animations']['animation.shenron.hover']
hover=copy.deepcopy(zero)
for b,tr in hover_clip['bones'].items():
 if 'rotation' in tr:
  v=tr['rotation'];hover[b]=(list(v.values())[0]['vector'] if isinstance(v,dict) else v)
poses=[];positions=[]
for t in times:
 if t<=100:p=copy.deepcopy(kneel);root_y=-4.9
 elif t<=160:
  f=smooth((t-100)/60);p={b:mix(kneel[b],core[b],f) for b in body_names};root_y=-4.9
 elif t<=220:p=copy.deepcopy(core);root_y=-4.9
 elif t<=248:
  f=smooth((t-220)/28);p={b:mix(core[b],stand[b],f) for b in body_names};root_y=-4.9*(1-f)+2.0*math.sin(math.pi*f)
 elif t<=300:
  f=smooth((t-248)/52);p={b:mix(stand[b],spread[b],f) for b in body_names};root_y=0
 elif t<=376:
  f=smooth((t-300)/76);p={b:mix(spread[b],compress[b],f) for b in body_names};root_y=0
 elif t<=380:p=copy.deepcopy(compress);root_y=0
 elif t<=386:
  f=smooth((t-380)/6);p={b:mix(compress[b],release[b],f) for b in body_names};root_y=0
 elif t<=392:p=copy.deepcopy(release);root_y=0
 else:
  f=smooth((t-392)/8);p={b:mix(release[b],hover[b],f) for b in body_names};root_y=0
 # Gentle exhausted breathing, with compensating support-arm motion.
 breath=.65*math.sin((t-60)*.1)*smooth((t-60)/20)*(1-smooth((t-200)/20))
 p['chest'][0]+=breath;p['head'][0]-=.6*breath
 p['left_arm'][0]-=breath;p['right_arm'][0]-=.3*breath
 root_y += .8*smooth((t-220)/12)*(1-smooth((t-248)/32))
 poses.append(p);positions.append({'root':[0,root_y,0]})

def export(name,clip_name,times,poses,positions,scales,resource):
 names=list(dict.fromkeys([b for p in poses for b in p]+[b for p in positions for b in p]+[b for p in scales for b in p]))
 clip={'animation_length':times[-1]/20,'loop':'hold_on_last_frame','bones':{}}
 for b in names:
  tracks={}
  for channel,data,default in [('rotation',poses,[0,0,0]),('position',positions,[0,0,0]),('scale',scales,[1,1,1])]:
   if not any(b in p for p in data):continue
   tracks[channel]={str(round(t/20,3)): {'vector':p.get(b,default),'easing':'easeinoutquint'} for t,p in zip(times,data)}
  clip['bones'][b]=tracks
 j=read(resource);j['animations'][clip_name]=clip;write(resource,j)
 # Flat bone-major tables reduce Java initializer size and can be unit tested without Minecraft.
 def f(v):
  v=round(v,5)
  return str(v)+'F'
 bind={b['name']:b.get('rotation',[0,0,0]) for b in read('geo/entity/lindver.geo.json')['minecraft:geometry'][0]['bones']} if 'lindver' in resource else {}
 arrays=[]
 for field,data,default in [('ROTATIONS',poses,[0,0,0]),('POSITIONS',positions,[0,0,0]),('SCALES',scales,[1,1,1])]:
  rows=[]
  for b in names:rows.append('        {'+','.join(f(x+(bind.get(b,[0,0,0])[axis] if field=='ROTATIONS' else 0)) for p in data for axis,x in enumerate(p.get(b,default)))+'}')
  arrays.append('    private static final float[][] '+field+' = {\n'+',\n'.join(rows)+'\n    };')
 source='''package com.bich.shenron.client.animation;

/** Generated from the shipped GeckoLib clip by tools/build_void_sovereign_assets.py.
 * Absolute synchronized time restores poses for late tracking and world reloads. */
public final class NAME {
    private NAME() { }
    public static final String[] BONES = NAMES;
    private static final float[] TICKS = TIMES;
TABLES
    public static float rotation(int bone, int axis, float tick) {
        return sample(ROTATIONS, bone, axis, tick) * (axis < 2 ? -1F : 1F) * (float)(Math.PI / 180D);
    }
    public static float position(int bone, int axis, float tick) {
        return sample(POSITIONS, bone, axis, tick) * (axis == 0 ? -1F : 1F);
    }
    public static float scale(int bone, int axis, float tick) { return sample(SCALES, bone, axis, tick); }
    private static float sample(float[][] table, int bone, int axis, float tick) {
        int i = 0;
        while (i < TICKS.length - 2 && tick > TICKS[i + 1]) i++;
        float u = Math.clamp((tick - TICKS[i]) / (TICKS[i + 1] - TICKS[i]), 0F, 1F);
        float f = u < .5F ? 16F * u*u*u*u*u : 1F - (float)Math.pow(2F - 2F*u, 5) / 2F;
        return table[bone][i*3 + axis] * (1F-f) + table[bone][(i+1)*3 + axis] * f;
    }
}
'''.replace('NAMES',json.dumps(names)).replace('NAME',name).replace('TIMES','{'+','.join(f(t) for t in times)+'}').replace('TABLES','\n'.join(arrays))
 # Java initializer list, not a JSON array.
 source=source.replace('= [','= {').replace('];','};')
 (JAVA/(name+'.java')).write_text(source)
export('ShenronPhase5Pose','animation.shenron.phase5_awaken',times,poses,positions,[{} for _ in times],'animations/entity/shenron_phase1.animation.json')

# Farewell uses the actual wing rig and a staged limp tail; no perpetual wing-flight overlay.
resource='animations/entity/lindver.animation.json';anims=read(resource)['animations'];idle=anims['animation.lindver.idle']['bones'];old=anims['animation.lindver.phase4_farewell']['bones']
def first(track,default):
 if track is None:return default
 if isinstance(track,dict):track=list(track.values())[0]
 if isinstance(track,dict):track=track.get('vector',track.get('post',default))
 return [x if isinstance(x,(float,int)) else 0 for x in track]
def last(track,default):
 if track is None:return default
 if isinstance(track,dict):track=list(track.values())[-1]
 if isinstance(track,dict):track=track.get('vector',track.get('post',default))
 return [x if isinstance(x,(float,int)) else 0 for x in track]
lt=[0,8,22,36,48,60];lp=[];lpos=[];ls=[]
for t in lt:
 p={};pos={};scale={}
 for b in sorted(set(old)|{'Tail'+str(i) if i>1 else 'Tail' for i in range(1,12)}):
  if b.startswith('Tail'):
   n=1 if b=='Tail' else int(b[4:]);a=first(idle.get(b,{}).get('rotation'),[0,0,0])
   # Gentle distributed sag, avoiding cumulative 30-degree twists per segment.
   end=[18 if n==1 else -3.0,2.0*math.sin(n*.5),0];f=smooth((t-4-n*.8)/30);p[b]=mix(a,end,f)
  elif 'rotation' in old.get(b,{}):
   a=first(idle.get(b,{}).get('rotation'),[0,0,0]);v=last(old[b]['rotation'],a)
   if b=='LeftLeg':v=[-68,0,-2]
   if b=='LeftLowerLeg':v=[68,0,0]
   if b=='RightLeg':v=[6,0,0]
   if b=='RightLowerLeg':v=[84,0,0]
   if b=='RightFoot':v=[-84,0,0]
   # Wing tips settle after the body, using the sourced folded-wing topology.
   f=smooth((t-(6 if 'Wing' in b else 0))/(32 if 'Wing' in b else 32));p[b]=mix(a,v,f)
  if 'scale' in old.get(b,{}):scale[b]=last(old[b]['scale'],[1,1,1])
  if 'position' in old.get(b,{}):pos[b]=last(old[b]['position'],[0,0,0])
 pos['AllBody']=[0,-8.5*smooth(t/32),0]
 # Keep the spear outside the knees and fade with the same body.
 p['Weapen']=[0,0,-12*smooth(t/24)];pos['Weapen']=[4*smooth(t/24),-1*smooth(t/24),0]
 lp.append(p);lpos.append(pos);ls.append(scale)
export('LindverFarewellPose','animation.lindver.phase4_farewell',lt,lp,lpos,ls,resource)

# Extend the existing rig only for Phase 5. Body UVs and every old bone stay intact.
geo=read('geo/entity/shenron_day19_phase2.geo.json');g=geo['minecraft:geometry'][0];g['description']['identifier']='geometry.shenron_sovereign'
def faces(u,v):return {d:{'uv':[u,v],'uv_size':[3,3]} for d in ['north','south','east','west','up','down']}
g['bones'] += [
 {'name':'sovereign_core','parent':'body','pivot':[0,20,-4.95], 'cubes':[{'origin':[-1.25,18.75,-5.22],'size':[2.5,2.5,.65],'pivot':[0,20,-4.9],'rotation':[0,0,45],'uv':faces(112,112)}]},
 {'name':'sovereign_eye_left','parent':'head','pivot':[2,27.6,-4.04], 'cubes':[{'origin':[1,27.45,-4.08],'size':[2,.32,.08],'uv':faces(117,112)}]},
 {'name':'sovereign_eye_right','parent':'head','pivot':[-2,27.6,-4.04], 'cubes':[{'origin':[-3,27.45,-4.08],'size':[2,.32,.08],'uv':faces(117,112)}]},
 {'name':'sovereign_horn_left','parent':'void_armor_crown','pivot':[3.7,32,0], 'cubes':[{'origin':[3.15,31.2,-.6],'size':[1.15,5.3,1.3],'pivot':[3.7,31.8,0],'rotation':[12,0,-19],'uv':faces(122,112)}]},
 {'name':'sovereign_horn_right','parent':'void_armor_crown','pivot':[-3.7,32,0], 'cubes':[{'origin':[-4.3,31.2,-.6],'size':[1.15,5.3,1.3],'pivot':[-3.7,31.8,0],'rotation':[12,0,19],'uv':faces(122,112)}]}
]
write('geo/entity/shenron_sovereign.geo.json',geo)
print('Generated clips, absolute-time pose tables and Phase-5 geometry.')
