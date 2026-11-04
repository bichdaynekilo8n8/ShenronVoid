"""Deterministic UV-aligned pixel textures and original synthesized ritual sound effects.
Requires Pillow, numpy and ffmpeg. Never changes the user's Phase 4/5 music files.
"""
from pathlib import Path
import json, math, tempfile, subprocess, wave
import numpy as np
from PIL import Image,ImageDraw
ROOT=Path(__file__).resolve().parents[1];RES=ROOT/'src/main/resources/assets/shenronvoid'
tex=RES/'textures/entity'
base=Image.open(tex/'shenron_void_shield_00.png').convert('RGBA')
a=np.array(base).copy();gray=a[:64,64:,:3].mean(axis=2)/255
for c,(dark,light) in enumerate([(17,220),(10,224),(30,249)]):
 # Bright etched seams, dark obsidian plates; the player's original skin is untouched.
 a[:64,64:,c]=np.where(gray>.70,light*(.80+.20*gray),dark+gray*48).astype('uint8')
base=Image.fromarray(a);draw=ImageDraw.Draw(base)
draw.rectangle((112,112,114,114),fill=(233,232,255,255))
draw.rectangle((117,112,119,114),fill=(244,239,255,255))
draw.rectangle((122,112,124,114),fill=(114,76,178,255))
base.save(tex/'shenron_sovereign.png')
closed=base.copy();eyelid=ImageDraw.Draw(closed)
skin=base.getpixel((8,12))
for x in [10,13]:
 eyelid.rectangle((x,12,x+1,13),fill=skin)
 eyelid.line((x,13,x+1,13),fill=(100,82,115,255),width=1)
closed.save(tex/'shenron_sovereign_dormant.png')
glow=Image.new('RGBA',(128,128),(0,0,0,0));g=ImageDraw.Draw(glow)
for y in range(64):
 for x in range(64,128):
  r,gr,b,al=base.getpixel((x,y))
  if r>150:g.point((x,y),fill=(163,116,255,165))
