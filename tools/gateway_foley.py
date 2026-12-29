"""Original mono, non-musical Gateway Foley. Render offline with ffmpeg + Python stdlib."""
from array import array
from math import exp, sin, tau, tanh, sqrt
from pathlib import Path
from random import Random
import subprocess
import sys

SOUNDS = Path(__file__).resolve().parents[1] / "src/main/resources/assets/shenronvoid/sounds"
RATE = 48000
FF = sys.argv[1] if len(sys.argv) > 1 else "ffmpeg"


def process(args, data=None):
    return subprocess.run([FF, "-nostdin", "-loglevel", "error", *args],
                          input=data, stdout=subprocess.PIPE, check=True).stdout


def read(name):
    return array("f", process(["-i", str(SOUNDS / (name + ".ogg")), "-ac", "1", "-ar", str(RATE),
                               "-f", "f32le", "-"]))


class Field:
    def __init__(self, name, seconds, loop=False):
        self.name, self.loop = name, loop
        self.n = int(RATE * seconds)
        self.rnd = Random(name)
        self.pcm = array("f", [0]) * self.n

    def layer(self, start, seconds, gain, hz, to=None, attack=.01, decay=1, grit=0, color=500,
              shiver=0, reverse=False):
        # Short overlapping grains can straddle the wrap point. All resonances die at both ends.
        n = round(seconds * RATE)
        a = 1 - exp(-tau * color / RATE)
        b = 1 - exp(-tau * color * .17 / RATE)
        rnd = self.rnd.random
        phase, drift, fast, slow = rnd()*tau, rnd()*tau, 0, 0
        offset = int(start*RATE)
        for i in range(n):
            j = (offset + (n-1-i if reverse else i)) % self.n
            t = i/RATE
            p = i/n
            x = rnd()*2-1
            fast += a*(x-fast)
            slow += b*(x-slow)
            noise = (fast-slow)*sqrt(2/a)
            phase += tau/RATE * (hz + ((to or hz)-hz)*p + shiver*sin(drift+t*8.21))
            body = sin(phase+.08*sin(phase*3.19)) + .34*sin(phase*2.052+drift)
            env = min(1,t/attack)**1.3 * (1-p)**decay
            self.pcm[j] += gain*env*((1-grit)*body + grit*noise)

    def stem(self, name, gain, speed=1, highpass=0, backwards=False):
        src = read(name)
        if backwards:
            src.reverse()
        last = 0
        cutoff = 1 - exp(-tau * highpass / RATE)
        for i in range(min(int(len(src)/speed), self.n)):
            s = src[int(i*speed)]
            last += (s-last)*cutoff
            self.pcm[i] += gain*(s-last)

    def cloud(self, count, lo, hi, gain, color, grit=.92):
        for i in range(count):
            r = self.rnd.uniform
            self.layer(r(0,self.n/RATE), r(lo,hi), gain*r(.45,1), r(32,110), r(26,48),
                       attack=r(.04,.27)*lo, decay=r(.8,4), grit=grit, color=color*r(.5,1.5), shiver=8)

    def export(self, space=.18):
        signal = self.pcm
        for delay in (.023, .0643, .1337, .251):
            shift = int(delay*RATE)
            for i in range(0 if self.loop else shift, self.n):
                signal[i] += space * signal[i-shift]
            space *= .84
        if not self.loop:
            for i in range(self.n):
                signal[i] *= min(1,i/80,(self.n-i)/3600)
        rms = sqrt(sum(x*x for x in signal)/self.n)
        scale = min(.135/rms, .86/max(map(abs,signal)))
        samples = array("f", (tanh(x*scale) for x in signal))
        out = SOUNDS / (self.name+".ogg")
        out.parent.mkdir(exist_ok=True, parents=True)
        process(["-y", "-ar", str(RATE), "-ac", "1", "-f", "f32le", "-i", "-",
                 "-c:a", "libvorbis", "-q:a", "6", str(out)], samples.tobytes())


def beds():
    # Quantise the slow oscillator and phase modulation to integer cycles, keep noise aperiodic within each loop.
    for name, duration, base, hiss, density, warp, stem in [
        ("gateway/ritual/wind", 9, 47, 510, 1.5, 3, None),
        ("gateway/pillars/abyssal", 7, 54, 173, 1.2, 7, "domain/abyssal"),
        ("gateway/pillars/destruction", 6, 39, 1180, 2, 13, "domain/destruction"),
        ("gateway/pillars/eternity", 8, 152, 1870, .46, 5, "domain/eternity"),
        ("gateway/singularity/gravity", 8, 32, 125, 1.16, 6, None),
        ("gateway/opening/suction", 6, 61, 720, 2, 11, None),
        ("gateway/ambient/static", 5, 188, 4830, .7, 12, None),
        ("gateway/ambient/breath", 9, 76, 345, 1.34, 2, None),
        ("unknown_realm/wind", 12, 59, 455, 2.3, 4, None),
        ("unknown_realm/islands", 11, 35, 96, 1.7, 9, None),
    ]:
        f = Field(name, duration, True)
        if stem:
            f.stem(stem, 2.6)
        for i in range(f.n):
            u = tau * i / f.n
            breath = .58+.23*sin(2*u)+.17*sin(3*u+.5)
            phase = u*base*duration + warp*sin(3*u) + .8*sin(17*u)
            hum = (.4*sin(phase)+.22*sin(phase*2+17*u)+.1*sin(phase*4+53*u))
            # Window the imported material independently. Sustain an uninterrupted underlying bed.
            f.pcm[i] = f.pcm[i]*min(1,(1-abs(2*i/f.n-1))*5) + breath*hum
        f.cloud(duration*4,.55,2.7,.23*density,hiss)
        if name.endswith("destruction") or name.endswith("static"):
            f.cloud(104,.02,.19,.26,hiss*2)
        if name.endswith("eternity"):
            for i in range(14):
                f.layer(f.rnd.uniform(0,duration),1.8,.13, f.rnd.choice([732,1113,1716,2055]),attack=.2,shiver=4)
        if name.endswith("abyssal"):
            for i in range(7):
                f.layer(i,.41,.58,75,32,decay=3)
                f.layer(i+.21,.3,.38,54,27,grit=.22,color=120)
        f.export(.13)


