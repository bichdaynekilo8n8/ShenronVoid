"""Rebuild the Relic's mono positional foley from physical models and project recordings.

Requires Python 3 and ffmpeg with libvorbis. No tracks are assembled at runtime.
"""
import argparse
from array import array
import json
from math import cos, exp, pi, sin, sqrt, tanh, tau
from pathlib import Path
from random import Random
import subprocess


ROOT = Path(__file__).resolve().parents[1]
SOUNDS = ROOT / "src/main/resources/assets/shenronvoid/sounds"
RATE = 48000
LOOPS = {"energy_flow", "channel_loop", "channel_beam", "trail"}

# A duration is a new render. Existing mono recordings are referenced in place.
EFFECTS = {
    "equip": ("Relic lifted", "Cầm cổ vật lên", (.54, .59, .49)),
    "unequip": ("Relic sheathed", "Cất cổ vật", .57),
    "shell_open": ("Ancient plates unfold", "Lớp vỏ cổ đại mở ra", 1.12),
    "shell_close": ("Ancient plates fold shut", "Lớp vỏ cổ đại khép lại", .85),
    "fragment_rotate": ("Fragments turn", "Mảnh vỡ xoay tròn", .87),
    "crystal_vibrate": ("Crystal quivers", "Tinh thể rung ngân", 1.36),
    "energy_flow": ("Relic hums", "Cổ vật ngân vang", 4.0),
    "core_pulse": ("Energy core pulses", "Lõi năng lượng dao động", .71),
    "socket_unlock": ("Socket unlatches", "Khe khóa bật mở", .64),
    "socket_lock": ("Socket locks", "Khe khóa đóng lại", (.51, .47, .55)),
    "overload": ("Relic strains", "Cổ vật quá tải", "fracture/rupture"),
    "power_down": ("Relic falls silent", "Cổ vật lắng xuống", 1.12),
    "soul_binding": ("Soul binds to the Relic", "Linh hồn gắn kết với cổ vật", .97),
    "channel_start": ("Resonance begins", "Cộng hưởng bắt đầu", "fracture/charge"),
    "channel_loop": ("Resonance builds", "Cộng hưởng tăng dần", 4.8),
    "channel_beam": ("Energy connects", "Dòng năng lượng kết nối", 4.2),
    "channel_cancel": ("Resonance breaks", "Cộng hưởng đứt đoạn", .92),
    "awakened": ("Relic awakens", "Cổ vật thức tỉnh", 3.24),
    "convergence": ("Three powers unite", "Ba nguồn sức mạnh hợp nhất", 2.34),
    "suction": ("Pressure drops", "Áp suất sụt giảm", .25),
    "claim": ("Relic claimed", "Đã nhận cổ vật", .65),
    "materialize": ("Ancient metal assembles", "Kim loại cổ đại ghép lại", 1.54),
    "abyssal/heartbeat": ("Abyssal heart beats", "Trái tim vực sâu đập", (.46, .42, .49)),
    "abyssal/breath": ("Ancient breath stirs", "Hơi thở cổ xưa", 2.51),
    "abyssal/soul": ("Soul wails", "Linh hồn gào thét", 1.88),
    "abyssal/whisper": ("Souls whisper", "Linh hồn thì thầm", "fracture/whisper"),
    "abyssal/sculk": ("Sculk spreads", "Sculk lan rộng", 1.23),
    "abyssal/wave": ("Sonic wave bursts", "Sóng âm bùng phát", 1.68),
    "abyssal/heart": ("Soul heart forms", "Trái tim linh hồn thành hình", 1.39),
    "abyssal/trail": ("Souls stream past", "Dòng linh hồn lướt qua", 3.9),
    "abyssal/absorption": ("Relic absorbs the soul heart", "Cổ vật hấp thụ trái tim linh hồn", 1.48),
    "abyssal/seal": ("Abyss is sealed", "Phong ấn vực sâu", .93),
    "abyssal/extract": ("Souls escape", "Linh hồn thoát ra", 2.02),
    "destruction/bones": ("Bones splinter", "Xương vỡ vụn", 1.18),
    "destruction/growl": ("Demon growls", "Ác quỷ gầm gừ", 2.11),
    "destruction/flame": ("Fire roars", "Lửa gầm rú", 1.76),
    "destruction/ash": ("Embers scatter", "Tàn lửa tung bay", 1.57),
    "destruction/lava": ("Lava churns", "Dung nham sôi sục", 1.88),
    "destruction/merge": ("Molten cores collide", "Các lõi nóng chảy va vào nhau", 1.65),
    "destruction/arc": ("Core crackles", "Lõi phóng điện", (.32, .45, .37)),
    "destruction/explosion": ("Destruction erupts", "Hủy diệt bùng nổ",
                              tuple(f"entities/wither/projectile_explosion{i}" for i in range(1, 5))),
    "destruction/trail": ("Molten core rushes past", "Lõi nóng chảy lao qua", 3.7),
    "destruction/absorption": ("Relic absorbs the molten core", "Cổ vật hấp thụ lõi nóng chảy", 1.4),
    "destruction/seal": ("Destruction is sealed", "Phong ấn hủy diệt", .97),
    "destruction/extract": ("Wither's power escapes", "Sức mạnh Wither thoát ra", 1.79),
    "eternity/echo": ("Dragon's echo lingers", "Tiếng rồng vọng xa", 2.97),
    "eternity/glass": ("Crystal shatters", "Tinh thể vỡ tan", "fracture/glass"),
    "eternity/chime": ("Crystals resonate", "Tinh thể cộng hưởng", 1.93),
    "eternity/distortion": ("Space distorts", "Không gian méo mó", "fracture/other_side"),
    "eternity/slow": ("Time slows", "Thời gian chậm lại", 1.59),
    "eternity/resume": ("Time resumes", "Thời gian trôi trở lại", 1.06),
    "eternity/rift_open": ("Space splits", "Không gian nứt ra", "fracture/split"),
    "eternity/rift_close": ("Rift snaps shut", "Khe nứt đóng sập", 1.33),
    "eternity/dust": ("Stardust scatters", "Bụi sao tỏa ra", 1.82),
    "eternity/pulse": ("Cosmic energy pulses", "Năng lượng vũ trụ dao động", "fracture/pulse"),
    "eternity/trail": ("Crystal glides past", "Tinh thể lướt qua", 4.1),
    "eternity/absorption": ("Relic absorbs the crystal", "Cổ vật hấp thụ tinh thể", 1.81),
    "eternity/seal": ("Eternity is sealed", "Phong ấn vĩnh hằng", 1.25),
    "eternity/extract": ("Dragon's power escapes", "Sức mạnh rồng thoát ra", 2.09),
}


