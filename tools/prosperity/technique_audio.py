# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
# See LICENSE in the project root for all seven terms.
"""Build the finite combat layers. Requires ToolGT-音效工程, NumPy, SciPy and soundfile >= 0.13.

By default, regenerate in memory and verify the checked-in sounds. --write publishes only the listed layers.
--masters points to the local lossless production bank, never to shipped Oggs. --report writes measurements.
"""
from argparse import ArgumentParser
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
import sys
import zlib

import numpy as np
from scipy import signal
import soundfile as sf

REPO = Path(__file__).resolve().parents[2]
SOUNDS = REPO / 'src/main/resources/assets/gtsr/sounds'
TOOL = REPO.parent / 'ToolGT-音效工程'
sys.path[:0] = [str(TOOL), str(TOOL / 'landmark_foley')]
from audio_engine import RATE, CRC
from studio import authored, render

BANK = ('colossus.bedrock', 'colossus.buckle', 'king.weight', 'king.plunge',
        'entity.do-01.shale', 'hive.vesicle', 'entity.do-02.blade', 'entity.do-01.hush',
        'colossus.vice', 'colossus.overload', 'colossus.pressure', 'colossus.rail',
        'hive.shell', 'king.knuckle', 'entity.do-02.shutter', 'entity.do-01.rend')


def encode(pcm, quality):
    """Use ToolGT's stable serial convention with libsndfile's per-layer quality control."""
    target = BytesIO()
    sf.write(target, pcm, RATE, format='OGG', subtype='VORBIS', compression_level=1-quality/10)
    data = bytearray(target.getvalue())
    serial = sha256(pcm.astype('<f4').tobytes()).digest()[:4]
    i = 0
    while i < len(data):
        if data[i:i+4] != b'OggS':
            raise ValueError('Bad Vorbis page')
        h = i + 27 + data[i+26]
        end = h + sum(data[i+27:h])
        data[i+14:i+18] = serial
        data[i+22:i+26] = bytes(4)
        checksum = 0
        for v in data[i:end]:
            checksum = ((checksum << 8) & 0xffffffff) ^ CRC[(checksum >> 24) ^ v]
        data[i+22:i+26] = checksum.to_bytes(4, 'little')
        i = end
    return bytes(data)


def band(x, low, high):
    return signal.sosfilt(signal.butter(3, (low, high), fs=RATE, btype='bandpass', output='sos'), x)


def norm(x):
    return x / np.max(np.abs(x))


def contact(name, seed, gestures):
    profile = authored(dict(brief=name, gestures=gestures))
    return norm(render('dry', profile, seed=seed, point_limit=len(gestures), stages=None))


def samples(seconds):
    return np.arange(round(seconds * RATE)) / RATE


def add(track, at, value):
    pos = round(at * RATE)
    take = min(len(value), len(track) - pos)
    if take > 0:
        track[pos:pos+take] += value[:take]


def body(t, f0, tail, bend, decay):
    phase = tail*t + (f0-tail)*bend*(1-np.exp(-t/bend))
    return np.sin(2*np.pi*phase)*np.exp(-t/decay)


