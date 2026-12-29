"""Bake the Gateway's original Photon art and mono positional sound effects."""
import argparse
import math as m
from pathlib import Path
import random
import shutil
import struct
import subprocess
import tempfile
import wave
import zlib

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/shenronvoid"
TEXTURES = ROOT / "textures/vfx/gateway"
MODELS = ROOT / "models/vfx/gateway"
SOUNDS = ROOT / "sounds/gateway"
PALETTES = {
    "abyss": (0x001D29, 0x00E6C3, 0xA4FFF5),
    "ruin": (0x390009, 0xFF2418, 0xFFAA38),
    "eternity": (0x210044, 0x922BFF, 0xE4A8FF),
    "singularity": (0x090510, 0x6814CE, 0xEAD6FF),
    "bolt": (0x240055, 0xA72FFF, 0xFBEEFF),
    "rim": (0x030107, 0x310064, 0xBC66FF),
}


def clamp(value):
    return max(0, min(1, value))


def pixel(palette, shade, alpha):
    dark, base, highlight = PALETTES[palette]
    a, b, t = (dark, base, shade) if shade < 1 else (base, highlight, clamp(shade - 1))
    return bytes([round((a >> k & 255) * (1 - t) + (b >> k & 255) * t) for k in (16, 8, 0)]
                 + [round(255 * clamp(alpha))])


def png(name, width, height, sample):
    def chunk(tag, contents):
        return struct.pack(">I", len(contents)) + tag + contents + struct.pack(">I", zlib.crc32(tag + contents))
    rows = b"".join(b"\0" + b"".join(sample((x + .5) / width, (y + .5) / height)
                                   for x in range(width)) for y in range(height))
    (TEXTURES / (name + ".png")).write_bytes(b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b""))


class Mesh:
    def __init__(self):
        self.vertices = []
        self.faces = []

    def vertex(self, x, y, z, u, v):
        self.vertices.append((x, y, z, u, v))
        return len(self.vertices)

    def strip(self, rows):
        for a, b in zip(rows, rows[1:]):
            for n in range(len(a) - 1):
                self.faces.extend(((a[n], a[n+1], b[n+1]), (a[n], b[n+1], b[n])))

    def write(self, name):
        lines = ["# ShenronVoid Gateway Photon mesh", "o " + name]
        lines += ["v %.6f %.6f %.6f" % v[:3] for v in self.vertices]
        lines += ["vt %.6f %.6f" % v[3:] for v in self.vertices]
        lines += ["f " + " ".join(f"{index}/{index}" for index in face) for face in self.faces]
        (MODELS / (name + ".obj")).write_text("\n".join(lines) + "\n", encoding="ascii")


def noise(u, v):
    a, b = m.tau * u, m.tau * v
    return .5 + .18*m.sin(4*a + 3*b) + .13*m.sin(9*a - 5*b + m.sin(2*b)) + .12*m.sin(15*a + 11*b)


def width(t):
    return .31 + 2.66 * m.sin(m.pi * t)**.78 + .15 * m.sin(m.tau * t * 3)


def drift(t):
    return .29 * m.sin(m.tau * t) + .34 * m.sin(m.pi * t * 3)


def rift():
    for kind in ("rim", "veil"):
        mesh = Mesh()
        for side in (-1, 1) if kind == "rim" else (1,):
            rows = []
            for i in range(33):
                t = i / 32
                if kind == "rim":
                    rows.append([mesh.vertex(drift(t) + side*(width(t) + r), 11*t,
                                             .12*m.sin(t*17 + side)*u, u, t)
                                 for u, r in ((0,-.08),(.25,.12),(.65,.32),(1,.83))])
                else:
                    rows.append([mesh.vertex(drift(t) + u*width(t), 11*t, 0, (1+u)/2, t)
                                 for u in (-1, 1)])
            mesh.strip(rows)
        mesh.write(kind)
    png("rim", 128, 256, lambda u, v: pixel("rim",
        .20 + 1.60*m.exp(-((u-.19)/.128)**2)*(.63+.37*noise(v,u)),
        (1-u)**.65*(.82+.18*noise(v,u))))
    png("veil", 192, 256, lambda u, v: pixel("rim", .09 + .76*noise(u,v)**2 + .1*m.sin(29*v+17*u),
        .74 + .20*noise(v,u)))


