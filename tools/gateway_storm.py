"""Bake original short electrical discharges, contact sounds and thunder with Python and FFmpeg."""
import argparse
from array import array
import hashlib
import json
import math
from pathlib import Path
import random
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/assets/shenronvoid/sounds/gateway/lightning"
RATE = 48000
RAD = math.tau / RATE

# Variant count and caption for each event. No baked propagation delay.
EVENTS = {
    "spark": (3, "Sparks spit", "Tia lửa lép bép"),
    "rim_arc": (3, "Rift edge crackles", "Mép khe nứt phóng điện"),
    "ground_arc": (3, "Lightning grounds", "Tia điện đánh xuống đất"),
    "lightning_small": (3, "Lightning snaps", "Tia điện nổ lách tách"),
    "lightning_medium": (2, "Lightning forks", "Sét phân nhánh"),
    "lightning_heavy": (1, "Lightning splits the air", "Sét xé không khí"),
    "dimensional_lightning": (2, "Space discharges", "Không gian phóng điện"),
    "divine_strike": (1, "Celestial bolt strikes", "Thiên lôi giáng xuống"),
    "thunder_near": (2, "Thunder cracks", "Sấm nổ vang"),
    "thunder_far": (2, "Distant thunder rumbles", "Sấm rền từ xa"),
    "thunder_rolling": (2, "Thunder rolls", "Sấm dội kéo dài"),
    "contact_stone": (1, "Stone chips scatter", "Đá vụn văng ra"),
    "contact_dirt": (1, "Earth crumbles", "Đất vỡ vụn"),
    "contact_sand": (1, "Sand sprays", "Cát bắn tung"),
    "contact_water": (1, "Water splashes", "Nước bắn tóe"),
    "contact_wood": (1, "Wood splinters", "Gỗ nứt toác"),
    "contact_metal": (1, "Metal clangs", "Kim loại vang lên"),
    "contact_ice": (1, "Ice fractures", "Băng rạn vỡ"),
}