def layers():
    # Three independent dry contacts. All time/level/spectrum points are handwritten.
    strike = contact('钢梁弯折', 310, [(0,-45,5200,.90), (1,-1,3900,1.28), (9,-8,1370,1.1),
                                      (25,-18,440,.85), (49,-9,2130,.88), (79,-22,770,.75), (145,-55,630,.87)])
    splinter = contact('石片迸裂', 451, [(0,-36,6100,1.32), (2,-1,2800,1.25), (6,-12,1800,.82),
                                        (16,-5,1040,.81), (27,-22,3200,.82), (73,-55,850,.82)])
    membrane = contact('囊壁破裂', 719, [(0,-33,940,1.10), (3,-1,740,1.37), (19,-10,480,.77),
                                       (26,-6,2530,.91), (49,-12,330,.86), (110,-53,190,.9)])
    rng = np.random.default_rng(397428)
    def air(t, a, b):
        return norm(band(rng.standard_normal(len(t)), a, b))

    # A common, sparse early reflection and a diffuse low-mid wake, generated once off line.
    t = samples(.87)
    room = air(t, 135, 2700) * np.exp(-t/.176)
    room[:int(.036*RATE)] = 0
    room = room / np.linalg.norm(room)
    for sec, gain in [(.047,.57), (.086,-.4), (.151,.28), (.224,-.23)]:
        room[round(sec*RATE)] += gain

    def finish(x, echo, peak):
        y = band(x, 32, 13800)
        y += echo * signal.fftconvolve(y, room)[:len(y)]
        y = np.tanh(norm(y)*1.41)
        y[:24] *= np.linspace(0,1,24)**2
        y[-2800:] *= np.linspace(1,0,2800)**2
        return norm(y) * peak

    t = samples(1.49)
    x = body(t,181,48,.035,.295) + .57*body(t,277,91,.013,.134)
    x += 1.95*air(t,47,208)*np.exp(-t/.48) + .63*air(t,317,1900)*np.exp(-t/.098)
    add(x,.001,.69*strike)
    for at in [.056,.131,.194,.286,.504,.729]:
        add(x,at,.19*splinter*np.exp(-at/.41))
    yield finish(x, .14, .61), 3.15

    t = samples(.89)
    x = .84*air(t,96,430) + .39*air(t,1800,3730)
    for f,a in [(156,.37),(359,.15),(753,.09),(1741,.055)]:
        x += a*np.sin(2*np.pi*f*(t-.023*np.cos(14*t)+.0007*np.sin(53*t)))
    x *= np.interp(t,[0,.029,.24,.379,.62,.645,.86],[0,.63,.92,.46,1,.12,0])
    for at in [.018,.24,.42,.621]:
        add(x,at,.68*strike)
    yield finish(x,.23,.54), 3.25

    t = samples(1.57)
    x = air(t,62,174) + .3*air(t,410,1200)
    x += .29*np.sin(2*np.pi*(41*t+29*t*t)) + .12*np.sin(2*np.pi*(165*t-31*t*t))
    x *= np.interp(t,[0,.16,.41,1.15,1.33,1.57],[0,1,.58,.81,.30,0]) * (.85+.15*np.cos(31*t))
    yield finish(x,.13,.45), 2.8

    t = samples(.469)
    x = (.96*air(t,110,614)+.77*air(t,590,2900)+.3*air(t,3540,7230))*np.exp(-((t-.316)/.098)**2)
    x += .42*np.sin(2*np.pi*(420*t-412*t*t))*np.exp(-((t-.317)/.067)**2)
    yield finish(x,.089,.45), 3

    t = samples(.86)
    x = air(t,55,481)*np.interp(t,[0,.012,.27,.49,.84],[0,1,.87,.35,0])
    for sec in np.r_[.003,rng.uniform(.01,.746,68)]:
        spread = rng.uniform(.52,1.62)
        grain = signal.resample(splinter, round(spread*len(splinter)))
        add(x,sec,grain * rng.uniform(.23,.84)*np.exp(-sec/.48))
    yield finish(x,.18,.58), 3.45

    t = samples(.615)
    x = body(t,624,95,.018,.12) + .71*body(t,159,66,.064,.179) + .75*air(t,413,5600)*np.exp(-t/.081)
    add(x,0,.73*membrane)
    for i in range(19):
        at = rng.uniform(.018,.332)
        bubble = np.exp(-t/.018)*np.sin(2*np.pi*rng.uniform(354,1110)*(t+9*t*t))
        add(x,at,bubble * rng.uniform(.11,.49)*np.exp(-at/.23))
    yield finish(x,.12,.59), 3.9

    t = samples(.74)
    x = air(t,1660,11230)*np.exp(-t/.057) + .53*air(t,371,1450)*np.exp(-t/.21)
    add(x,.001,.54*strike)
    for delay, speed in [(0,.84), (.061,1.32)]:
        for f,v in [(823,.17),(1871,.13),(3274,.08),(6047,.044)]:
            add(x,delay,v*np.sin(2*np.pi*f*speed*(t+.011*(1-np.exp(-31*t))))*np.exp(-t/.156))
    yield finish(x,.27,.53), 4.0

    # Pressure and reflections collapse to silence just before the clock arrests.
    t = samples(.947)
    x = (air(t,50,276) + .61*air(t,1350,6300)) * np.exp((t-.94)/.35)
    x += .15*np.sin(2*np.pi*(828*t-396*t*t))*np.exp((t-.94)/.308)
    for i in [.33,.6,.76,.852]:
        add(x,i,.19*strike[::-1])
    x += .18*signal.fftconvolve(x[::-1],room)[:len(x)][::-1]
    yield finish(x*np.minimum(1, t/.04),0,.47), 3.1

    # Short gestures for the second set of techniques. Each action starts and ends at a mechanical stop.
    # They may be interrupted or reprised at different pitches. None contains a delayed damage cue.
    latch = contact('铸铁棘爪', 482, [(0,-51,5600,1.34), (1,-2,4800,1.38), (8,-7,930,.74),
                              (29,-19,671,.62), (38,-5,2410,1.18), (69,-22,480,.68), (112,-58,211,.79)])
    grain = contact('薄壳回弹', 845, [(0,-42,6100,1.2), (1,-1,3200,1.14), (4,-4,670,1.31),
                              (6,-19,1590,.89), (9,-11,4600,1.19), (23,-27,840,.89), (49,-53,360,.63)])
    oak = contact('木榫受压', 257, [(0,-51,3900,1.15), (1,-4,1800,.91), (7,-1,405,.68),
                              (15,-12,216,.8), (25,-9,980,1.3), (62,-33,901,.84), (99,-60,342,.66)])

    def grains(target, atom, strikes):
        for time, gain, ratio in strikes:
            add(target, time, gain * signal.resample(atom, round(ratio * len(atom))))

    # Two sets of three armour shutters. Diagonal groups lock in opposing directions.
    t = samples(.78)
    y = air(t,85,590) + .34*air(t,1430,6130)
    y *= np.interp(t,[0,.008,.15,.40,.46,.64,.8],[0,.27,.6,.11,.74,.57,0])
    for i,sec in enumerate([.004,.094,.175,.398,.464,.521]):
        speed = [.78,.96,1.13,1.1,1.21,1.44][i]
        grains(y,latch,[(sec,.84,speed)])
        add(y,sec,.66*body(t,340/speed,105/speed,.026,.107))
        add(y,sec,.14*np.sin(2*np.pi*(1530*t+39*t*t))*np.exp(-t/.058))
    yield finish(y,.19,.55), 1.55

    # Iron pouring through an open gate. Short crackles travel over a pressure growl.
    t = samples(1.08)
    y = .85*air(t,54,177) + .51*air(t,450,2360) + .24*air(t,5100,9460)
    y += .31*np.sin(2*np.pi*(62*t+16*t*t+.15*np.sin(17*t)))
    y *= np.interp(t,[0,.031,.27,.38,.68,.85,1.07],[0,.34,.63,.49,1,.31,0])
    grains(y,grain,[(rng.uniform(.04,.92),rng.uniform(.07,.26),rng.uniform(.88,1.54)) for _ in range(59)])
    add(y,.142,.31*body(t,245,67,.11,.32))
    yield finish(y,.14,.49), 1.75

    # One-way steam escape. The valve snaps open, the acoustic centre sinks as the tank empties.
    t = samples(.69)
    y = air(t,1750,7130)*np.exp(-t/.219) + .79*air(t,261,1380)*np.exp(-t/.379)
    y += .67*air(t,62,239)*np.exp(-t/.48) + .15*body(t,843,234,.13,.26)
    y *= np.minimum(1,t/.024)
    add(y,.001,.58*latch)
    yield finish(y,.15,.50), 2.4

    # Tension travels along a wound cable. A tiny metallic tick rides every passing guide.
    t = samples(.655)
    v = 9*t + 19*t*t
    y = .32*air(t,430,3150) + .69*air(t,96,481)
    y *= .7 + .3*np.cos(2*np.pi*v)
    for n,g in [(8.18,.19),(16.9,.11),(33.2,.052),(61.67,.036)]:
        y += g*np.sin(2*np.pi*(n*v+.042*np.sin(73*t)))
    y *= np.interp(t,[0,.018,.43,.63,.71],[0,.51,.86,.55,0])
    grains(y,latch,[(sec,.35,.73-.39*sec) for sec in [.014,.118,.214,.296,.367,.421,.467,.503,.533]])
    yield finish(y,.14,.52), 1.55

    # A strain of chitin passes down a line of carapaces. A dry flutter opens into a broad air cavity.
    t = samples(.64)
    y = air(t,102,451) + .32*air(t,1460,3310)
    y *= np.interp(t,[0,.022,.09,.31,.77],[0,.86,.24,.61,0]) * (.72+.28*np.sin(117*t+77*t*t))
    y += .66*body(t,327,84,.046,.19) + .39*body(t,799,139,.023,.084)
    grains(y,grain,[(i*.035+.018*rng.random(),.8*np.exp(-i/7),.75+.079*i) for i in range(12)])
    for n in range(5):
        v = 2*np.pi*(154*t-43*t*t)+.21*np.sin(81*t+1.7*n)
        y += .064*np.sin(v*(1.56+.048*n))*np.exp(-t/.41)
    yield finish(y,.26,.54), 1.55

    # A knuckle on the throne. Three short body modes and one much softer, late reflection in the canopy.
    t = samples(.595)
    y = .98*body(t,166,73,.014,.176)+.67*body(t,355,201,.008,.112)
    y += .33*body(t,859,460,.002,.051)+1.08*air(t,76,349)*np.exp(-t/.101)
    grains(y,oak,[(.001,.86,.82),(.019,.32,1.24),(.182,.14,1.57)])
    add(y,.069,.52*body(t,96,48,.044,.258))
    yield finish(y,.23,.63), 1.55

    # The shutter makes a glass-negative copy of its own contact just before it locks.
    t = samples(.46)
    y = .71*air(t,140,377)*np.exp(-t/.118)
    grains(y,latch,[(.001,.81,.71),(.153,.41,.57)])
    grains(y,grain[::-1],[(.024,.54,1.31),(.085,.73,1.44)])
    for f,g in [(419,.34),(1133,.21),(2620,.12),(5673,.043)]:
        y += g*np.sin(2*np.pi*f*(t+.0016*np.sin(21*t)))*np.exp(-t/.169)
    add(y,.149,.47*body(t,719,146,.024,.090))
    yield finish(y,.23,.54), 1.75

    # A shear across many strata. Keep the small leading impulse separate from the delayed pressure step.
    t = samples(.98)
    y = 1.18*air(t,49,187)*np.exp(-t/.42) + .49*air(t,217,1840)*np.exp(-t/.21)
    y += .89*body(t,312,59,.023,.29) + .46*body(t,79,38,.21,.37)
    grains(y,splinter,[(.001,.65,.81),(.027,.7,.61),(.041,.54,1.13),(.098,.37,1.6)])
    for n in range(7):
        add(y,.079+n*.076,(.42-.044*n)*air(t,59,1980)*np.exp(-t/.088))
    yield finish(y,.26,.59), 1.55