def impacts():
    for i in range(3):
        f = Field("gateway/ritual/pad_"+str(i+1),1.36+i*.13)
        f.layer(0,.81,1,105-i*9,23,grit=.24,color=231,decay=3)
        f.layer(.012,.21,.69,124+i*203,54,grit=.68,color=1521+i*511,decay=4)
        f.cloud(24,.04,.31,.28,808+i*356,.73)
        f.export()
    f = Field("gateway/impact/bass",2.5)
    for hz, gain in [(94,1),(61,.55),(164,.32)]:
        f.layer(0,2.43,gain,hz,24,attack=.014,decay=3.8,grit=.09,color=116,shiver=4)
    f.layer(.11,1.38,.35,43,31,attack=.18,color=210,grit=.79)
    f.export()
    f = Field("gateway/impact/shockwave",2.2)
    for i in range(7):
        f.layer(i*.042,1.87,.57,58+23*i,29,attack=.13,grit=.91,color=2050/(1+i),shiver=11)
    f.export(.23)
    f = Field("gateway/impact/debris",3.2)
    f.layer(0,.72,1,98,41,grit=.86,color=480,decay=3)
    f.cloud(124,.025,.42,.55,1940,.62)
    f.cloud(30,.21,.51,.57,347,.78)
    f.export(.1)
    f = Field("gateway/impact/echo",4.4)
    f.stem("fracture/thunder",1,.84,45)
    f.cloud(32,.38,1.2,.13,146)
    f.export(.31)


def motion():
    for name, seconds, start, end, color, reverse in [
        ("ritual/orb_launch",1.16,420,73,2440,False), ("ritual/runes",2.4,223,831,2560,False),
        ("singularity/vacuum",1.15,446,32,1470,True), ("opening/crack",2.45,356,131,3610,False),
        ("opening/unfold",5,84,24,311,False), ("transition/snap",.78,551,26,2100,False),
        ("transition/return",2.66,187,558,567,True), ("ambient/pulse",2.6,93,48,364,False)
    ]:
        f = Field("gateway/"+name,seconds)
        f.layer(0,seconds,1,start,end,.027,2,.41,color,14,reverse)
        f.layer(0,seconds*.85,.61,start*.35,end*.32,.08,2,.29,color*.21,3,reverse)
        for i in range(17):
            p = f.rnd.random()
            f.layer(seconds*p*.48,seconds*.41,.36*(1-p),start*(1+p),end,.012,2,.78,
                    color*(.6+p),16,reverse)
        if name.endswith("runes") or name.endswith("crack"):
            for i in range(32):
                f.layer(f.rnd.uniform(0,1.38),.88,.34,f.rnd.uniform(1030,4200),attack=.001,decay=4,shiver=5)
        f.export(.19)


def creatures():
    charge = Field("relic/destruction/awakening_charge", 4.2)
    charge.stem("entities/wither/charge1", .31, highpass=46)
    charge.stem("entities/wither/charge2", .21, .91, 75)
    charge.layer(.23, 3.51, .17, 146, 46, .43, 1, .3, 235, 7, True)
    charge.export(.17)
    for i, name in enumerate(("call","roar","whisper","void_echo")):
        f = Field("unknown_realm/"+name, 4.8+i*.42)
        if i == 2:
            f.stem("fracture/whisper",1,.69,190,True)
        if i == 3:
            f.stem("abyssal_warden/echo",1,.73,80)
        for j in range(6):
            a = (121,51,239,71)[i] + .61*j
            f.layer(.087*j,3.4,.38,a,a*(1.54 if not i else .61),.48,2,.78 if i==2 else .18,490+160*i,9+j)
        f.cloud(18,.26,.79,.22,510+i*316)
        f.export(.34)
    for cue, src, seconds, hz in [
        ("roar","abyssal_warden/roar",3,79),("emerge","abyssal_warden/emerge",3.72,44),
        ("sonic_charge","abyssal_warden/sonic_charge",2.1,162),("sonic_boom","abyssal_warden/sonic_boom",2,64),
        ("spawn","entities/wither/spawn",4.2,36),("rebirth","ritual/sovereign_rebirth",2.45,117)
    ]:
        family = "destruction" if cue=="spawn" else "eternity" if cue=="rebirth" else "abyssal"
        f = Field("relic/"+family+"/awakening_"+cue,seconds)
        f.stem(src,1,highpass=31)
        f.layer(.016,seconds,.14,hz,hz*(2.13 if cue=="sonic_charge" else .51),.12,2,.37,260,6)
        f.cloud(14,.09,.45,.064,1150)
        f.export(.16)


if __name__ == "__main__":
    impacts()
    motion()
    creatures()
    beds()