class Take:
    def __init__(self, seed):
        self.rng = random.Random(seed)
        self.rand = self.rng.uniform
        self.bus = []

    def span(self, start, decay):
        offset = round(start * RATE)
        end = offset + round(6.9 * decay * RATE)
        if len(self.bus) < end:
            self.bus.extend([0.] * (end - len(self.bus)))
        return range(offset, end)

    def air(self, start, hz, q, power, decay, rise=.00035):
        """Random pressure through a damped bandpass, normalized for bandwidth."""
        alpha = math.sin(RAD * hz) / (2 * q)
        a = 2 * math.cos(RAD * hz) / (1 + alpha)
        b = (alpha - 1) / (1 + alpha)
        d = math.exp(-1 / (decay * RATE))
        r = math.exp(-1 / (rise * RATE))
        amp = power * math.sqrt(3 * alpha * (1 + alpha))
        u = v = x = y = 0.
        attack = 1.
        noise = self.rng.random
        for i in self.span(start, decay):
            z = noise() * 2 - 1
            x, y = a * x + b * y + z - v, x
            u, v = z, u
            self.bus[i] += x * amp * (1 - attack)
            amp *= d
            attack *= r

    def mode(self, start, hz, power, decay, drop=0., glide=.008):
        """Damped resonant mode with an optional fast pressure-dependent pitch sweep."""
        d = math.exp(-1 / (decay * RATE))
        g = math.exp(-1 / (glide * RATE))
        phase = 0.
        for i in self.span(start, decay):
            self.bus[i] += power * math.sin(phase)
            phase += RAD * (hz + drop)
            power *= d
            drop *= g

    def snap(self, start, scale, gain):
        # Fast bipolar impact followed by ionized air and a resonant crack.
        n = round(RATE * self.rand(.00042, .0011) * scale)
        self.air(start, 3400 / scale, .82, gain * .48, .0036 * scale, .000065)
        self.air(start, 1150 / scale, 1.8, gain * .32, .009 * scale)
        offset = round(start * RATE)
        for i in range(n):
            self.bus[offset + i] += gain * (1 - 2 * i / n)
        self.mode(start, self.rand(880, 1580) / scale, gain * .59, .004 * scale, 2300 / scale, .001)

    def discharge(self, size, dimensional):
        r = self.rand
        length = size * r(.115, .19)
        onset = .084 if dimensional else 0
        if dimensional:
            self.mode(0, 1270, .21, .095, -1080, .09)
            self.air(.006, 2010, 2, .53, .083, .065)
            for i, hz in enumerate([341, 678, 1113, 1860]):
                self.mode(.08 + i * .018, hz, .18 / (1 + i), .213, hz * .8, .102)
        self.snap(onset, size, 1)
        self.air(onset, 1560 / size, .68, .28, length * .42)
        if size > 1.1:
            self.mode(onset, 236 / size, .62, .031 * size, 820 / size, .009)
            self.air(onset, 207 / size, 1, .39, .042 * size)
        # Uneven bolt branches. Each cluster has its own size, polarity and flight time.
        for _ in range(round(2 + size * 1.3)):
            t = length * r(.12, 1.05)
            weight = r(.4, 1.) * (1 - .54 * t / length)
            scale = r(.47, .9) * size
            for _ in range(self.rng.randint(1, 4)):
                self.snap(onset + t, scale, weight * self.rng.choice([-1, 1]))
                weight *= .63
                t += r(.005, .026)
        if size > 2:
            self.air(.018, 125, .93, .32, .064 * size, .017)
            self.air(.037, 468, 1.8, .18, .051 * size, .026)
            self.snap(.039, size * 1.31, .91)
        if size > 4:
            # Bolt only. Low-frequency impact and thunder have separate timeline cues.
            self.air(.009, 2300, .7, .34, .095)
            self.mode(.002, 104, .72, .087, 1790, .007)
            self.snap(.014, 1.08, 1.32)

    def thunder(self, kind):
        r = self.rand
        near = kind == "near"
        rolling = kind == "rolling"
        if near:
            self.snap(.001, 6.2, 1.12)
            self.snap(.058, 3.67, .86)
            self.air(.001, 790, .8, .46, .209)
            self.mode(.002, 68, .79, .133, 248, .011)
        # Successive arrivals along the main channel and scattered atmospheric reflections.
        span = 1.28 if near else 4.39 if rolling else 2.65
        for i in range(14 if rolling else 9):
            t = 0 if not i else span * r(.03, 1) ** 1.4
            gain = 1. if not i else r(.25, .77) * (1 - .54 * t / span)
            width = r(.13, .39) if near else r(.28, .69)
            rise = r(.004, .037) if near else r(.038, .129)
            self.air(t, r(42, 68), 1.37, gain * .77, width, rise)
            self.air(t, r(77, 127), .97, gain * .57, width * .71, rise * .67)
            self.air(t, r(149, 369) if near else r(137, 211), 1.1, gain * .33, width * .49, rise * .42)
            if rolling:
                self.air(t, r(387, 636), 1.83, gain * .18, width * .28, .018)

    def contact(self, material):
        r = self.rand
        if material == "water":
            self.air(0, 410, .86, .91, .078)
            self.air(.014, 2350, 1.13, .67, .106, .025)
            for _ in range(42):
                t = r(0., .72) ** 2
                freq = r(420, 2870)
                self.mode(t, freq, r(.04, .27), .013, -freq * .42, .007)
                self.air(t, 3820, .9, .17, .008)
        elif material in ("sand", "dirt"):
            sand = material == "sand"
            self.air(0, 273 if sand else 119, .77, .76, .069)
            self.air(.009, 3480 if sand else 860, .9, .67, .082, .011)
            for _ in range(116 if sand else 37):
                t = r(.04, .68) ** 2
                hz = r(2500, 6900) if sand else r(310, 1780)
                self.air(t, hz, 1.8, .21 * (1 - t), .0017 if sand else .0061)
        else:
            # Resonant cavities, splinters and irregular fragments.
            modes, decay, fragments = {
                "wood": ((158, 306, 575, 1123, 2601), .048, 6),
                "metal": ((331, 772, 1193, 2141, 3950, 6590), .264, 1),
                "stone": ((220, 589, 1323, 2840), .035, 14),
                "ice": ((553, 1160, 2194, 3753, 5230), .111, 19)
            }[material]
            self.air(0, modes[1], .78, .9, .054)
            self.air(0, modes[-1], .83, .71, .012)
            for i, hz in enumerate(modes):
                self.mode(.00024 * i, hz, .73 / (1 + i * .35), decay * r(.56, 1.21))
            for _ in range(fragments):
                t = r(.08, .71) ** 2
                hz = self.rng.choice(modes[1:]) * r(.84, 1.57)
                gain = r(.18, .49) * (1 - t)
                self.air(t, hz, 1.14, gain, .009)
                self.mode(t, hz, gain * .8, .019, hz * .22, .002)

    def master(self):
        # Reflections get progressively darker. Leave space for scene reverb and other layers.
        tail = [0.] * (len(self.bus) + round(.16 * RATE))
        for delay, gain, hz in [(.017, -.17, 4780), (.043, .14, 2680), (.079, .09, 1710), (.152, -.065, 960)]:
            off = round((delay + self.rand(-.004, .004)) * RATE)
            value = 0
            damp = 1 - math.exp(-RAD * hz)
            for i, sample in enumerate(self.bus):
                value += (sample - value) * damp
                tail[i + off] += value * gain
        for i, sample in enumerate(self.bus):
            tail[i] += sample
        peak = max(map(abs, tail))
        low = 0
        for i, sample in enumerate(tail):
            v = math.tanh(2.35 * sample / peak)
            low += .0031 * (v - low)
            tail[i] = v - low
        while abs(tail[-1]) < .0012:
            tail.pop()
        for i in range(480):
            tail[-1 - i] *= i / 480
        scale = .573 / max(map(abs, tail))
        return array("f", (v * scale for v in tail)).tobytes()