def db(energy):
    return float(10*np.log10(max(float(energy), 1e-15)))


def metrics(x):
    tp = np.max(np.abs(signal.resample_poly(x, 4, 1)))
    return dict(peak_dbtp=db(tp*tp), rms_dbfs=db(np.mean(x*x)), onset_dbfs=db(np.mean(x[:2400]**2)))


def decode(data):
    pcm, sr = sf.read(BytesIO(data))
    if sr != RATE or pcm.ndim != 1 or not np.all(np.isfinite(pcm)):
        raise ValueError('Expected a 48 kHz mono cue')
    return pcm


def deflated(data):
    return len(zlib.compress(data, 6))-6


def build(write):
    rows = []
    registry = json.loads(SOUNDS.with_suffix('.json').read_bytes())
    for name, (x,q) in zip(BANK,layers(),strict=True):
        key = 'combat/' + name.replace('.', '_')
        file = SOUNDS / (key+'.ogg')
        data = encode(x, q)
        y = decode(data)
        m = metrics(y)
        if len(x) != len(y) or m['peak_dbtp'] >= -1:
            raise ValueError(name)
        spec = dict(category='hostile', sounds=[dict(name='gtsr:'+key, stream=False)])
        if write:
            if not file.exists() or file.read_bytes()!=data:
                file.write_bytes(data)
            registry[name] = spec
        if registry[name] != spec or file.read_bytes() != data:
            raise ValueError(f'Out of date: {name}')
        rows.append(dict(key=name, size=len(data), deflate=deflated(data), duration=len(y)/RATE,
                         kbps=len(data)*.008*RATE/len(y), sha256=sha256(data).hexdigest(), **m))
    if write:
        path = SOUNDS.with_suffix('.json')
        if registry != json.loads(path.read_bytes()):
            path.write_text(json.dumps(registry,indent=2,ensure_ascii=False)+'\n', encoding='utf8', newline='\n')
    return rows