def pillar(name, lane, bent, aura=False):
    mesh = Mesh()
    rows = []
    lobes = (3, 5, 6)[lane]
    for i in range(41):
        t = i / 40
        shoulder = (m.sin(m.pi*t)**.54)*.31 + (1-t)**.42*.65 + .06
        def ring(j):
            u = j / 24
            a = m.tau*u
            pulse = 1 + .19*m.sin(lobes*a - t*(8+lane*5)) + .1*m.cos(13*t+2*a)
            r = shoulder * pulse * (3.0 if aura else 1.62)
            return mesh.vertex(r*m.cos(a), t, r*m.sin(a)+(12*t**5 if bent else 0), u, t)
        rows.append([ring(j) for j in range(25)])
    mesh.strip(rows)
    mesh.write(name)


def bolt(name, seed):
    rng = random.Random(seed)
    mesh = Mesh()
    spine = [(0,0,0)] + [(rng.uniform(-1,1)*m.sin(m.pi*i/16), rng.uniform(-1,1)*.7, i/16)
                          for i in range(1,16)] + [(0,0,1)]
    def tube(points, factor):
        rows = []
        for i, (x,y,z) in enumerate(points):
            taper = factor * max(.16, 1-i/len(points))
            rows.append([mesh.vertex(x+taper*m.cos(m.tau*k/6), y+taper*m.sin(m.tau*k/6),
                                     z, k/6, i/(len(points)-1)) for k in range(7)])
        mesh.strip(rows)
    tube(spine, .42)
    for j in (3,6,8,11,13):
        x,y,z = spine[j]
        side = rng.choice((-1,1))
        tube([(x,y,z)] + [(x+side*k*.31, y+rng.uniform(-.85,.85)*k/4, min(.99,z+k*.035))
                           for k in range(1,5)], .18)
    mesh.write(name)


def sigil(palette, u, v, kind):
    x,y = 2*u-1, 2*v-1
    r, a = m.hypot(x,y), m.atan2(y,x)
    rings = max(m.exp(-abs(r-s)*135) for s in (.23,.43,.65,.84,.91))
    angle = (a/m.tau * 31) % 1
    glyph = .73 < r < .81 and (angle < .18 or abs(angle-.52-3*(r-.765)) < .10
                                or r > .79 and angle < .78)
    crack = m.exp(-abs(m.sin(a*7 + r*8 + m.sin(a*13)*.49))*21)*(1-r) if r < .95 else 0
    if kind == "impact":
        return pixel(palette, .48+1.22*rings, max(0, 1-r)**2*.35+max(rings*.55,crack))
    if kind == "shock":
        rim = m.exp(-abs(r-.82)*28)*(.52+.48*noise(u,v))
        return pixel(palette, .55 + rim, rim)
    return pixel(palette, .17 + 1.21*max(rings, .76*glyph, crack), max(rings*.92, .77*glyph, crack, .09*(r<.93)))


def textures():
    rift()
    for index in range(3):
        bolt("bolt_" + str(index), 975 + index*31)
    png("bolt", 96, 192, lambda u,v: pixel("bolt", .42 + 1.27 * abs(m.sin(m.tau*u))**4
                                                  + .24*noise(u,v), .87 + .12*noise(u,v)))
    png("ruin_arc", 96, 192, lambda u,v: pixel("ruin", .63 + 1.22*abs(m.sin(m.tau*u))**6
                                                       + .19*noise(u,v), .82+.17*noise(u,v)))
    for lane, name in enumerate(("abyss", "ruin", "eternity")):
        pillar("pillar_"+name, lane, False)
        pillar("bend_"+name, lane, True)
        pillar("aura_"+name, lane, False, True)
        def flow(u,v):
            n = noise(u,v)
            vein = abs(m.sin(m.tau*((4+lane*2)*u+(2+lane)*v)+n*1.2))**(4+lane)
            return pixel(name, .13+.78*n+.73*vein, .88+.11*vein)
        png(name+"_pillar", 128, 256, flow)
        png(name+"_aura", 128, 256, lambda u,v: pixel(name, .24+noise(u,v)**2,
            .49*max(0, noise(u,v)-.25) * (1-v*.62)))
        for mark in ("sigil", "impact"):
            png(name+"_"+mark, 256, 256, lambda u,v: sigil(name,u,v,mark))
    for name in ("sigil", "shock"):
        png(name, 256, 256, lambda u,v: sigil("singularity",u,v,name))
    png("invalid", 256, 256, lambda u,v: sigil("ruin",u,v,"sigil"))
    png("horizon", 192, 192, lambda u,v: pixel("singularity",
        .06 + 1.54*abs(m.sin(m.tau*(u*3 + v*.8) + 2*noise(u,v)))**8, .98))
    png("mist", 128, 128, lambda u,v: pixel("rim", .33 + noise(u,v),
        clamp(1-m.hypot(u*2-1,v*2-1))**1.8*noise(u,v)*1.8))
    png("spark", 64, 64, lambda u,v: pixel("bolt", .9+clamp(1-m.hypot(u*2-1,v*2-1)),
        clamp(1-m.hypot(u*2-1,v*2-1))**2))
    png("arrow", 192, 192, lambda u,v: pixel("singularity", 1.5,
        clamp(1-18*abs(abs(u-.5)-(.86-v)*.43)) if .27 < v < .86 else 0))


