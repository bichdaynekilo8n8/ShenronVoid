from pathlib import Path
import json,math,numpy as np
from scipy.spatial.transform import Rotation
ROOT=Path(__file__).resolve().parents[3];RES=ROOT/'src/main/resources/assets/shenronvoid'
rig={b['name']:b for b in json.loads((RES/'geo/entity/shenron_sovereign.geo.json').read_text())['minecraft:geometry'][0]['bones']}
clip=json.loads((RES/'animations/entity/shenron_phase1.animation.json').read_text())['animations']['animation.shenron.phase5_awaken']['bones']
def smooth(x):
 x=max(0,min(1,x));return x*x*x*(x*(x*6-15)+10)
def val(b,ch,t):
 tr=clip.get(b,{}).get(ch);d=[1,1,1] if ch=='scale' else [0,0,0]
 if tr is None:return np.array(d,float)
 times=sorted(map(float,tr));i=next((k for k in range(len(times)-1) if t<times[k+1]),len(times)-2)
 a,btime=times[i:i+2];f=smooth((t-a)/(btime-a))
 def at(x):return next(v['vector'] for k,v in tr.items() if float(k)==x)
 return np.array(at(a))*(1-f)+np.array(at(btime))*f

def translate(p):
 m=np.eye(4);m[:3,3]=p;return m

def rot(deg):
 x,y,z=np.radians(np.array(deg)*[-1,-1,1]);m=np.eye(4)
 cx,sx,cy,sy,cz,sz=math.cos(x),math.sin(x),math.cos(y),math.sin(y),math.cos(z),math.sin(z)
 m[:3,:3]=np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])@np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])@np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])
 return m

def frame(t):
 cache={}
 def matrix(n):
  if n in cache:return cache[n]
  b=rig[n];p=np.array(b['pivot'])*[-1,1,1]
  m=translate(val(n,'position',t)*[-1,1,1])@translate(p)@rot(val(n,'rotation',t))@translate(-p)
  if 'parent' in b:m=matrix(b['parent'])@m
  cache[n]=m;return m
 result={}
 for name,b in rig.items():
  if name.startswith(('void_armor','sovereign','death_')):continue
  cubes=[]
  for cube in b.get('cubes',[]):
   origin=np.array(cube['origin']);size=np.array(cube['size'])
   vertices=np.array([origin+np.array([x,y,z])*size for x,y,z in [(0,0,0),(1,0,0),(1,1,0),(0,1,0),(0,0,1),(1,0,1),(1,1,1),(0,1,1)]])*[-1,1,1]
   m=matrix(name)
   if cube.get('rotation'):
    p=np.array(cube.get('pivot',[0,0,0]))*[-1,1,1];m=m@translate(p)@rot(cube['rotation'])@translate(-p)
   v=(m@np.c_[vertices,np.ones(8)].T).T[:,:3];cubes.append(v)
  if cubes:result[name]=cubes
 joints={name:(matrix(name)@np.r_[np.array(b['pivot'])*[-1,1,1],1])[:3] for name,b in rig.items()}
 return result,joints
if __name__=='__main__':
 min_y=(1e5,None);hand=[]
 for tick in np.arange(60,245,.5):
  cubes,joints=frame(tick/20)
  value=min(v[:,1].min() for arr in cubes.values() for v in arr)
  if value<min_y[0]:min_y=(value,float(tick))
  if tick<220:hand.append(joints['left_hand'][1])
 assert min_y[0] >= -.05, ('Body intersects ground',min_y)
 print('Minimum body vertex Y in model pixels through kneel/stand:',min_y)
 print('Supporting hand pivot Y range in model pixels:',min(hand),max(hand))
 cubes,j=frame(19)
 print('Hands at compression (model px):',j['left_hand'],j['right_hand'])
