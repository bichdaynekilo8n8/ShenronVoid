"""Validate shipped rig and evaluate every scalar in every Lindver animation, including Molang."""
import ast,json,math,re,functools
from pathlib import Path
ROOT=Path(__file__).resolve().parents[3]
RES=ROOT/'src/main/resources/assets/shenronvoid'
clips=json.loads((RES/'animations/entity/lindver.animation.json').read_text())['animations']
bones=json.loads((RES/'geo/entity/lindver.geo.json').read_text())['minecraft:geometry'][0]['bones']
rig={b['name']:b for b in bones}
assert len(rig)==len(bones),'duplicate bone'
for bone in bones:
 seen=set();node=bone
 while 'parent' in node:
  assert node['parent'] in rig,'missing parent'
  assert node['name'] not in seen,'rig cycle'
  seen.add(node['name']);node=rig[node['parent']]
for name in ['Tail']+['Tail'+str(i) for i in range(2,12)]:
 b=rig[name+'_Dynamics'];assert rig[name]['parent']==b['name']
 assert b['pivot']==rig[name]['pivot'] and not b.get('cubes'),'correction joint alters bind shape'

@functools.lru_cache(maxsize=None)
def prepare(value):
 if isinstance(value,(int,float)):return None
 s=value.replace('query.lindver_flight_time','life').replace('query.life_time','life').replace('query.anim_time','time')
 s=s.replace('math.sin','sin').replace('math.cos','cos').replace('math.clamp','clamp')
 tree=ast.parse(s,mode='eval')
 for node in ast.walk(tree):
  assert isinstance(node,(ast.Expression,ast.BinOp,ast.UnaryOp,ast.Add,ast.Sub,ast.Mult,ast.Div,ast.USub,ast.UAdd,ast.Constant,ast.Call,ast.Name,ast.Load)),type(node)
  if isinstance(node,ast.Name):assert node.id in ['life','time','sin','cos','clamp'],node.id
 return compile(tree,'<molang-fixture>','eval')
def evaluate(value,life,time):
 code=prepare(value)
 if code is None:return value
 return eval(code,{'__builtins__':{}},{'life':life,'time':time,'sin':lambda d:math.sin(math.radians(d)),'cos':lambda d:math.cos(math.radians(d)),'clamp':lambda v,a,b:max(a,min(b,v))})
count=expressions=0
for name,clip in clips.items():
 assert clip['animation_length']>0
 assert set(clip['bones'])<=rig.keys(),name
 for bone,tracks in clip['bones'].items():
  for channel,track in tracks.items():
   if isinstance(track,dict):
    keys=sorted(track,key=float);assert float(keys[0])>=0
    assert float(keys[-1])<=clip['animation_length']+.0001,(name,bone)
    vectors=list(track.values())
   else:vectors=[track]
   for vector in vectors:
    # GeckoLib/Blockbench permits keyed frames with a vector and easing metadata.
    if isinstance(vector,dict):
     assert set(vector)<= {'vector','pre','post','easing','easingArgs','lerp_mode'},(name,bone,channel)
     values=[vector[key] for key in ('vector','pre','post') if key in vector]
     assert values,(name,bone,channel)
    else:values=[vector]
    for point in values:
     assert isinstance(point,list) and len(point)==3,(name,bone,channel)
     for value in point:
      if isinstance(value,str):expressions+=1
      for life,time in [(0,0),(.27,.17),(11.73,clip['animation_length']),(100000.43,.25)]:
       number=evaluate(value,life,time)
       assert math.isfinite(number),(name,bone,channel)
       if channel=='scale':assert number>0 if '.wings_' in name else number>=0,(name,bone,number)
      count+=1
for mode in ['climb','hover','cruise','dive','brake','glide']:
 c=clips['animation.lindver.wings_'+mode];assert len(c['bones'])==54
 for bone,tr in c['bones'].items():
  assert bone.startswith(('Left_Wing','Right_Wing'))
  for expr in tr['rotation']:
   assert 'query.life_time' not in str(expr)
   # Changing controllers/local clip time never restarts this wing phase.
   assert evaluate(expr,5.37,0)==evaluate(expr,5.37,.85)
   assert abs(evaluate(expr,2.4,.7)-evaluate(expr,3.6,.1))<1e-6
  if bone.startswith('Left_Wing'):
   right=c['bones'][bone.replace('Left_Wing','Right_Wing',1)]['rotation']
   a=[evaluate(v,17.23,.4) for v in tr['rotation']];b=[evaluate(v,17.23,.4) for v in right]
   assert max(abs(a[0]-b[0]),abs(a[1]+b[1]),abs(a[2]+b[2]))<.001,(mode,bone,'mirror')
for name in ('fly','aerial_orbit'):
 clip=clips['animation.lindver.'+name]
 assert clip.get('loop') is True
 assert not any(b.startswith(('Left_Wing','Right_Wing')) for b in clip['bones']),name
 for bone in ('Root','AllBody','UpBody','UpperBody','Wings'):
  assert not any(isinstance(v,dict) for v in clip['bones'][bone].values()),(name,bone,'independent body cycle')
for name in ('idle','fly','aerial_orbit'):
 for tail_bone in ['Tail']+['Tail'+str(i) for i in range(2,12)]:
  assert isinstance(clips['animation.lindver.'+name]['bones'][tail_bone]['rotation'],list),(name,tail_bone)
for trans,loop in [('takeoff','climb'),('land','brake')]:
 clip=clips['animation.lindver.wings_'+trans]
 for bone,tr in clip['bones'].items():
  keys=sorted(tr['rotation'],key=float)
  key,rest_key=(keys[-1],keys[0]) if trans=='takeoff' else (keys[0],keys[-1])
  rest=clips['animation.lindver.idle']['bones'].get(bone,{}).get('rotation',[0,0,0])
  for life in [0,.17,19.64,10000.31]:
   a=[evaluate(v,life,float(key)) for v in tr['rotation'][key]]
   b=[evaluate(v,life,float(key)) for v in clips['animation.lindver.wings_'+loop]['bones'][bone]['rotation']]
   assert max(abs(x-y) for x,y in zip(a,b))<1e-4,(trans,bone,'handoff')
   c=[evaluate(v,life,float(rest_key)) for v in tr['rotation'][rest_key]]
   assert max(abs(x-y) for x,y in zip(c,rest))<1e-4,(trans,bone,'folded pose')
for name in ['walk','run']:
 for bone,tr in clips['animation.lindver.'+name]['bones'].items():
  for track in tr.values():
   if isinstance(track,dict):
    keys=sorted(track,key=float);assert track[keys[0]]==track[keys[-1]],(name,bone,'loop seam')

tail=[rig[name] for name in ['Tail']+['Tail'+str(i) for i in range(2,12)]]
sections=[bone['cubes'][1 if i==0 else 0] for i,bone in enumerate(tail)]
for i in range(1,len(tail)):
 a,b=sections[i-1:i+1]
 assert a['size'][0]>b['size'][0],(tail[i]['name'],'taper')
 hinge=tail[i]['pivot'][2]
 assert b['origin'][2]<hinge<a['origin'][2]+a['size'][2],(tail[i]['name'],'hinge overlap')
print(f'PASS: {len(clips)} clips, {len(rig)} bones, {count} finite scalars, {expressions} Molang expressions; mirrored flight, airborne/folded handoffs, tapered overlapping tail and closed walk/run seams.')