g.rectangle((112,112,114,114),fill=(230,225,255,255));g.rectangle((117,112,119,114),fill=(242,237,255,255))
glow.save(tex/'shenron_sovereign_glowmask.png');glow.save(tex/'shenron_sovereign_dormant_glowmask.png')
fractured=closed.copy();d=ImageDraw.Draw(fractured)
for u,v,w,h in [(68,4,9,8),(80,4,9,8),(69,31,9,5),(91,5,6,6),(68,19,6,6),(80,19,6,8),(94,19,10,10)]:
 d.line([(u+w//2,v),(u+w//2-1,v+2),(u+w//2+1,v+4),(u+w//2,v+h-1)],fill=(206,181,247,255),width=1)
fractured.save(tex/'shenron_sovereign_fractured.png');glow.save(tex/'shenron_sovereign_fractured_glowmask.png')
pt=RES/'textures/particle/sovereign_soul.png';im=Image.new('RGBA',(32,32));d=ImageDraw.Draw(im)
for y in range(32):
 for x in range(32):
  dx=abs(x-15.5)/7;dy=abs(y-15.5)/14;dist=dx+dy
  if dist<1:im.putpixel((x,y),(225,216,255,int(255*(1-dist)**.55)))
im.save(pt)
(RES/'particles/sovereign_soul.json').write_text(json.dumps({'textures':['shenronvoid:sovereign_soul']},indent=2)+'\n')


# UV-bound soul fractures for the original Lindver atlas. The mask follows every real mesh.
lindver=Image.open(tex/'lindver.png').convert('RGBA')
fissures=Image.new('RGBA',lindver.size);d=ImageDraw.Draw(fissures)
pattern=np.random.default_rng(4045)
for i in range(110):
 x=int(pattern.integers(0,lindver.width));y=int(pattern.integers(0,lindver.height))
 points=[(x,y)]
 for j in range(4):
  x+=int(pattern.integers(-4,5));y+=int(pattern.integers(3,9));points.append((x,y))
 d.line(points,fill=(230,213,255,220),width=1)
 mid=points[2];d.line([mid,(mid[0]+6,mid[1]+3),(mid[0]+9,mid[1]+10)],fill=(173,115,255,170),width=1)
fa=np.array(fissures);fa[:,:,3]=(fa[:,:,3].astype('uint16')*np.array(lindver)[:,:,3]/255).astype('uint8')
Image.fromarray(fa).save(tex/'lindver_soul_fissures.png')

sounds=RES/'sounds/ritual';sounds.mkdir(parents=True,exist_ok=True)
rate=24000;rng=np.random.default_rng(5164400)
def tone(t,f):return np.sin(2*np.pi*f*t)
def noise(n):
 raw=rng.normal(size=n);return np.convolve(raw,np.ones(9)/9,'same')
def write(name,signal):
 signal=signal/(max(.01,np.max(np.abs(signal)))*1.12)
 # Five-ms fades prevent clicks at sample boundaries.
 fade=min(240,len(signal)//4);signal[:fade]*=np.linspace(0,1,fade);signal[-fade:]*=np.linspace(1,0,fade)
 with tempfile.TemporaryDirectory() as temp:
  wav=Path(temp)/'sound.wav'
  with wave.open(str(wav),'wb') as out:
   out.setnchannels(1);out.setsampwidth(2);out.setframerate(rate);out.writeframes((signal*30000).astype('<i2').tobytes())
  subprocess.run(['ffmpeg','-v','error','-y','-i',str(wav),'-c:a','libvorbis','-q:a','5',str(sounds/(name+'.ogg'))],check=True)

for name,duration in [('fracture',2.8),('rebirth',2.0),('heartbeat',1.1),('armor_lock',.19),('charge',4.0),('release',2.0)]:
 t=np.arange(int(rate*duration))/rate;n=noise(len(t));env=np.exp(-t*2)
 if name=='fracture':
  signal=.35*n*np.exp(-t*1.8)+.25*tone(t,55)*np.exp(-t*1.3)
  for onset,freq in [(.1,690),(.4,1170),(.8,1860),(1.3,2300)]:
   e=np.maximum(t-onset,0);signal+=.12*np.sin(2*np.pi*freq*e)*np.exp(-e*7)*(t>=onset)
 elif name=='rebirth':
  ramp=np.sin(np.pi*np.minimum(t/duration,1))**1.5
  signal=ramp*(.16*tone(t,110)+.10*tone(t,220)+.08*tone(t,330)+.05*n)
 elif name=='heartbeat':
  a=np.exp(-((t-.08)/.045)**2);b=.65*np.exp(-((t-.31)/.065)**2)
  signal=(a+b)*(.5*tone(t,58)+.1*n)
 elif name=='armor_lock':signal=(.30*tone(t,980)+.18*tone(t,1460)+.10*n)*np.exp(-t*28)
 elif name=='charge':
  ramp=(t/duration)**1.5
  phase=2*np.pi*(65*t+90*t*t/(2*duration))
  signal=ramp*(.28*np.sin(phase)+.12*np.sin(2.01*phase)+.18*n)*(1-.25*np.exp(-((t-3.8)/.1)**2))
 else:
  signal=(.45*n+.38*tone(t,45)+.16*tone(t,92))*np.exp(-t*2.7)
  signal+=.11*tone(t,1760)*np.exp(-t*4)
 write('sovereign_'+name,signal)
manifest=json.loads((RES/'sounds.json').read_text())
for name in ['fracture','rebirth','heartbeat','armor_lock','charge','release']:
 key='sovereign_'+name;manifest[key]={'sounds':[{'name':'shenronvoid:ritual/'+key,'stream':False}]}
(RES/'sounds.json').write_text(json.dumps(manifest,indent=2)+'\n')
print('Generated sovereign UV atlases, soul/fissure masks and six original mono OGG cues.')