def catalog():
    entries, renders = {}, []
    for key, (en, vi, sources) in EFFECTS.items():
        files = []
        group = sources if isinstance(sources, tuple) else (sources,)
        for n, source in enumerate(group, 1):
            if isinstance(source, str):
                files.append(source)
            else:
                path = f"relic/{key}" + (f"_{n}" if len(group) > 1 else "")
                files.append(path)
                renders.append((path, key, source, n))
        entries["relic." + key.replace("/", ".")] = [en, vi, files]
    return entries, renders


class Foley:
    """Small modal resonator, aperiodic air and contact models in seconds/Hz."""

    def __init__(self, ffmpeg, path, seconds, loop):
        self.ffmpeg = ffmpeg
        self.rand = Random(path).uniform
        self.overlap = round(.43 * RATE) if loop else 0
        self.size = round(seconds * RATE) + self.overlap
        self.duration = self.size / RATE
        self.mix = [0.] * self.size

    def tone(self, at, length, hz, end, gain, attack=.003, decay=4, wobble=0):
        # Sweep exponentially out of the initial transient, with a bending tail.
        base = round(at * RATE)
        n = round(length * RATE)
        inc = tau * end / RATE
        slope = tau * (hz - end) / RATE
        drift = exp(-5/n)
        amp = exp(-decay/n)
        phase = 0
        ramp = 1/max(1, attack*RATE)
        for i in range(min(n, self.size-base)):
            phase += inc + slope
            slope *= drift
            offset = wobble*sin(i*.00088) if wobble else 0
            self.mix[base+i] += gain*min(1, i*ramp, (n-i)*.005)*sin(phase + offset)
            gain *= amp

    def noise(self, at, length, low, high, gain, attack=.004, decay=5):
        # Filter turbulence into a band. Low bands modulate slowly to model gusts.
        base, n = round(at*RATE), round(length*RATE)
        a, b = 1-exp(-tau*low/RATE), 1-exp(-tau*high/RATE)
        gain *= 1/sqrt(b)
        amp = exp(-decay/n)
        ramp = 1/max(1, attack*RATE)
        x = y = wind = 0
        for i in range(min(n, self.size-base)):
            if i % 960 == 0:
                target = self.rand(.61, 1.28)
            wind += .002*(target-wind)
            x += b*(self.rand(-1., 1.)-x)
            y += a*(x-y)
            self.mix[base+i] += (x-y)*wind*gain*min(1, i*ramp, (n-i)*.004)
            gain *= amp

    def stem(self, name, gain, start=0, speed=1, offset=0, reverse=False):
        frames = array('f', subprocess.check_output([self.ffmpeg, '-v', 'error', '-i',
                str(SOUNDS/(name+'.ogg')), '-ac', '1', '-ar', str(round(RATE/speed)), '-f', 'f32le', '-']))
        if reverse:
            frames.reverse()
        base = round(start*RATE)
        clip = frames[round(offset*RATE):][:self.size-base]
        for i, sample in enumerate(clip):
            self.mix[base+i] += gain*sample*min(1, i/240, (len(clip)-i)/2600)

    def strike(self, at, hz, gain, length=.47, glass=False):
        # Inharmonic modes of a heavy metal plate or a brittle crystal.
        ratios = (1, 2.662, 4.19, 5.68) if glass else (1, 1.43, 1.94, 3.79, 5.87, 8.34)
        for j, ratio in enumerate(ratios):
            freq = hz*ratio*self.rand(.988, 1.012)
            if freq < 11900:
                self.tone(at, length, freq*1.012, freq, gain/(1+j*.9), .001, 5+j*.72)
        self.noise(at, .049, 560, 9900, gain*1.35, .0004, 6)

    def chips(self, at, span, count, hz, gain, glass=False):
        for _ in range(count):
            t = self.rand(0, 1)**1.44
            self.strike(at+t*span, hz*self.rand(.49, 1.89), gain*self.rand(.25, 1)*(1-.59*t),
                        self.rand(.09, .51) if glass else self.rand(.032, .118), glass)

    def thud(self, at, hz=51, gain=.65, length=.75):
        self.tone(at, length, hz*2.42, hz, gain, .005, 5)
        self.noise(at, length, 31, hz*4, gain*1.73, .006)

    def exhale(self, at, span, hz, gain):
        self.noise(at, span, hz, hz*3.7, gain, span*.22, 2.8)
        self.noise(at+.05, span*.87, hz*4.6, hz*11, gain*.4, span*.16, 3)
        self.tone(at, span, hz*.74, hz*.52, gain*.39, span*.3, 3, 1.4)

    def finish(self, path):
        # Early reflections, longer for supernatural transients than for hand foley.
        mix = self.mix
        chamber = ('/' in path[6:] or path.endswith(('convergence', 'awakened')))
        for delay, wet in ((.019, .14), (.047, -.091), (.141, .13 if chamber else .04)):
            d = round(delay*RATE)
            for i in range(d, len(mix)):
                mix[i] += wet*mix[i-d]
        # High-pass at 25 Hz, then blend both ends well inside the sustained source.
        state = 0
        for i, x in enumerate(mix):
            state += .003267*(x-state)
            mix[i] -= state
        w = self.overlap
        if w:
            for i in range(w):
                a = pi*.5*i/w
                mix[i-w] = mix[i-w]*cos(a) + mix[i]*sin(a)
            mix = mix[w:]
        else:
            for i in range(1400):
                mix[i] *= min(1, i/96)
                mix[-1-i] *= i/1400
        rms = sqrt(sum(x*x for x in mix)/len(mix))
        level = (.111 if w else .153)/rms
        pcm = array('f', (.75*tanh(level*x) for x in mix))
        dest = SOUNDS/(path+'.ogg')
        dest.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run([self.ffmpeg, '-y', '-v', 'error', '-f', 'f32le', '-ac', '1', '-ar', str(RATE),
                        '-i', '-', '-c:a', 'libvorbis', '-q:a', '6', '-fflags', '+bitexact', str(dest)],
                       input=pcm.tobytes(), check=True)


