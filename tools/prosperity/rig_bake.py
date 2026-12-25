# SPDX-License-Identifier: AGPL-3.0-only
"""Shared offline ToolGT chart, light and indexed atlas pipeline for MiaoModel entity rigs.

Tagged face runs in the OBJ are authoritative. Small pieces can share a constant
swatch ('mean'). The corner map follows the exact MiaoModel triangle order, so
sharing a UV never also copies a neighbouring part's contact shadow.
"""
import hashlib
import io
import json
import os
import sys
from pathlib import Path

os.environ['OPENBLAS_NUM_THREADS'] = '1'
import numpy as np
from PIL import Image
from scipy.ndimage import distance_transform_edt

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, os.environ.get('TOOLGT_MATERIAL', str(ROOT.parent / 'ToolGT-材质烘焙')))
from geometry_bake import _ambient, _charts, _raster
from pixel_layers import apply_layers, validate_recipe


class Finish:
    """Use one ToolGT light rig and 16 shades per pigment, including optional palette swaps."""

    def __init__(self, pigments, *, emissive, polish, contact):
        self.names = list(pigments)
        if not 1 <= len(self.names) <= 16:
            raise ValueError('Expected at most 16 pigments per indexed atlas')
        self.rgb = self._colors(pigments)
        self.lit = [self.names.index(n) for n in emissive]
        recipe = json.loads(Path(__file__).with_name('throne-layers.json').read_bytes())
        recipe['protect'] = emissive
        for layer in recipe['layers']:
            if layer['mask'] == 'specular':
                layer['materials'] = polish
            if layer['mask'] == 'contact':
                layer['delta'] = contact
        validate_recipe(recipe)
        self.recipe = recipe

    def _colors(self, table):
        return np.asarray([list(bytes.fromhex(table[n])) for n in self.names], int)

    def palette(self, alternate=None):
        rgb = self.rgb if alternate is None else self._colors(alternate)
        ramp = rgb[:, None] + 6 * np.arange(-7, 9)[None, :, None]
        return np.clip(ramp, 0, 255).astype('u1').ravel().tolist()

    def light(self, pos, normal, mat, ao, edge):
        rgba = np.full((1, len(mat), 4), 255, 'u1')
        rgba[0, :, :3] = self.rgb[mat]
        result, _, _ = apply_layers(self.recipe, rgba, pos[None], normal[None], mat[None], self.names,
                                    ao=ao[None], edge=edge[None], with_baseline=True)
        return (result[0, :, :3].astype('i2') - rgba[0, :, :3]).mean(1)

    def indices(self, mat, delta):
        steps = np.clip(np.rint(delta / 6), -7, 8).astype(int)
        steps[np.isin(mat, self.lit)] = 0
        return mat * 16 + 7 + steps


def read_mesh(lines, names):
    """Annotated, triangulated authoring OBJ. Do not use the overwritten vt values."""
    verts, faces, materials, parts, flat = [], [], [], [], []
    finish = group = None
    for line in lines:
        if line.startswith('v '):
            verts.append([float(v) for v in line.split()[1:]])
        elif line.startswith('g '):
            group, finish = line.split()[1], None
        elif line.startswith('# bake '):
            _, _, name, *mode = line.split()
            if mode not in ([], ['mean']):
                raise ValueError(line)
            finish = names.index(name)
            uniform = bool(mode)
        elif line.startswith('f '):
            indices = [int(pair.split('/')[0]) - 1 for pair in line.split()[1:]]
            if group is None or finish is None or len(indices) != 3 or min(indices) < 0:
                raise ValueError('Expected named, tagged triangles with absolute vertex indices')
            faces.append(indices)
            parts.append(group.split('_')[0])
            materials.append(finish)
            flat.append(uniform)
    return np.asarray(verts)[faces], np.array(materials), np.array(parts), np.array(flat)


