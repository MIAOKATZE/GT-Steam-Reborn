# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
# See LICENSE in the project root for all seven terms.
"""Freeze changed standard prefabs after authoring, before publishing the new catalog.

Both directories contain catalog.json. --base is the untouched previous release.
Run once for each changed ID, or list a batch together.
"""

import argparse
import gzip
import json
from hashlib import sha256
from pathlib import Path


def encode(data):
    return json.dumps(data, ensure_ascii=False, separators=(',', ':')).encode()


def read(directory, ref):
    path = (directory / ref['file']).resolve()
    path.relative_to(directory / 'prefabs')
    raw = gzip.decompress(path.read_bytes())
    if sha256(raw).hexdigest() != ref['sha256']:
        raise ValueError(f'Stale manifest reference: {path}')
    return raw


def freeze(base, target, ids):
    if base == target:
        raise ValueError('A separate, unchanged baseline is required')
    prior = json.loads((base / 'catalog.json').read_bytes())
    catalog = target / 'catalog.json'
    original = catalog.read_bytes()
    current = json.loads(original)
    saved = current.setdefault('savedPlans', [])
    writes = {}

    for name in sorted(set(ids)):
        if name == 'forgotten_lake_court':
            raise ValueError('The native tree has its own saved-layout contract')
        old, = (d for d in prior['prefabs'] if d['id'] == name and d['variant'] == 0)
        new, = (d for d in current['prefabs'] if d['id'] == name and d['variant'] == 0)
        if old == new:
            continue
        revision = old.get('planRevision', 0)
        history = [d for d in saved if d['id'] == name and d['variant'] == 0]
        if (new.get('planRevision', 0) != revision or len(history) != revision
                or history != [d for d in prior.get('savedPlans', []) if d['id'] == name and d['variant'] == 0]):
            raise ValueError(f'{name}: mismatched revision or already frozen')
        live = {}
        for part in json.loads(read(target, new))['slices']:
            read(target, part)
            live[part['sha256']] = part['file']

        # A formerly shared active slice may change several releases after an older root was frozen.
        # Repoint all affected roots together. Shared runs still use each root's own palette.
        for row in [*history, old]:
            doc = json.loads(read(base, row))
            changed = False
            for part in doc['slices']:
                digest = part['sha256']
                raw = read(base, part)
                if part['file'].startswith('prefabs/saved/'):
                    read(target, part)
                    continue
                path = live.get(digest)
                if path is None:
                    path = f'prefabs/saved/slices/{digest}.json.gz'
                    if not (target / path).exists():
                        writes[path] = raw
                    else:
                        read(target, dict(file=path, sha256=digest))
                if path != part['file']:
                    part['file'] = path
                    changed = True
            if row is old:
                row.update(file=f'prefabs/saved/{name}-v0-r{revision}.json.gz', planRevision=revision)
                saved.append(row)
            if changed or row is old:
                data = encode(doc)
                writes[row['file']] = data
                row['sha256'] = sha256(data).hexdigest()
        new['planRevision'] = revision + 1
        print(f'{name}: {revision} -> {revision + 1}')

    if writes:
        if catalog.read_bytes() != original:
            raise RuntimeError('Catalog changed during freeze')
        for relative, raw in writes.items():
            path = target / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(gzip.compress(raw, compresslevel=9, mtime=0))
        catalog.write_bytes(encode(current))
        print(f'Wrote {len(writes)} historical files, including {sum("/slices/" in p for p in writes)} slices')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base', required=True, type=Path)
    parser.add_argument('--target', type=Path, default=Path('src/main/resources/assets/gtsr/remaster'))
    parser.add_argument('ids', nargs='+')
    args = parser.parse_args()
    freeze(args.base.resolve(), args.target.resolve(), args.ids)