def bake(ffmpeg, name, ordinal):
    take = Take(f"{name}-{ordinal}")
    if name.startswith("thunder_"):
        take.thunder(name[8:])
    elif name.startswith("contact_"):
        take.contact(name[8:])
    else:
        size = {"spark": .64, "rim_arc": 1., "ground_arc": 1.68, "lightning_small": 1.26,
                "lightning_medium": 2.29, "lightning_heavy": 3.63, "dimensional_lightning": 1.43,
                "divine_strike": 4.69}[name]
        take.discharge(size, name == "dimensional_lightning")
    file = OUT / f"{name}_{ordinal}.ogg"
    args = [ffmpeg, "-hide_banner", "-loglevel", "error"]
    fmt = "f32le" if sys.byteorder == "little" else "f32be"
    subprocess.run([*args, "-y", "-f", fmt, "-ar", str(RATE), "-ac", "1", "-i", "-",
                    "-c:a", "libvorbis", "-q:a", "6", "-fflags", "+bitexact", str(file)],
                   input=take.master(), check=True)
    header = file.read_bytes()
    start = header.index(b"\x01vorbis") + 11
    assert header[start] == 1 and int.from_bytes(header[start+1:start+5], "little") == RATE
    pcm = subprocess.check_output([*args, "-i", str(file), "-f", fmt, "-"])
    samples = array("f", pcm)
    peak = max(map(abs, samples))
    rms = math.sqrt(math.fsum(v * v for v in samples) / len(samples))
    assert .15 < peak < .9 and rms > .008, (name, peak, rms)
    print(f"{file.stem} {len(samples)/RATE:.2f}s peak {20*math.log10(peak):.1f} RMS {20*math.log10(rms):.1f}")
    return "gateway/lightning/" + file.stem, hashlib.sha256(pcm).digest()


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--ffmpeg", default="ffmpeg")
    parser.add_argument("--catalog", type=Path)
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    catalog, seen = {}, set()
    for event, (count, en, vi) in EVENTS.items():
        names = []
        for index in range(1, count + 1):
            path, digest = bake(args.ffmpeg, event, index)
            assert digest not in seen
            seen.add(digest)
            names.append(path)
        catalog["gateway." + event] = [en, vi, names]
    if args.catalog:
        args.catalog.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + "\n", encoding="utf8")