def pack(grid, charts, mean, size):
    """Share identical padded islands, then place tall strips first against a height map."""
    unique, tiles, refs = {}, [], []
    for chart, uniform in zip(charts, mean):
        x, y, end_x, end_y = chart['inner']
        tile = grid[y:end_y, x:end_x]
        empty = tile < 0
        if not np.any(~empty):
            raise ValueError('Empty surface at chart ' + str(chart['id']))
        if uniform:
            tile = np.full((3, 3), round(np.mean(tile[~empty])), dtype='u1')
        else:
            if empty.any():
                nearest = distance_transform_edt(empty, return_distances=False, return_indices=True)
                tile = tile[tuple(nearest)]
            tile = np.pad(tile, 1, mode='edge').astype('u1')
        key = (tile.shape, tile.tobytes())
        if key not in unique:
            unique[key] = len(tiles)
            tiles.append(tile)
        refs.append(unique[key])

    heights = np.zeros(size, int)
    atlas = np.full((size, size), 7, 'u1')
    offsets = np.empty((len(tiles), 2), int)
    for j in sorted(range(len(tiles)), key=lambda i: tiles[i].shape, reverse=True):
        h, w = tiles[j].shape
        tops = np.lib.stride_tricks.sliding_window_view(heights, w).max(axis=1)
        x = int(tops.argmin())
        y = tops[x]
        if y + h > size:
            raise ValueError('Atlas full. Review hidden surfaces before increasing the material budget.')
        heights[x:x + w] = y + h
        offsets[j] = x + 1, y + 1
        atlas[y:y + h, x:x + w] = tiles[j]
    return atlas, offsets[refs]


def baked_uv(charts, local, ids, offsets, flat):
    bounds = np.array([chart['inner'] for chart in charts])[ids, None]
    xy = local - bounds[:, :, :2]
    extent = bounds[:, :, 2:] - bounds[:, :, :2]
    result = np.empty_like(xy)
    pending = np.ones(len(xy), bool)
    # Snap each chart without collapsing the smaller bevels. Constant faces can reuse one triangle.
    for precision in (8, 32, 128, 512, 2048, 8192):
        values = np.clip(np.rint(xy * precision) / precision, 0., extent)
        values[flat] = [[.125, .125], [.875, .125], [.125, .875]]
        result[pending] = values[pending]
        a, b = (result[:, 1:] - result[:, :1]).transpose(1, 0, 2)
        pending = a[:, 0] * b[:, 1] == a[:, 1] * b[:, 0]
        if not pending.any():
            return result + offsets[ids, None]
    raise ValueError('Baking would collapse a textured face')


def bind(lines, texels, size):
    """Replace just the vt table and per-corner UV indices. Keep face ordering and signed zeros."""
    table, faces = {}, []
    for tri in texels / size:
        faces.append([table.setdefault((u, 1. - v), len(table) + 1) for u, v in tri])
    result = []
    triangles = iter(faces)
    inserted = False
    for line in lines:
        if line.startswith('vt '):
            if not inserted:
                result.extend(f'vt {float(u)!r} {float(v)!r}' for u, v in table)
                inserted = True
            continue
        if line.startswith('f '):
            pairs = zip(line.split()[1:], next(triangles))
            line = 'f ' + ' '.join(f"{pair.split('/')[0]}/{index}" for pair, index in pairs)
        result.append(line)
    if not inserted:
        raise ValueError('Missing source vt table')
    return ('\n'.join(result) + '\n').encode('ascii')


def corner_shadows(points, normals, scale):
    """Hemispherical visibility just inside each corner, welded only along a common plane."""
    p = points * scale
    sample = p * .86 + p.mean(1)[:, None] * .14
    shape = sample.shape[:2]
    model = dict(p=p, mat=np.zeros(len(p), int), descs=[{}])
    info = dict(position=sample, coverage=np.ones(shape, bool), edge=np.zeros(shape))
    ao = _ambient(model, info, np.repeat(np.arange(len(p))[:, None], 3, axis=1), normals, 16)
    table = np.c_[p.reshape(-1, 3), normals.repeat(3, axis=0)].round(6)
    _, index = np.unique(table, axis=0, return_inverse=True)
    index = index.ravel()
    return (np.bincount(index, weights=ao.ravel()) / np.bincount(index))[index].reshape(shape)


