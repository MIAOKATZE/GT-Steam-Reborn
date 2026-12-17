"""The GTSR gallery cannot become a general resource-stack or companion-Mod launcher."""
import json
from pathlib import Path
import tempfile
import unittest
from types import SimpleNamespace
from unittest.mock import Mock

from tools.testlab import ctm_gallery as ctm


class GalleryGuardTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.client = Path(tmp.name) / 'client'
        self.registry = Path(tmp.name) / 'registry'
        self.args = SimpleNamespace(registry=self.registry, client_plan=Path(tmp.name) / 'plan.json',
                                    heap_mib=4096, bundle='fixed')
        self.args.client_plan.write_text(json.dumps(ctm.plan()))
        self.host = Mock(REGISTRY=self.registry)
        self.host.unredirected.side_effect = lambda path: path
        self.host.registered.return_value = {'_path': self.client}
        self.host.mods_in.return_value = [{'modid': 'MyCTMLib', 'version': '1.5.2-292'}]
        self.host.read.side_effect = lambda path: json.loads(path.read_text())
        self.host.sha.return_value = ctm.DIGEST
        self.host.inventory.return_value = []
        self.stack = dict(sourceInstance=str(Path(tmp.name)/'reference'),
                          packs=[dict(relativePath='resourcepacks/'+name, sha256=sha) for name,sha in ctm.PACKS])

    def check(self):
        return ctm.authorize(self.host, self.args, self.stack, self.client)

    def test_non_extensible_profile(self):
        self.assertEqual(ctm.DIGEST, self.check()['runtime']['sha256'])
        steps = [r['op'] for r in ctm.plan()]
        self.assertLess(steps.index('galleryCleanup'), steps.index('invoke'))
        self.assertEqual('galleryCleanup', steps[-1])
        self.assertEqual(['mega', 'hub'], [q['kind'] for q in ctm.plan() if q.get('stage') == 'place'])
        self.args.client_plan.write_text(json.dumps([*ctm.plan(), {'op': 'invoke'}]))
        with self.assertRaisesRegex(ValueError, 'exact two-machine'):
            self.check()

    def test_changed_priority_or_artifact_refused(self):
        self.stack['packs'].reverse()
        with self.assertRaisesRegex(ValueError, 'precedence'):
            self.check()
        self.stack['packs'].reverse()
        self.host.sha.return_value = 'wrong'
        with self.assertRaisesRegex(ValueError, 'MyCTMLib'):
            self.check()
        self.host.sha.return_value = ctm.DIGEST
        self.host.inventory.return_value = [{'modId': 'myctmlib'}]
        with self.assertRaisesRegex(ValueError, 'pre-existing'):
            self.check()

    def test_no_alternate_client_or_heap(self):
        self.args.heap_mib = 8192
        with self.assertRaisesRegex(ValueError, '4096'):
            self.check()
        self.args.heap_mib = 4096
        self.args.registry = Path('unregistered')
        with self.assertRaisesRegex(ValueError, 'registered'):
            self.check()
