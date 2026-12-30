# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
# See LICENSE in the project root for all seven terms.
"""A shared slice can become historic long after its first layout was retired."""

import gzip
import json
import shutil
import tempfile
import unittest
from hashlib import sha256
from pathlib import Path

from tools.freeze_remaster_plans import encode, freeze, read


def write(directory, path, doc):
    raw = encode(doc)
    (directory / path).write_bytes(gzip.compress(raw))
    return dict(file=path, sha256=sha256(raw).hexdigest())


def author(directory, chest, length):
    catalog = directory / 'catalog.json'
    data = json.loads(catalog.read_bytes()) if catalog.exists() else dict(prefabs=[dict(id='test', variant=0)])
    part = write(directory, 'prefabs/0.json.gz', [[0, 0, 0, length, 0]])
    root = dict(metadata=dict(chest=chest), slices=[part], palette=['stone'])
    data['prefabs'][0].update(write(directory, 'prefabs/test.json.gz', root))
    catalog.write_bytes(encode(data))


class FreezeRemasterPlansTest(unittest.TestCase):
    def test_node_only_edit_then_slice_replacement(self):
        with tempfile.TemporaryDirectory() as folder:
            zero, one, two = [Path(folder).resolve() / str(i) for i in range(3)]
            (zero / 'prefabs').mkdir(parents=True)
            author(zero, 3, 5)
            shutil.copytree(zero, one)
            author(one, 9, 5)
            freeze(zero, one, ['test'])
            self.assertEqual(1, len(list((one / 'prefabs/saved').rglob('*.json.gz'))))
            shutil.copytree(one, two)
            author(two, 8, 7)
            freeze(one, two, ['test'])
            catalog = json.loads((two / 'catalog.json').read_bytes())
            self.assertEqual(1, len(list((two / 'prefabs/saved/slices').glob('*.json.gz'))))
            rows = catalog['savedPlans'] + catalog['prefabs']
            self.assertEqual([0, 1, 2], [r['planRevision'] for r in rows])
            docs = [json.loads(read(two, d)) for d in rows]
            self.assertEqual([3, 9, 8], [d['metadata']['chest'] for d in docs])
            self.assertEqual([5, 5, 7], [json.loads(read(two, d['slices'][0]))[0][3] for d in docs])