def paint_armor(lines, names, colors, density, size, scale, shade, *, displace=None):
    """Reserve full ToolGT charts for detailed faces. The other faces share palette samples."""
    p, material, family, uniform = read_mesh(lines, names)
    normals = np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0])
    normals /= np.linalg.norm(normals, axis=1)[:, None]
    if displace is not None:
        # Separate moving pieces from their sockets while sampling the rest pose.
        p = p + displace(family)[:, None]
    corners = corner_shadows(p, normals, scale)
    active = ~uniform
    q = p[active]
    model = dict(p=q, n=normals[active].repeat(3, axis=0).reshape(q.shape), mat=material[active],
                 old_uv=np.zeros((*q.shape[:2], 2)), colors=np.ones((*q.shape[:2], 4)),
                 descs=[{} for _ in names], imgs=[None] * len(names))
    charts, local, w, h, axes, creases = _charts(model, density, facet_angle=8)
    data, faces = _raster(model, charts, local, w, h, axes, creases, density)
    # Include all nearby parts in the contact calculation, even those using a single paint sample.
    data['ao'] = _ambient(dict(p=p, mat=material, descs=model['descs']), data,
                          np.flatnonzero(active)[faces], normals, density)
    mask = data['coverage']
    grid = np.full((h, w + 1), -1, dtype='i2')
    detail = shade(data['position'][mask], data['normal'][mask], data['material_id'][mask],
                   family[active][faces[mask]], data['ao'][mask], data['edge'][mask])
    grid[:, :w][mask] = detail
    ids = np.empty(len(p), int)
    owner = np.empty(len(q), int)
    for chart in charts:
        owner[chart['ids']] = chart['id']
    ids[active] = owner
    small = shade(p[uniform].mean(1), normals[uniform], material[uniform], family[uniform],
                  corners[uniform].mean(1), np.zeros(uniform.sum()))
    swatches, inverse = np.unique(small, return_inverse=True)
    ids[uniform] = len(charts) + inverse.ravel()
    mean = [False] * len(charts) + [True] * len(swatches)
    for y, value in enumerate(swatches):
        grid[y, w] = value
        charts.append(dict(inner=(w, y, w + 1, y + 1)))
    atlas, offsets = pack(grid, charts, mean, size)
    uv = np.zeros((*p.shape[:2], 2))
    uv[active] = local
    pixels = baked_uv(charts, uv, ids, offsets, uniform)
    for sample in (*pixels.transpose(1, 0, 2), pixels.mean(1)):
        x, y = np.floor(sample).astype(int).T
        if not np.array_equal(atlas[y, x] // 16, material):
            raise ValueError('UV escapes its material')
    return pixels, atlas, colors, corners


def publish(obj, png, lines, pixels, atlas, palette, write, corners=None, opacity=None, *, variants=None):
    """Write only the OBJ bindings, skin and optional corner map; MiaoModel owns runtime geometry."""
    for sample in (*pixels.transpose(1, 0, 2), pixels.mean(1)):
        if np.any(sample < 0) or np.any(sample >= len(atlas)):
            raise ValueError('UV outside atlas')
    data = bind(lines, pixels, len(atlas))
    image = Image.fromarray(atlas)
    image.putpalette(palette)
    if opacity:
        alpha = bytearray([255] * 256)
        for index, values in opacity.items():
            if len(values) != 16:
                raise ValueError('Each finish must have 16 opacity steps')
            alpha[index * 16:(index + 1) * 16] = bytes(values)
        image.info['transparency'] = bytes(alpha)
    images = {png: image}
    for destination, colors in (variants or {}).items():
        alt = image.copy()
        alt.putpalette(colors)
        images[destination] = alt
    if corners is not None:
        pixels = np.zeros(((32 + corners.size + 255) // 256, 256), 'u1')
        pixels.flat[:32] = np.frombuffer(hashlib.sha256(data).digest(), 'u1')
        pixels.flat[32:32 + corners.size] = np.rint(corners.ravel() * 255).astype('u1')
        images[png.with_name(png.stem + '_ao.png')] = Image.fromarray(pixels)
    size = 0
    for path, image in images.items():
        buf = io.BytesIO()
        image.save(buf, 'PNG', optimize=True)
        size += buf.tell()
        if write:
            path.write_bytes(buf.getvalue())
        else:
            # Pillow and zlib may legitimately encode identical pixels differently.
            with Image.open(path) as skin:
                mode = 'L' if image.mode == 'L' else 'RGBA'
                if skin.size != image.size or skin.convert(mode).tobytes() != image.convert(mode).tobytes():
                    raise SystemExit(f'{path.name} is stale. Review the source, then bake with --write.')
    if write:
        obj.write_bytes(data)
    elif obj.read_bytes() != data:
        raise SystemExit(f'{obj.name} UVs are stale. Bake with --write and update the model pack.')
    return size
