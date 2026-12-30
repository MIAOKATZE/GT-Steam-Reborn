# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
# See LICENSE in the project root for all seven terms.
"""Decode the active Sound / GTMD bank and optionally compare it with a built runtime JAR.

python -B -X utf8 tools/prosperity/verify_combat_audio.py [path/to/gtsr.jar]
Add --royal-mix <royal_film output> to check the real private OpenAL mix and client volume settings.
Requires numpy and soundfile. This is a read-only check. A loop still needs a listening pass.
"""
from argparse import ArgumentParser
import csv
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
MOTORS = {'weapons.' + key for key in ('gatling_motor', 'coilgun_charge', 'singularity_loop', 'containment_loop', 'beam_loop')}
COMMANDS = {
    'silence': ('listen', 'breach', 'close'), 'meteor': ('lock', 'fall'), 'domain': ('out', 'in'),
    'pull': ('hit',), 'seal': ('first', 'second'), 'orbit': ('pass', 'cast'),
    'edict': ('close',), 'verdict': ('stamp', 'final'),
}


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
                check(spec['category'] == 'master' and source.get('stream') is True,
                      event + ' must stream on the master channel')
            files.setdefault(BANK + name + '.ogg', set()).add(event)
    for verb in ('attack', 'death', 'hurt', 'idle'):
        key = 'creature.slag_ridge_hunter.' + verb
        check(files[BANK + 'combat/' + key.replace('.', '_') + '.ogg'] == {key, 'creature.' + verb},
              key + ' compatibility mapping')
    lift = entries['king.throne.lift_1']['sounds']
    check(len(lift) == 1 and lift[0]['volume'] == .7943, 'First lift must stay 2 dB below the second')
    for place in ('bough', 'cistern', 'cinder', 'vault'):
        key = 'scene.' + place
        check(entries[key]['category'] == 'ambient' and files[BANK + 'combat/scene_' + place + '.ogg'] == {key},
              key + ' must be positional ambience, independent of the score')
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
    return pcm[:, 0]


def verify_foundry(cues):
    """No touchdown in the warning cue. Keep the eight-tick latch and neighbouring strokes distinct."""
    lock = 8
    check(len(cues['colossus.phase']) < 60 * 2400 * .85, 'The pressure release extends into the next phase')
    for k, windup in [('attack', 40), ('charge', 30), ('overload', 50), ('pressure', 30),
                      ('rail', 30), ('vice', 36), ('upheaval', 36)]:
        check(len(cues['colossus.' + k]) < (windup - lock) * 2400, k + ' masks the latch')
    for k, ticks in [('lock', lock), ('slam', 14), ('stomp', 10), ('strike', 8), ('brake', 21), ('vent', 55),
                     ('press', 14), ('shear', 14), ('jet', 15)]:
        cue = cues['colossus.' + k]
        # Account for the slowest playback rate before judging separation.
        pitch = {'lock': .9, 'slam': .89, 'strike': .91, 'stomp': .96, 'shear': .91, 'press': .96, 'jet': .96}
        check(len(cue) < ticks * 2400 * pitch.get(k, 1), k + ' overlaps the next stroke')
        check(np.max(np.abs(cue[:960])) > .05, k + ' missing immediate contact')


def verify_hive(cues):
    """A silenced worker leaves a real gap. Launch and landing transients cannot share a tail."""
    for event, ticks in [('answer', 10), ('release', 10), ('spore', 5), ('impact', 12), ('hatch', 10),
                         ('gust', 13), ('backwash', 13), ('shear', 13), ('tension', 13), ('snap', 14),
                         ('attack', 50), ('wings', 36), ('snare', 30),
                         ('chorus', 36), ('tide', 30),
                         ('launch', 40), ('summon', 36)]:
        name = 'hive.' + event
        check(0 < len(cues[name]) < ticks * 2400, name + ' masks the following action')
        if event in ('answer', 'release', 'spore', 'impact'):
            check(np.max(np.abs(cues[name][:960])) > .05, name + ' missing immediate contact')


