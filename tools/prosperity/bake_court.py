# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
"""Rebuild only DO-01 corner AO. Its three independently rotating rings keep their acae5115 UVs."""
import argparse
import hashlib

from rig_bake import ROOT, corner_shadows
import numpy as np
from PIL import Image


def source(path, sha):
    data = path.read_bytes()
    if hashlib.sha256(data).hexdigest() != sha:
        raise ValueError(f'{path.name} differs from the three-ring reference (acae5115)')
    return data


def bake(write):
    folder = ROOT / 'src/main/resources/assets/gtsr/liminal/do-01'
    obj = source(ROOT / 'model/assets/gtsr/liminal/do-01/models/do-01.obj',
                 '91ffe5be158508abbf8764d5afb7efb151963d68f45e1a58ab6588873fbfa5dd')
    source(folder / 'models/rig_animation.json', '414824df892af0cfdf4451376dbbbd1a467d3067aaec5599e906f19abcf95e40')
    source(folder / 'textures/model/do-01.png', 'dc00f7fd35ac3d4c1bd0383206b9fa6c6b5821f620dfed69e02e1c2b0b48f719')
    vertices, groups = [], {}
    for line in obj.decode('utf-8-sig').splitlines():
        if line.startswith('v '):
            vertices.append(tuple(map(float, line.split()[1:4])))
        elif line.startswith('g '):
            group = line.split()[1]
        elif line.startswith('f '):
            face = [vertices[int(v.split('/')[0]) - 1] for v in line.split()[1:]]
            groups.setdefault(group, []).append(face)

    # MiaoModel draws groups in first-face order. An emissive inlay must not cast a permanent shadow,
    # and two passing arcs can only shade each other in motion, never in a static corner map.
    corners = []
    for name, tris in groups.items():
        if name.endswith('__glow'):
            corners.append(np.zeros((len(tris), 3)))
            continue
        p = np.asarray(tris)
        normals = np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0])
        normals /= np.linalg.norm(normals, axis=1)[:, None]
        corners.append(corner_shadows(p, normals, .79))
    ao = np.concatenate(corners).ravel()
    pixels = np.zeros(((32 + len(ao) + 255) // 256, 256), 'u1')
    pixels.flat[:32] = np.frombuffer(hashlib.sha256(obj).digest(), 'u1')
    pixels.flat[32:32 + len(ao)] = np.rint(ao * 255).astype('u1')
    path = folder / 'textures/model/do-01_ao.png'
    if write:
        Image.fromarray(pixels).save(path, 'PNG', optimize=True)
    with Image.open(path) as current:
        if current.mode != 'L' or not np.array_equal(np.asarray(current), pixels):
            raise SystemExit('DO-01 corner map is stale. Bake with --write.')
    print(f'DO-01 three rings: {len(ao) // 3} triangles, {len(ao)} corners, {path.stat().st_size} bytes')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write', action='store_true')
    bake(parser.parse_args().write)