def loop(f, key):
    # Layers remain independent and can be faded out between any two server ticks.
    lane = {'energy_flow': (76, 350), 'channel_loop': (52, 510), 'channel_beam': (96, 880),
            'abyssal/trail': (61, 412), 'destruction/trail': (42, 359), 'eternity/trail': (114, 1100)}
    root, air = lane[key]
    n = f.duration
    f.noise(0, n+.12, root, air, .44, .005, 0)
    f.tone(0, n+.12, root, root*1.01, .14, .007, 0, .65)
    f.tone(0, n+.12, root*2.03, root*1.992, .062, .008, 0, 1.18)
    if key.endswith('/trail'):
        f.stem('domain/'+key.split('/')[0], .42, offset=2.1)
    if key == 'destruction/trail':
        f.noise(0, n+.12, 1200, 3500, .19, .006, 0)
        f.chips(0, n, 102, 417, .36)
    elif key == 'eternity/trail':
        f.chips(0, n, 29, 944, .084, True)
        f.tone(0, n+.12, 485, 489, .042, .003, 0, 1.45)
    elif key == 'abyssal/trail':
        for t in (.19, 1.64, 2.83):
            f.exhale(t, 1.4, 264, .41)
    elif key == 'channel_beam':
        for k in range(21):
            f.tone(.214*k, .291, 265, 183, .116, .042, 3, .46)
        f.noise(0, n+.12, 1430, 4100, .14, .009, 0)
    elif key == 'channel_loop':
        for k in range(9):
            f.thud(.57*k, 84, .24, .45)
        f.stem('ritual/sovereign_charge', .28, .53, 1.05)
    else:
        f.chips(.1, n-.3, 13, 528, .062, True)