def verify_court(cues):
    """Leave a clear gap between each announcement and the plane's closing sound."""
    for name, contact in [('boundary_erasure', 64), ('gravity_fold', 50), ('edict_projection', 44),
                          ('rift_storm', 52), ('mirror_plane', 52), ('tidal_lock', 56),
                          ('orbital_shear', 48), ('court_verdict', 60)]:
        check(len(cues[name]) < (contact - 6) * 2400 * .92, name + ' hides the arrest')
    for name, gap, pitch in [('lock', 6, 1), ('impact', 6, .934), ('sentence', 18, 1)]:
        check(len(cues[name]) < gap * 2400 * pitch, name + ' masks the next plane')
        check(np.max(np.abs(cues[name][:960])) > .05, name + ' missing contact')


def verify_aperture(cues):
    """Count in server ticks, including pitch at the oldest step and both ends of the forecast."""
    for k, ticks in [('attack', 30), ('excision', 32), ('inversion', 43), ('bolt', 40),
                     ('mirror', 38), ('gaze', 54), ('rewind', 29), ('paradox', 29)]:
        check(len(cues[k]) < ticks * 2400, k + ' obscures the iris contact')
    for k, pitch, gap in [('key', .91, 12), ('impact', .945, 12), ('erase', .89, 16)]:
        check(len(cues[k]) < gap * 2400 * pitch, k + ' obscures the next footprint')
        check(np.max(np.abs(cues[k][:960])) > .05, k + ' missing contact')


def verify_throne(cues):
    """The four lifts stop before contact. Judge strength by the first 180 ms, excluding falling stone."""
    check('king.throne' in cues, 'Missing throne windup')
    previous = 0
    for i in range(1, 5):
        lift, hit = f'king.throne.lift_{i}', f'king.throne.hit_{i}'
        check(lift in cues and hit in cues, f'Missing throne beat {i}')
        check(len(cues[lift]) == 11 * 2400, lift + ' must last 11 ticks')
        pcm = cues[hit]
        check(len(pcm) >= 8640 and np.max(np.abs(pcm[:960])) > .05, hit + ' missing immediate contact')
        level = np.mean(pcm[:8640] ** 2)
        check(level > previous, hit + ' must be stronger than the preceding contact')
        previous = level


def verify_crush(cues):
    """The clock releases two independent contacts. An interruption must never play a baked-in impact."""
    lead, load = cues['king.crush'], cues['king.crush.load']
    check(len(lead) == 14 * 2400 and len(load) == 16 * 2400, 'Crush wrist and pressure must meet on tick 14')
    first, ring = cues['king.crush.break'], cues['king.crush.roll']
    check(len(first) <= 28 * 2400 and len(ring) > len(first), 'Crush contacts overlap or lose the ring tail')
    for contact in (first, ring):
        check(np.max(np.abs(contact[:960])) > .05, 'Missing immediate crush contact')
        check(np.mean(contact[:8640] ** 2) > np.mean(load ** 2), 'Pressure drowns out the palm')


def verify_commands(cues):
    for name, suffixes in COMMANDS.items():
        base = 'king.' + name
        check(base in cues, base + ' lacks a windup')
        for suffix in suffixes:
            event = base + '.' + suffix
            check(event in cues, event + ' missing')
            if suffix not in ('listen', 'pass'):
                check(np.max(np.abs(cues[event][:1200])) > .025, event + ' late contact')
    check(len(cues['king.silence.listen']) == 12 * 2400, 'Listening window drift')
    for event, spacing in [('seal.first', 20), ('orbit.pass', 16), ('orbit.cast', 16),
                           ('edict.close', 14), ('verdict.stamp', 16)]:
        check(len(cues['king.' + event]) < spacing * 2400, event + ' masks the next beat')