def correlation(x, y):
    return float(np.mean(x*y) / np.sqrt(np.mean(x*x) * np.mean(y*y)))


def tone(x):
    """Energy ratios in broad bands relative to the original before compression."""
    f = np.abs(np.fft.rfft(x))**2
    bounds = np.rint(np.array([35,125,500,2000,8000,15500]) * len(x) / RATE).astype(int)
    return np.array([db(np.sum(f[a:b])) for a,b in zip(bounds,bounds[1:])])


def candidates(masters):
    original = {p.stem:p for d in ('bank','reduce','score') for p in (masters/d/'masters').glob('*.flac')}
    for path in sorted((SOUNDS/'combat').glob('*.ogg')):
        if path.stem not in original:
            continue
        before = path.read_bytes()
        if before[29:35] != b'vorbis' or int.from_bytes(before[48:52],'little') < 115000:
            continue
        ref, rate = sf.read(original[path.stem])
        old = decode(before)
        if rate != RATE or ref.shape != old.shape or correlation(ref,old)<.99:
            continue
        start = metrics(old)
        spec = tone(old)
        for q in (2.8,3.1,3.5,4,4.5,5,5.5,6,6.5):
            # Every candidate is a fresh encode of the FLAC master, never a transcode of the shipping sound.
            payload = encode(ref,q)
            x = decode(payload)
            if x.shape != old.shape or correlation(ref,x) < correlation(ref,old)-.009:
                continue
            now = metrics(x)
            delta = abs(now['rms_dbfs'] - start['rms_dbfs'])
            onset = abs(now['onset_dbfs'] - start['onset_dbfs'])
            bands = np.abs(tone(x)-spec)[spec>np.max(spec)-24]
            save = deflated(before)-deflated(payload)
            if (delta > .18 or onset > .31 or max(bands) > 1.1 or now['peak_dbtp'] > -1 or save < 480
                    or abs(now['peak_dbtp']-start['peak_dbtp'])>1.9):
                continue
            yield path,payload,dict(file=path.name, quality=q, before=len(before), after=len(payload),
                deflate_save=save, duration=len(x)/RATE, rms_delta_db=delta, onset_delta_db=onset,
                band_delta_db=float(max(bands)), correlation=correlation(ref,x), master=sha256(original[path.stem].read_bytes()).hexdigest(),
                source=sha256(before).hexdigest(), sha256=sha256(payload).hexdigest(), **now)
            break


if __name__ == '__main__':
    p = ArgumentParser(description=__doc__)
    p.add_argument('--write',action='store_true')
    p.add_argument('--masters',type=Path,help='Audition only. Does not write existing effects without --compact.')
    p.add_argument('--compact',action='store_true')
    p.add_argument('--report',type=Path)
    args=p.parse_args()
    if args.compact and not (args.masters and args.report):
        p.error('Compaction requires a source bank and a fresh measurement log')
    result=dict(layers=build(args.write),compact=[])
    if args.masters:
        for path,encoded,info in candidates(args.masters):
            result['compact'].append(info)
            if args.compact:
                path.write_bytes(encoded)
    if args.report:
        args.report.write_text(json.dumps(result,indent=2),encoding='utf-8')
    print('New layers, deflated bytes',sum(row['deflate'] for row in result['layers']))
    print('Re-encoded from lossless takes, deflated savings',sum(r['deflate_save'] for r in result['compact']))