def relic(f, key, variation):
    d = f.duration
    if key in ('equip', 'unequip', 'claim'):
        hz = {'equip': 328, 'unequip': 169, 'claim': 626}[key]
        t = (.063, .109, .048)[variation-1]
        f.noise(0, .37, 82, 841, .76, .037)
        f.strike(t, hz*f.rand(.91, 1.1), .38, .39, key == 'claim')
        f.strike(t+.034, hz*.54, .23, .27)
        f.thud(t, 89, .21, .3)
        if key == 'claim':
            f.chips(t, .19, 4, 951, .218, True)
    elif key in ('shell_open', 'shell_close', 'fragment_rotate', 'materialize'):
        timings = {'shell_open': (.01, .097, .19, .36, .56),
                   'shell_close': (.02, .159, .25, .33, .39),
                   'fragment_rotate': (.02, .071, .14, .221, .32, .442),
                   'materialize': (.01, .16, .221, .4, .61, .63, .82, 1.08)}[key]
        f.noise(0, d, 115, 1890, .52, .19, 2.93)
        for j, t in enumerate(timings):
            f.strike(t, f.rand(394, 791) if key == 'fragment_rotate' else f.rand(124, 369), .27, .34)
            f.noise(t, .148, 840, 4120, .25)
        f.stem('ritual/sovereign_armor_lock', .72, timings[-1], .79)
        if key != 'fragment_rotate':
            f.thud(timings[-1], 69, .33, .39)
    elif key in ('socket_lock', 'socket_unlock'):
        locked = key == 'socket_lock'
        t = (.083, .045, .127)[variation-1] if locked else .21
        f.noise(0, t+.03, 580, 1880, .61, t*.29, .98)
        f.strike(.007, f.rand(444, 721), .17, .127)
        f.strike(t, f.rand(165, 295) if locked else 438, .39, .38)
        f.stem('ritual/sovereign_armor_lock', .91, t, f.rand(.89, 1.22), reverse=not locked)
    elif key == 'crystal_vibrate':
        f.strike(.019, 673, .26, 1.34, True)
        f.tone(.04, 1.2, 662, 681, .19, .16, 3, .83)
        f.tone(.071, 1.18, 678, 672, .17, .12, 2.8, .31)
    elif key == 'core_pulse':
        f.thud(.006, 72, .54, .63)
        f.stem('ritual/sovereign_heartbeat', .71, .011, 1.24)
        f.tone(.013, .53, 415, 120, .18)
    elif key in ('channel_cancel', 'power_down'):
        f.tone(0, d, 342 if key == 'channel_cancel' else 157, 48, .26, .021, 3.8, .82)
        f.noise(.008, d*.74, 160, 1600, .51, .037)
        if key == 'channel_cancel':
            f.stem('ritual/sovereign_release', .79, 0, 1.19, .92, True)
            f.strike(.629, 151, .39, .23)
    elif key == 'soul_binding':
        f.exhale(0, d, 328, .69)
        f.stem('abyssal_warden/echo', .49, 0, 1.17)
        f.strike(.38, 568, .17, .58, True)
    elif key == 'suction':
        f.noise(0, d, 67, 2400, .79, .173, .22)
        f.tone(0, d, 40, 341, .28, .21, .9)
    elif key == 'convergence':
        f.thud(.002, 39, 1.1, 1.94)
        f.stem('ritual/sovereign_release', .87, .015, .85)
        f.strike(.014, 121, .39, 1.12)
        f.chips(.08, .82, 12, 744, .17, True)
    elif key == 'awakened':
        f.stem('ritual/sovereign_rebirth', .58, 0, .81)
        f.exhale(.01, d, 211, .29)
        f.strike(.261, 419, .23, 2.77, True)
        f.chips(.11, 2.26, 22, 1140, .078, True)
    else:
        raise ValueError(key)