def score_probes(reference):
    """Find the same music offset in independent parts of a take, including across a loop seam."""
    hz, width = 6000, 4500
    # Use one channel sum for both sources. Native streams are stereo but the listener may fold to mono.
    def mono(path, at=None):
        with sf.SoundFile(path) as f:
            rate = f.samplerate
            if at is not None:
                f.seek(round(at * rate))
            pcm = f.read(-1 if at is None else 3 * rate, dtype='float32', always_2d=True)
        check(pcm.shape[1] == 2 and rate in (44100, 48000), f'Unexpected stereo mix at {path}')
        times = np.arange(len(pcm) * hz // rate) * (rate / hz)
        a = times.astype(np.int32)
        left = pcm.mean(axis=1)
        return left[a] + (times - a) * (left[a + 1] - left[a])

    music = mono(reference)
    n = len(music)
    check(n > width, 'Reference score is shorter than a probe')
    spectrum = np.fft.rfft(music)
    power = np.r_[0., np.cumsum(np.r_[music, music[:width-1]] ** 2)]
    norm = np.sqrt(np.maximum(1e-12, power[width:] - power[:-width]))

    def match(path, seam=None):
        clip = mono(path, None if seam is None else seam - 1.5)
        offsets = {}
        for start in range(0, len(clip) - width + 1, width):
            window = clip[start:start + width]
            energy = np.linalg.norm(window)
            if energy < .001:
                continue
            corr = np.fft.irfft(spectrum * np.fft.rfft(window, n=n).conj(), n=n) / (norm * energy)
            peak = int(np.argmax(corr))
            if corr[peak] >= .2:
                offsets[start] = (peak - start) % n
        if seam is not None:
            # The two outer windows are entirely on opposite sides of the boundary. Measure
            # the music clock itself so a loud attack cannot hide a stalled decoder.
            check(0 in offsets and 3 * width in offsets, f'Lost score around {seam:.2f}s')
            before, after = offsets[0], offsets[3 * width]
            gap = ((before - after + n // 2) % n - n // 2) / hz
            check(-.015 <= gap <= .120, f'Loop at {seam:.2f}s lost {gap * 1000:.1f} ms of playback')
            print(f'Loop at {seam:.2f}s  measured music clock gap={gap * 1000:.1f} ms')
            return
        offsets = offsets.values()
        # A single loud drum can resemble a combat hit. Require the music clock to keep advancing.
        return max((sum(abs((other - at + n // 2) % n - n // 2) <= .025 * hz for other in offsets)
                    for at in offsets), default=0)
    return match


def verify_royal_mix(root):
    """An event alone can be a muted or failed stream. Verify the samples actually delivered by OpenAL."""
    with (root / 'music.tsv').open(encoding='utf-8-sig', newline='') as f:
        events = list(csv.DictReader(f, delimiter='\t'))
    score = [e for e in events if e['sound'] == 'gtsr:silent_king.battle']
    starts = [e for e in score if e['type'] == 'event' and e['result'] == 'allowed']
    check(starts, 'Expected an accepted king stream')
    check(all(e['category'] == 'MASTER' and float(e['master']) > 0 and float(e['music']) == 0 for e in score),
          'Expected MASTER playback with the music slider at zero')
    check(any(e['type'] == 'poll' and e['playing'] == 'true' and float(e['volume']) > .56 for e in score),
          'Battle score never reached playback gain')
    check(score[-1]['type'] == 'exit' and score[-1]['playing'] == 'false', 'Score still playing after exit')
    # The recorder keeps observing after the fade. Vanilla is entitled to start again in that quiet tail.
    start = int(starts[0]['wallMs'])
    last_live = max(int(e['wallMs']) for e in score if e['playing'] == 'true' and float(e['volume']) > 0)
    for e in events:
        if e['sound'].startswith('minecraft:music.') and start < int(e['wallMs']) <= last_live:
            check(e['result'] == 'blocked', 'Vanilla music entered the encounter mix')
    takes = sorted(root.glob('take-??-s??'))
    check(len(takes) >= len(json.loads((root / 'plan.json').read_bytes())['shots']) > 0, 'Missing film takes')
    reference = RESOURCES / BANK / 'music/silent_king.ogg'
    match = score_probes(reference)
    # A native source can be removed at EOF. Permit at most one prompt full-gain recovery
    # at a real loop boundary, and independently check the PCM on both sides of every loop.
    mix = root / 'game.wav'
    info = sf.info(mix)
    check(info.channels == 2 and info.subtype == 'PCM_16', 'Expected the original OpenAL stereo mix')
    period = sf.info(reference).duration
    cursor = lambda e: int(e['waveBytes']) / (4 * info.samplerate)
    first = cursor(starts[0])
    recoveries = set()
    for event in starts[1:]:
        elapsed = cursor(event) - first
        cycle = round(elapsed / period)
        check(cycle > 0 and cycle not in recoveries and abs(elapsed - cycle * period) < .5
              and float(event['volume']) > .56, f'Unexpected battle score restart after {elapsed:.3f}s')
        recoveries.add(cycle)
    end = cursor(next(e for e in score if e['type'] == 'exit'))
    for seam in np.arange(first + period, end - 1.5, period):
        match(mix, seam)
    for take in takes:
        hits = match(take / 'shot.wav')
        check(hits >= 2, f'{take.name} no consistent battle music in OpenAL mix')
        print(f'{take.name}  matching music windows={hits}')
    print(f'PASS master-only score, {len(takes)} live takes, stopped after exit')


def verify_squads(cues):
    """Measure decoded audio against the same ticks the live caster reads, including the short DI-11 branch."""
    models = RESOURCES / 'assets/gtsr/liminal'
    for code in (models / 'active-models.txt').read_text(encoding='utf8').split():
        if not code.startswith(('dr-', 'di-')):
            continue
        behavior = json.loads((models / code / 'code/behavior.json').read_bytes())
        bank = 'entity.' + code + '.'
        attack = cues[bank + 'attack']
        impact = cues[bank + 'impact']
        check(np.max(np.abs(impact[:1440])) > .08, code + ' late contact')
        for skill in behavior['skills']:
            hits = sorted({e['at'] for e in skill['events'] if e['type'] in ('damage', 'projectile')})
            if not hits:
                continue
            name = code + '/' + str(skill.get('id', skill['clip']))
            check(len(attack) < hits[0] * 2400 * .98, name + ' warning masks first contact')
            for first, second in zip(hits, hits[1:]):
                check(len(impact) < (second - first) * 2400 * .965, name + ' overlaps the following strike')
            if code == 'dr-11':
                check(len(cues[bank + 'mend']) < hits[0] * 2400 * .98, name + ' heal overlaps response')
    check(len(cues['entity.di-10.parry']) < 8 * 2400, 'Mirror catch masks the return')
    for actor, contacts in [('di-10', ('parry', 'return', 'shatter')), ('dr-14', ('impact', 'splash')),
                            ('dr-11', ('mend', 'healed'))]:
        names = ['entity.' + actor + '.' + key for key in contacts]
        for i, left in enumerate(names):
            for right in names[:i]:
                check(not np.array_equal(cues[left], cues[right]), left + ' reuses ' + right)


def verify(jar=None):
    entries = json.loads((RESOURCES / REGISTRY).read_bytes())
    files = read_bank(entries)
    inactive = (RESOURCES / BANK / 'inactive-sounds.txt').read_text(encoding='utf8').splitlines()
    author = {p.relative_to(RESOURCES).as_posix() for p in (RESOURCES / BANK).rglob('*.ogg')}
    check(author == files.keys() | set(inactive) and not files.keys() & set(inactive), 'Source bank mismatch')
    king, foundry, hive, aperture, court, squads = {}, {}, {}, {}, {}, {}
    for name, events in files.items():
        pcm = decode(name, events)
        for event in events:
            if event.startswith(('entity.di-', 'entity.dr-')):
                squads[event] = pcm
            if event.startswith('entity.do-01.'):
                court[event.removeprefix('entity.do-01.')] = pcm
            if event.startswith('entity.do-02.'):
                aperture[event.removeprefix('entity.do-02.')] = pcm
            if event.startswith('hive.') and event not in SCORES:
                hive[event] = pcm
            if event.startswith('colossus.') and event not in SCORES:
                foundry[event] = pcm
            if event.startswith(('king.throne', 'king.crush')) or (
                    event.startswith('king.') and event.split('.')[1] in COMMANDS):
                lifts = {'king.throne.lift_1', 'king.throne.lift_3'}
                shared = event in lifts
                expected = 'king.throne.lift_3' if shared else event
                check(events == (lifts if shared else {event}) and name == BANK + 'combat/' + expected.replace('.', '_') + '.ogg',
                      event + ' has an unexpected recording')
                king[event] = pcm
            if event.startswith('oathguard.'):
                squads[event] = pcm
    check(len(squads['oathguard.attack']) < 14 * 2400 * .8, 'Guard windup overlaps the swing')
    for release in ('cut', 'thrust'):
        check(np.max(np.abs(squads['oathguard.' + release][:960])) > .05, 'Guard release lacks contact')
    verify_squads(squads)
    verify_court(court)
    verify_aperture(aperture)
    verify_hive(hive)
    verify_foundry(foundry)
    verify_throne(king)
    verify_crush(king)
    verify_commands(king)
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
    parser.add_argument('--royal-mix', type=Path, help='Check master-only playback in a completed single-player recording')
    args = parser.parse_args()
    verify(args.jar)
    if args.royal_mix:
        verify_royal_mix(args.royal_mix)
