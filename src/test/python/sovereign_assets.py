"""Validate complete supplied resources, authored rig bindings and cinematic side-effect boundaries."""
from pathlib import Path
import json,re,math,hashlib
from PIL import Image
ROOT=Path(__file__).resolve().parents[3];RES=ROOT/'src/main/resources';ASSETS=RES/'assets/shenronvoid';JAVA=ROOT/'src/main/java/com/bich/shenron'
files=list(RES.rglob('*.json'))
for p in files:json.loads(p.read_text(encoding='utf-8'))
for p in RES.rglob('*.png'):
 with Image.open(p) as im:im.verify()
for geo,anim,clip,length in [
 ('shenron_sovereign','shenron_phase1','animation.shenron.phase5_awaken',20),
 ('lindver','lindver','animation.lindver.phase4_farewell',3)]:
 g=json.loads((ASSETS/f'geo/entity/{geo}.geo.json').read_text())['minecraft:geometry'][0]
 bones={b['name']:b for b in g['bones']};assert len(bones)==len(g['bones'])
 for b in bones.values():
  seen=set();at=b
  while 'parent' in at:
   assert at['parent'] in bones and at['name'] not in seen
   seen.add(at['name']);at=bones[at['parent']]
 a=json.loads((ASSETS/f'animations/entity/{anim}.animation.json').read_text())['animations'][clip]
 assert a['animation_length']==length and set(a['bones'])<=bones.keys()
 for name,tracks in a['bones'].items():
  for channel,tr in tracks.items():
   assert isinstance(tr,dict)
   ts=sorted(map(float,tr));assert ts[0]==0 and ts[-1]==length
   for k,v in tr.items():
    vec=v['vector'];assert len(vec)==3 and all(math.isfinite(x) for x in vec)
    if channel=='scale':assert all(x>0 for x in vec)
# The new ritual has no combat/world side-effect API calls.
server=(JAVA/'combat/ShenronPhase5Ritual.java').read_text()
server=re.sub(r'/\*.*?\*/|//[^\n]*','',server,flags=re.S)
for forbidden in ['.hurt(','.explode(','.setBlock(','.setWeatherParameters(','.setDayTime(','.addFreshEntity(','.knockback(','.setDeltaMovement(']:
 assert forbidden not in server,forbidden
entity=(JAVA/'entity/ShenronBossEntity.java').read_text()
assert 'ShenronPhase5AnchorX' in entity and 'ShenronPhase5AnchorZ' in entity and 'ShenronPhase5Facing' in entity
assert 'ShenronPhase5AwakeningRemaining' in entity
assert 'PHASE_FIVE_MAX_HEALTH = 6400.0F' in entity and 'PHASE_FIVE_MAX_SHIELD = 64000.0F' in entity
for p in [JAVA/'combat/ShenronPhase5Ritual.java',JAVA/'combat/ShenronPhase5Rules.java']:
 assert 'import net.minecraft.client.' not in p.read_text()
manifest=json.loads((ASSETS/'sounds.json').read_text())
for name in ['fracture','rebirth','heartbeat','armor_lock','charge','release']:
 key='sovereign_'+name
 assert key in manifest and (ASSETS/f'sounds/ritual/{key}.ogg').is_file()
# Atlas UVs for all new cubes must stay inside 128x128.
g=json.loads((ASSETS/'geo/entity/shenron_sovereign.geo.json').read_text())['minecraft:geometry'][0]
for b in g['bones']:
 if not b['name'].startswith('sovereign'):continue
 for cube in b.get('cubes',[]):
  for face in cube['uv'].values():
   for start,size in zip(face['uv'],face['uv_size']):assert 0<=start<=start+size<=128
print(f'PASS: {len(files)} JSON resources, all PNG assets, both rig/clip bindings, audio paths and harmless server FX')