def abyssal(f, key, variation):
    d = f.duration
    if key == 'heartbeat':
        hz = f.rand(43, 62)
        t = (.163, .121, .194)[variation-1]
        f.thud(.004, hz, .72, .258)
        f.thud(t, hz*1.29, .46, .23)
        f.stem('abyssal_warden/heartbeat', .59, 0, f.rand(1.15, 1.43))
    elif key == 'breath':
        f.exhale(0, 1.11, 209, .51)
        f.exhale(1.18, 1.27, 127, .84)
        f.stem('abyssal_warden/ambient1', .54, .21, .76)
    elif key == 'soul':
        f.stem('abyssal_warden/summon', .66, 0, 1.14)
        f.exhale(0, d, 393, .42)
        for hz in (234, 477, 801):
            f.tone(.047, 1.6, hz*.67, hz, .079, .371, 2.5, 1.79)
    elif key == 'sculk':
        f.stem('abyssal_warden/spikes', .38, 0, .85)
        f.chips(.008, .97, 35, 218, .17)
        for i in range(15):
            f.tone(i*.07, .149, f.rand(163, 305), f.rand(462, 813), .087, .003)
    elif key == 'wave':
        f.stem('abyssal_warden/sonic_boom', .73, 0, 1.02)
        f.thud(.007, 43, .43, 1.18)
        f.tone(.02, 1.31, 372, 121, .23, .02, 4.1, 1.41)
    elif key == 'heart':
        f.stem('abyssal_warden/echo', .74, 0, 1.18)
        f.exhale(.03, .86, 262, .65)
        f.thud(.613, 62, .47, .46)
        f.thud(.824, 74, .36, .45)
    elif key == 'absorption':
        f.stem('abyssal_warden/sonic_charge', .76, 0, 1.38)
        f.exhale(0, d, 338, .35)
        f.thud(.81, 51, .44, .63)
    elif key == 'seal':
        f.thud(.005, 64, .38, .56)
        f.strike(.031, 141, .31, .72)
        f.stem('abyssal_warden/heartbeat', .63, .062, 1.19)
    elif key == 'extract':
        f.stem('abyssal_warden/burrow', .54, 0, .87)
        f.exhale(.17, 1.78, 181, .69)
        f.tone(.25, 1.41, 62, 247, .14, .26, 2.94, .86)
    else:
        raise ValueError(key)


def destruction(f, key):
    d = f.duration
    if key == 'bones':
        for t in (.01, .046, .188, .43, .49, .7):
            f.chips(t, .112, 6, 297, .28)
            f.noise(t, .132, 258, 5240, .47, .001)
    elif key == 'growl':
        f.stem('entities/wither/idle1', .71, 0, .89)
        f.stem('entities/wither/idle3', .21, .029, 1.18)
        f.exhale(.05, 1.74, 87, .59)
    elif key == 'flame':
        f.noise(.002, 1.7, 51, 450, .87, .026, 3.08)
        f.noise(.056, 1.64, 531, 2441, .52, .113, 3.21)
        f.chips(0, 1.42, 78, 194, .19)
    elif key == 'ash':
        f.noise(.02, d, 960, 4430, .27, .19, 3.1)
        for _ in range(68):
            f.noise(f.rand(.01, 1.37), f.rand(.021, .121), 1103, 7900, f.rand(.061, .44), .001)
    elif key == 'lava':
        f.noise(0, d, 49, 512, .39, .141, 1.9)
        for _ in range(25):
            t, hz = f.rand(.01, 1.6), f.rand(48, 143)
            f.tone(t, .163, hz, hz*2.14, .27)
            f.noise(t, .081, 371, 1670, .21)
    elif key == 'merge':
        for t, hz in ((.003, 136), (.109, 97), (.227, 51)):
            f.thud(t, hz, .39, .77)
        f.stem('entities/wither/possess', .28, .25, 1.14)
        f.chips(.24, 1.23, 46, 316, .16)
    elif key == 'arc':
        for _ in range(round(d*37)):
            t = f.rand(.001, d-.06)
            f.noise(t, f.rand(.018, .057), 500, 12700, .51, .0002)
            f.tone(t, .07, f.rand(810, 4190), f.rand(193, 781), .17, .0007)
        f.noise(0, d, 151, 1071, .55)
    elif key == 'absorption':
        f.noise(0, d, 91, 2073, .71, .42, 1.92)
        f.chips(.021, .96, 43, 166, .21)
        f.stem('entities/wither/deflect_skull', .61, .31, 1.16)
    elif key == 'seal':
        f.stem('ritual/sovereign_armor_lock', .74, .053, .62)
        f.strike(.018, 109, .28, .67)
        f.noise(.037, d, 131, 2401, .62)
        f.chips(.026, .47, 19, 221, .21)
    elif key == 'extract':
        f.stem('entities/wither/possess', .32, 0, .89)
        f.stem('entities/wither/idle2', .23, .196, 1.32)
        f.chips(.006, 1.17, 22, 235, .175)
        f.thud(.015, 73, .39)
    else:
        raise ValueError(key)


