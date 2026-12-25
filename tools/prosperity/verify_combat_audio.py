# SPDX-License-Identifier: AGPL-3.0-only
# Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
"""Decode the active Sound / GTMD bank and optionally compare it with a built runtime JAR.

python -B -X utf8 tools/prosperity/verify_combat_audio.py [path/to/gtsr.jar]
Requires numpy and soundfile. This is a read-only check. A loop still needs a listening pass.
"""
from argparse import ArgumentParser
from io import BytesIO
import json
from pathlib import Path
from zipfile import ZipFile

import numpy as np
import soundfile as sf


RESOURCES = Path(__file__).resolve().parents[2] / 'src/main/resources'
BANK = 'assets/gtsr/sounds/'
REGISTRY = BANK[:-1] + '.json'
SCORES = {kind + '.battle' for kind in ('colossus', 'hive', 'silent_king', 'antimeme', 'court')}
MOTORS = {'weapons.' + key for key in ('gatling_motor', 'singularity_loop', 'containment_loop', 'beam_loop')}


def check(ok, reason):
    if not ok:
        raise ValueError(reason)


def read_bank(entries):
    files = {}
    for event, spec in entries.items():
        score = event in SCORES
        for raw in spec['sounds']:
            source = {'name': raw} if isinstance(raw, str) else raw
            name = source['name'].removeprefix('gtsr:')
            check(name.startswith(('music/', 'combat/', 'weapons/')) and '..' not in name, event)
            if score:
                check(spec['category'] == 'music' and source.get('stream') is True, event + ' must stream')
            files.setdefault(BANK + name + '.ogg', set()).add(event)
    check((SCORES | MOTORS) <= entries.keys(), 'Missing a looping event')
    check({key for key in entries if key.endswith('.battle')} == SCORES, 'Unexpected battle score')
    return files


def decode(name, events):
    score = bool(events & SCORES)
    with sf.SoundFile(BytesIO((RESOURCES / name).read_bytes())) as f:
        check(f.format == 'OGG' and f.subtype == 'VORBIS', name + ' codec')
        check(f.samplerate == 48000 and f.channels == (2 if score else 1), name + ' format')
        pcm = f.read(dtype='float32', always_2d=True)
        check(len(pcm) == f.frames and len(pcm) > 0, name + ' truncated')
    check(np.isfinite(pcm).all() and 0 < np.max(np.abs(pcm)) < 1, name + ' silence or clipping')
    if events & (SCORES | MOTORS):
        # Reject a splice sharper than the ordinary transients in the first second.
        delta = np.abs(pcm[0] - pcm[-1])
        reference = np.percentile(np.abs(np.diff(pcm[:48000], axis=0)), 99.98, axis=0)
        check(np.all(delta <= reference), name + ' discontinuous loop')
        print(f'{name}  {len(pcm) / 48000:.3f} s  seam={delta.max():.5f}')


def verify(jar=None):
    entries = json.loads((RESOURCES / REGISTRY).read_bytes())
    files = read_bank(entries)
    inactive = (RESOURCES / BANK / 'inactive-sounds.txt').read_text(encoding='utf8').splitlines()
    author = {p.relative_to(RESOURCES).as_posix() for p in (RESOURCES / BANK).rglob('*.ogg')}
    check(author == files.keys() | set(inactive) and not files.keys() & set(inactive), 'Source bank mismatch')
    for name, events in files.items():
        decode(name, events)
    if jar:
        with ZipFile(jar) as archive:
            check(json.loads(archive.read(REGISTRY)) == entries, 'Runtime registry mismatch')
            shipped = [n for n in archive.namelist() if n.startswith(BANK) and n.endswith('.ogg')]
            check(sorted(shipped) == sorted(files), 'Runtime bank mismatch')
            for name in shipped:
                check(archive.read(name) == (RESOURCES / name).read_bytes(), 'Changed payload ' + name)
    print(f'PASS events={len(entries)} payloads={len(files)} inactive={len(inactive)} jar={jar or "not checked"}')


if __name__ == '__main__':
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('jar', type=Path, nargs='?')
    verify(parser.parse_args().jar)
