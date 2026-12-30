# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
"""Shared offline ToolGT chart, light and indexed atlas pipeline for MiaoModel entity rigs.

Tagged face runs or a per-polygon classifier define finishes. Small pieces can share a constant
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


def pack(grid, charts, mean, size, *, stats=None):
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

    if stats is not None:
        area = sum(tile.size for tile in tiles)
        stats.update(tiles=len(tiles), packed_texels=area,
                     inner_texels=sum((h - 2) * (w - 2) for h, w in (t.shape for t in tiles)))
        # Try smaller power-of-two targets without repeating the light or visibility pass.
        candidate = 32
        while candidate <= size:
            if candidate ** 2 >= area and (result := _place(tiles, refs, candidate)) is not None:
                stats.update(size=candidate, occupancy=round(area / candidate ** 2, 4))
                return result
            candidate *= 2
        raise ValueError(f'Atlas full ({area} padded texels, {size}x{size}). Review detailed surfaces.')
    result = _place(tiles, refs, size)
    if result is None:
        raise ValueError('Atlas full. Review hidden surfaces before increasing the material budget.')
    return result


def _place(tiles, refs, size):
    heights = np.zeros(size, int)
    atlas = np.full((size, size), 7, 'u1')
    offsets = np.empty((len(tiles), 2), int)
    for j in sorted(range(len(tiles)), key=lambda i: tiles[i].shape, reverse=True):
        h, w = tiles[j].shape
        if w > size:
            return None
        tops = np.lib.stride_tricks.sliding_window_view(heights, w).max(axis=1)
        x = int(tops.argmin())
        y = tops[x]
        if y + h > size:
            return None
        heights[x:x + w] = y + h
        offsets[j] = x + 1, y + 1
        atlas[y:y + h, x:x + w] = tiles[j]
    return atlas, offsets[np.asarray(refs, int)]


def baked_uv(charts, local, ids, offsets, flat, *, polygons=None):
    bounds = np.array([chart['inner'] for chart in charts])[ids, None]
    xy = local - bounds[:, :, :2]
    extent = bounds[:, :, 2:] - bounds[:, :, :2]
    result = np.empty_like(xy)
    pending = np.ones(len(xy), bool)
    if polygons is not None:
        u, v = (xy[:, 1:] - xy[:, :1]).transpose(1, 0, 2)
        orientation = np.sign(u[:, 0] * v[:, 1] - u[:, 1] * v[:, 0])
    # Snap each chart without collapsing the smaller bevels. Constant faces can reuse one triangle.
    for precision in (8, 32, 128, 512, 2048, 8192):
        values = np.clip(np.rint(xy * precision) / precision, 0., extent)
        values[flat] = [[.125, .125], [.875, .125], [.125, .875]]
        result[pending] = values[pending]
        a, b = (result[:, 1:] - result[:, :1]).transpose(1, 0, 2)
        pending = a[:, 0] * b[:, 1] == a[:, 1] * b[:, 0]
        if polygons is not None:
            pending |= ~flat & (np.sign(a[:, 0] * b[:, 1] - a[:, 1] * b[:, 0]) != orientation)
        if not pending.any():
            if polygons is not None:
                # Preserve every original corner of a constant polygon inside one shared texel.
                counts = np.bincount(polygons)
                start = np.cumsum(counts) - counts
                for n in np.unique(counts[counts > 1]):
                    rows = np.flatnonzero(flat & (counts[polygons] == n))
                    angle = np.arange(n + 2) * (2 * np.pi / (n + 2))
                    ring = .5 + np.rint(96 * np.stack([np.cos(angle), np.sin(angle)], axis=1)) / 256
                    j = rows - start[polygons[rows]]
                    result[rows] = ring[np.stack((np.zeros_like(j), j + 1, j + 2), axis=1)]
            return result + offsets[ids, None]
        if polygons is not None:
            pending = np.isin(polygons, polygons[pending])
    raise ValueError('Baking would collapse a textured face')


def bind(lines, texels, size):
    """Replace just the vt table and per-corner UV indices. Keep face ordering and signed zeros."""
    table, faces = {}, []
    for tri in texels / size:
        faces.append([table.setdefault((u, 1. - v), len(table) + 1) for u, v in tri])
    result = []
    cursor = 0
    inserted = False
    for line in lines:
        if line.startswith('vt '):
            if not inserted:
                result.extend(f'vt {float(u)!r} {float(v)!r}' for u, v in table)
                inserted = True
            continue
        if line.startswith('f '):
            pairs = line.split()[1:]
            stop = cursor + len(pairs) - 2
            if len(pairs) < 3 or stop > len(faces):
                raise ValueError('Invalid OBJ face or incomplete UV stream')
            polygon = faces[cursor].copy()
            for a, b, c in faces[cursor + 1:stop]:
                if a != polygon[0] or b != polygon[-1]:
                    raise ValueError('UV seam inside a polygon')
                polygon.append(c)
            cursor = stop
            line = 'f ' + ' '.join(f"{pair.split('/')[0]}/{index}" for pair, index in zip(pairs, polygon))
        result.append(line)
    if not inserted:
        raise ValueError('Missing source vt table')
    if cursor != len(faces):
        raise ValueError('Unused UV triangles')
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
    pixels, atlas = _skin(p, normals, material, family, uniform, names, density, size, shade, corners)
    return pixels, atlas, colors, corners


def _detail(p, normals, material, family, active, names, density, shade, polygons, offset):
    """Unfold in rest space. Only the occlusion rays may sample a separated pose."""
    if not active.any():
        return [], np.empty((0, 3, 2)), np.empty(0, int), np.full((256, 1), -1, 'i2')
    q = p[active]
    model = dict(p=q, n=normals[active].repeat(3, axis=0).reshape(q.shape), mat=material[active],
                 old_uv=np.zeros((*q.shape[:2], 2)), colors=np.ones((*q.shape[:2], 4)),
                 descs=[{} for _ in names], imgs=[None] * len(names))

    def unfold():
        charts, local, w, h, axes, creases = _charts(model, density, facet_angle=8)
        owner = np.empty(len(q), int)
        for chart in charts:
            owner[chart['ids']] = chart['id']
        return charts, local, w, h, axes, creases, owner

    charts, local, w, h, axes, creases, owner = unfold()
    if polygons is not None:
        # Coincident panels can make an internal fan diagonal a non-manifold edge.
        # Isolate just these faces for charting, then restore all physical crease positions.
        face = polygons[active]
        split = (np.diff(face) == 0) & (np.diff(owner) != 0)
        if split.any():
            affected = np.unique(face[:-1][split])
            shift = np.zeros((len(q), 3))
            for index, value in enumerate(affected, 1):
                shift[face == value, 0] = index * (1 + np.ptp(q[:, :, 0]))
            model['p'] = q + shift[:, None]
            model['n'] = normals[active].repeat(3, axis=0).reshape(q.shape)
            charts, local, w, h, axes, creases, owner = unfold()
            if np.any((np.diff(face) == 0) & (np.diff(owner) != 0)):
                raise ValueError('A polygon cannot be projected to a single ToolGT chart')
            model['p'] = q
            creases = [[(a - d, b - d, s) for a, b, s in edges] for d, edges in zip(shift, creases)]
    data, faces = _raster(model, charts, local, w, h, axes, creases, density)
    # Include all nearby parts in the contact calculation, even those using a single paint sample.
    mask = data['coverage']
    source = np.flatnonzero(active)[faces]
    pos = data['position'][mask]
    if offset is not None:
        p = p + offset[:, None]
        data['position'][mask] = pos + offset[source[mask]]
    ao = _ambient(dict(p=p, mat=material, descs=model['descs']), data, source, normals, density)
    grid = np.full((max(h, 256), w + 1), -1, dtype='i2')
    grid[:h, :w][mask] = shade(pos, data['normal'][mask], data['material_id'][mask],
                              family[source[mask]], ao[mask], data['edge'][mask])
    return charts, local, owner, grid


def _skin(p, normals, material, family, uniform, names, density, size, shade, corners, *,
          polygons=None, offset=None, stats=None):
    active = ~uniform
    charts, local, owner, grid = _detail(p, normals, material, family, active, names, density, shade,
                                         polygons, offset)
    w = grid.shape[1] - 1
    ids = np.empty(len(p), int)
    ids[active] = owner
    small = np.empty(0, int)
    if uniform.any():
        pos, axis, contact = p[uniform].mean(1), normals[uniform], corners[uniform].mean(1)
        mat, group = material[uniform], family[uniform]
        if polygons is not None:
            # One finish per polygon. Internal diagonals must not split a flat-colour panel.
            _, first, inverse = np.unique(polygons[uniform], return_index=True, return_inverse=True)
            counts = np.bincount(inverse.ravel())
            pos = np.add.reduceat(pos, first) / counts[:, None]
            contact = np.add.reduceat(contact, first) / counts
            axis, mat, group = axis[first], mat[first], group[first]
        small = np.asarray(shade(pos, axis, mat, group, contact, np.zeros(len(mat))))
        if polygons is not None:
            small = small[inverse.ravel()]
    swatches, inverse = np.unique(small, return_inverse=True)
    ids[uniform] = len(charts) + inverse.ravel()
    mean = [False] * len(charts) + [True] * len(swatches)
    for y, value in enumerate(swatches):
        grid[y, w] = value
        charts.append(dict(inner=(w, y, w + 1, y + 1)))
    if stats is not None:
        a, b = (local[:, 1:] - local[:, :1]).transpose(1, 0, 2)
        stats.update(projected_texels=float(np.abs(a[:, 0] * b[:, 1] - a[:, 1] * b[:, 0]).sum() * .5),
                     sampled_texels=int(np.count_nonzero(grid[:, :w] >= 0)))
        # A detailed chart whose samples all quantised to the same colour also fits a swatch.
        for j, chart in enumerate(charts[:len(charts) - len(swatches)]):
            a, b, x, y = chart['inner']
            tile = grid[b:y, a:x]
            mean[j] = np.unique(tile[tile >= 0]).size == 1
        uniform = np.asarray(mean)[ids]
        stats.update(charts=len(charts) - len(swatches), flat_triangles=int(uniform.sum()))
    atlas, offsets = pack(grid, charts, mean, size, stats=stats)
    uv = np.zeros((*p.shape[:2], 2))
    uv[active] = local
    pixels = baked_uv(charts, uv, ids, offsets, uniform, polygons=polygons)
    for sample in (*pixels.transpose(1, 0, 2), pixels.mean(1)):
        x, y = np.floor(sample).astype(int).T
        if not np.array_equal(atlas[y, x] // 16, material):
            raise ValueError('UV escapes its material')
    return pixels, atlas


def paint_roster(lines, finish, density, size, classify, shade, *, displace=None, stats=None):
    """Bake an untagged polygon rig at up to size², independent of its previous atlas.

    classify(center, normal, group, area) returns (material_id, uniform) per original f line.
    shade follows paint_armor, with full group names. displace(group) affects only AO.
    UVs are returned in author order; only the shadow stream follows MiaoModel group order.
    Supply an empty dictionary for planar, padding and packed occupancy statistics.
    """
    vertices, groups, centers, triangles, owners = [], [], [], [], []
    group = 'root'
    for line in lines:
        if line.startswith('v '):
            vertices.append([float(x) for x in line.split()[1:4]])
        elif line.startswith('g '):
            group = line.split()[1]
        elif line.startswith('f '):
            refs = [pair.split('/') for pair in line.split()[1:]]
            if len(refs) < 3 or any(len(pair) != 2 for pair in refs):
                raise ValueError('Expected a polygon with position and UV indices')
            indices = [int(pair[0]) for pair in refs]
            if any(v == 0 or abs(v) > len(vertices) for v in indices):
                raise ValueError('Undefined vertex in ' + group)
            points = [vertices[v - 1 if v > 0 else v] for v in indices]
            centers.append(np.mean(points, axis=0))
            for a, b in zip(points[1:], points[2:]):
                triangles.append((points[0], a, b))
                owners.append(len(groups))
            groups.append(group)
    if not triangles or size < 32 or size & (size - 1):
        raise ValueError('Expected a polygon rig and a power-of-two atlas limit of at least 32')
    p, polygons = np.asarray(triangles), np.asarray(owners)
    crosses = np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0])
    length = np.linalg.norm(crosses, axis=1)
    starts = np.flatnonzero(np.r_[True, np.diff(polygons) != 0])
    axes = np.add.reduceat(crosses, starts)
    axis_length = np.linalg.norm(axes, axis=1)
    if not np.isfinite(length).all() or np.any(length < 1e-12) or np.any(axis_length < 1e-12):
        raise ValueError('Degenerate fan or polygon')
    normals = crosses / length[:, None]
    area = np.add.reduceat(length * .5, starts)
    groups = np.asarray(groups)
    mat, uniform = classify(np.asarray(centers), axes / axis_length[:, None], groups, area)
    mat, uniform = np.asarray(mat), np.asarray(uniform, bool)
    if (mat.shape != area.shape or uniform.shape != area.shape or mat.dtype.kind not in 'iu'
            or mat.min() < 0 or mat.max() >= len(finish.names)):
        raise ValueError('Expected one valid finish index and uniform flag per polygon')
    offset = None
    if displace is not None:
        movement = np.asarray(displace(groups), float)
        if movement.shape != axes.shape or not np.isfinite(movement).all():
            raise ValueError('Expected a finite xyz offset per polygon')
        offset = movement[polygons]
    corners = corner_shadows(p if offset is None else p + offset[:, None], normals, 1)
    if stats is None:
        stats = {}
    stats.update(faces=len(groups), triangles=len(p), density=density, max_size=size,
                 detailed_faces=int((~uniform).sum()), area=float(area.sum()),
                 planar_texels=float(area[~uniform].sum() * density ** 2))
    pixels, atlas = _skin(p, normals, mat.astype(int)[polygons], groups[polygons], uniform[polygons],
                          finish.names, density, size, shade, corners, polygons=polygons, offset=offset, stats=stats)
    # RigMeshData.readObj appends later runs to the group of the first actual face.
    order = {}
    ranks = [order.setdefault(name, len(order)) for name in groups]
    draw = np.argsort(np.asarray(ranks)[polygons], kind='stable')
    return pixels, atlas, finish.palette(), corners[draw]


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