def eternity(f, key):
    d = f.duration
    if key == 'echo':
        # Breath, uneven glottal pulses and a reflected throat resonance.
        f.exhale(0, d, 128, .88)
        t = .054
        while t < 1.91:
            hz = 71 + 29*sin(t*2.49) + f.rand(-4, 4)
            g = .31*min(1, t*3, (1.91-t)*1.21)
            f.tone(t, .028, 304, 233, g, .001)
            f.tone(t, .022, 988, 752, g*.49, .002)
            f.tone(t+.347, .053, 223, 137, g*.51)
            t += 1/hz
        f.tone(.018, 2.27, 172, 58, .23, .28, 3.04, 1.42)
    elif key == 'chime':
        for t, hz in ((.002, 601), (.042, 612), (.123, 1378)):
            f.strike(t, hz, .24, 1.76, True)
        f.chips(.02, .65, 8, 1300, .107, True)
    elif key in ('slow', 'resume'):
        down = key == 'slow'
        for j, hz in enumerate((98, 177, 432, 743)):
            first, last = (hz, hz*.36) if down else (hz*.36, hz)
            f.tone(.012*j, d, first, last, .21/(1+j*.56), .084, 3.37, .31)
        f.noise(0, d, 173, 1361, .27, d*.24, 2.87)
        f.chips(.003 if down else .33, .43, 6, 553, .081, True)
    elif key == 'rift_close':
        f.stem('ritual/sovereign_fracture', .57, 0, 1.51, .59, True)
        f.strike(.736, 164, .38, .47)
        f.chips(.769, .26, 10, 992, .17, True)
    elif key == 'dust':
        f.chips(.001, 1.53, 39, 1204, .11, True)
        f.noise(0, d, 791, 5300, .083, .12, 3.1)
    elif key == 'absorption':
        f.stem('domain/eternity', .51, 0, 1.26, 4.12)
        f.tone(.06, d, 220, 67, .21, .157, 2.4, .82)
        f.chips(.083, 1.26, 17, 779, .119, True)
    elif key == 'seal':
        f.strike(.016, 286, .31, 1.07, True)
        f.strike(.059, 1021, .128, .97, True)
        f.thud(.003, 79, .27, .41)
    elif key == 'extract':
        f.stem('ritual/sovereign_fracture', .41, .014, .72)
        f.exhale(.041, d, 181, .47)
        f.chips(.019, 1.61, 22, 622, .154, True)
    else:
        raise ValueError(key)


def render(ffmpeg, path, key, seconds, variant):
    family, _, name = key.rpartition('/')
    f = Foley(ffmpeg, path, seconds, name in LOOPS)
    if name in LOOPS:
        loop(f, key)
    elif family == 'abyssal':
        abyssal(f, name, variant)
    elif family == 'destruction':
        destruction(f, name)
    elif family == 'eternity':
        eternity(f, name)
    else:
        relic(f, name, variant)
    f.finish(path)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--ffmpeg', default='ffmpeg')
    parser.add_argument('--catalog', type=Path)
    args = parser.parse_args()
    events, jobs = catalog()
    for job in jobs:
        render(args.ffmpeg, *job)
    if args.catalog:
        args.catalog.write_text(json.dumps(events, ensure_ascii=False, indent=2), encoding='utf8')
