#!/usr/bin/env python3
"""Resource-level checks; does not claim a Minecraft render/runtime test."""

import json
import math
import pathlib
import re
import struct

ROOT = pathlib.Path(__file__).resolve().parents[3]
JAVA = ROOT / 'src/main/java'
ASSETS = ROOT / 'src/main/resources/assets/shenronvoid'
checks = 0


def check(condition, label):
    global checks
    checks += 1
    if not condition:
        raise AssertionError(label)


animations = json.loads((ASSETS / 'animations/entity/shenron_phase1.animation.json').read_text())['animations']
models = [ASSETS / 'geo/entity' / name for name in (
    'shenron_phase1.geo.json', 'shenron_phase2.geo.json', 'shenron_sovereign.geo.json')]
bones = {bone['name'] for model in models
         for geometry in json.loads(model.read_text())['minecraft:geometry']
         for bone in geometry['bones']}
check(bool(bones), 'Shenron models have a skeleton')

for path in (JAVA / 'com/bich/shenron').rglob('*.java'):
    for name in set(re.findall(r'animation\.shenron\.[a-z0-9_]+', path.read_text(errors='replace'))):
        check(name in animations, f'{path.name}: animation {name} exists')

for name, clip in animations.items():
    check(float(clip.get('animation_length', 1.0)) > 0, f'{name}: positive clip duration')
    for bone, channels in clip.get('bones', {}).items():
        check(bone in bones, f'{name}: rig bone {bone}')

        def validate_scalars(value):
            if isinstance(value, dict):
                for nested in value.values():
                    validate_scalars(nested)
            elif isinstance(value, list):
                for nested in value:
                    validate_scalars(nested)
            elif isinstance(value, (float, int)):
                check(math.isfinite(value), f'{name}/{bone}: finite frame')

        validate_scalars(channels)

for clip in ('idle', 'walk', 'hover', 'fly', 'attack', 'awaken'):
    check('animation.shenron.' + clip in animations, f'Shenron {clip} clip')

for png in (
    'textures/gui/shenron_bossbar/shenron_bossbar_background.png',
    'textures/gui/shenron_bossbar/shenron_bossbar_fill.png',
    'textures/gui/shenron_bossbar/shenron_bossbar_overlay.png'):
    content = (ASSETS / png).read_bytes()
    check(content[:8] == b'\x89PNG\r\n\x1a\n', f'{png}: PNG signature')
    width, height, depth, color = struct.unpack_from('>IIBB', content, 16)
    check((width, height, depth, color) == (1024, 200, 8, 6),
          f'{png}: RGBA 1024x200 UV atlas')

sound_events = json.loads((ASSETS / 'sounds.json').read_text())
for event, data in sound_events.items():
    for sound in data.get('sounds', []):
        path = sound if isinstance(sound, str) else sound['name']
        if path.startswith('minecraft:'):
            continue
        path = path.removeprefix('shenronvoid:')
        check((ASSETS / 'sounds' / (path + '.ogg')).is_file(),
              f'{event}: {path}.ogg exists')

death_source = (JAVA / 'com/bich/shenron/entity/ShenronBossEntity.java').read_text()
check('DEATH_CHARGE_DURATION = 200' in death_source, '200-tick final charge')
check('DEATH_CINEMATIC_DURATION = 400' in death_source, '400-tick death scene')
check('AWAKENING_DURATION = 200' in death_source, '200-tick awakening')

print(f'PASS: {checks} Shenron animations, rig bones, HUD UV, sounds, and cinematic invariants.')