def audio(ffmpeg):
    # Each cue combines separate filtered noise, impacts and inharmonic resonances.
    profiles = {
        "ritual_begin": (4.0, 56, .17, .48, 11),
        "separation": (3.1, 91, .24, .65, 3),
        "pillar_abyssal": (4.8, 43, .20, .55, 2),
        "pillar_destruction": (4.8, 34, .76, .72, 8),
        "pillar_eternity": (4.8, 124, .20, .78, 9),
        "singularity": (4.0, 28, .31, .51, 1),
        "sky_strike": (5.0, 37, .89, .95, 14),
        "reality_tear": (4.1, 74, .68, .78, 5),
        "stabilize": (3.4, 77, .14, .57, 2),
        "ambient_loop": (8.0, 39, .11, .92, 0),
        "arc": (.52, 173, .89, .29, 15),
        "thunder": (4.2, 29, .73, .86, 25),
        "cross": (1.05, 100, .32, .60, 4),
        "collapse": (2.8, 31, .58, .78, 9),
        "fail": (3.3, 49, .59, .74, 7),
    }
    rate = 48000
    with tempfile.TemporaryDirectory() as tmp:
        for ordinal, (name, (duration, hz, grit, strength, hits)) in enumerate(profiles.items()):
            rng = random.Random(523 + ordinal)
            events = sorted([.021] + [rng.random()**1.85*duration*.66 for _ in range(hits-1)]) if hits else []
            low = mid = phase = 0
            pcm = bytearray()
            for n in range(round(rate*duration)):
                t = n/rate
                p = t/duration
                raw = rng.uniform(-1,1)
                low = low*.9935 + raw*.0065
                mid = mid*.884 + raw*.116
                onsets = sum(m.exp(-(t-hit)*(28+grit*45)) for hit in events if t >= hit)
                body = (1-m.exp(-min(t,1.9)*(2+hits*.43))) * (1-p)**1.55
                if name == "pillar_abyssal":
                    body *= .33 + .67*max(0,m.cos(t*m.tau*1.18))**4
                if name in ("reality_tear", "singularity"):
                    body *= .32 + .68*m.sin(m.pi*p)**2
                phase += m.tau * hz * (1.37 - .56*p + .13*m.sin(t*5)) / rate
                resonance = .48*m.sin(phase) + .16*m.sin(phase*2.017) + .06*m.sin(phase*5.173+3*m.sin(phase*.25))
                if name == "ambient_loop":
                    resonance = .40*m.sin(m.tau*t*39)*(.75+.25*m.cos(m.tau*t*.25)) + .13*m.sin(m.tau*t*67.125)
                    body = .45
                    mid *= clamp(min(t, duration-t)*4)
                    low *= clamp(min(t, duration-t)*4)
                signal = (resonance + 3.1*low + .7*grit*mid)*body
                signal += onsets*(.19*m.sin(phase*.64)+grit*(mid*.9+raw*.34))
                fade = clamp(t*160)*clamp((duration-t)*16) if name != "ambient_loop" else 1
                pcm += struct.pack("<h", round(m.tanh(strength*signal)*fade*22600))
            path = Path(tmp) / (name + ".wav")
            with wave.open(str(path), "wb") as stream:
                stream.setparams((1, 2, rate, 0, "NONE", "not compressed"))
                stream.writeframes(pcm)
            subprocess.run([ffmpeg, "-loglevel", "error", "-y", "-i", str(path), "-c:a", "libvorbis",
                            "-q:a", "5", str(SOUNDS / (name + ".ogg"))], check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--ffmpeg", default="ffmpeg")
    args = parser.parse_args()
    for directory in (MODELS, TEXTURES, SOUNDS):
        directory.mkdir(parents=True, exist_ok=True)
    textures()
    particles = ROOT / "textures/particle/gateway"
    particles.mkdir(parents=True, exist_ok=True)
    for name in ("mist.png", "spark.png"):
        shutil.copyfile(TEXTURES / name, particles / name)
    audio(args.ffmpeg)
