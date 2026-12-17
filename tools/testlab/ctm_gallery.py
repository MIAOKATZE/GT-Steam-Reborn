"""Two-machine connected-texture comparison, restricted to the registered GTSR gallery."""
from pathlib import Path
import argparse
import hashlib
import json

RUNTIME = 'MyCTMLib-1.5.2-292.jar'
DIGEST = 'b86db3e508cfb17c60b135da98ad77f50885f724778995e18b6c4cbfaf84232c'
PACKS = (
    ('Modernity-29x-6305996.zip', '5dc86a776140c978c4eb7731245b73dc47d76ad78810b9f3bc3f8bc5faad26be'),
    ('ModernityAdjunct-f1-1.6.zip', '9203287879922b7acb301613a603a767160ea483bd35f9bea192c16356b5c299'),
    ('Modernity-f1-3.10.2.zip', 'e233080b4b3cf901b0e36cd3042d998ca07400905c2248434f777e3a61677205'),
    ('Modernity-GTNH-UI.zip', '2ea3e8bbddc033e733351d3802d3f5f497f0c5ba5a81a51a13f7f71be45a9f24'),
)


def plan():
    """Exact non-extensible operations. No path, code or placement data is supplied by the caller."""
    steps = [dict(op='group', name='ctm-structures', language='zh_CN'),
             # Retire the automatically tracked overworld bootstrap controller while its
             # chunk is still loaded. Re-entering it after changing dimensions yields a
             # different TileEntity object and must never pass the identity guard.
             dict(op='galleryCleanup', side='server'),
             dict(op='invoke', side='server', target={'target': {'ref': 'server'}, 'call': 'getCommandManager|func_71187_D', 'args': []},
                  method='executeCommand|func_71556_a', args=[{'ref': 'serverPlayer'}, 'gtsrtest enter']),
             dict(op='wait', ticks=60)]
    for kind, views in (('mega', ['overview', 'glass', 'shell', 'gear', 'face']),
                        ('hub', ['overview', 'pipe', 'frame', 'face'])):
        steps.extend([dict(op='galleryStructure', side='server', kind=kind, stage='place', timeoutTicks=1500),
                      dict(op='wait', ticks=45), dict(op='galleryStructure', side='server', kind=kind, stage='inspect', timeoutTicks=1200)])
        for view in views:
            name = kind + '-' + view
            steps.extend([dict(op='galleryStructure', side='server', kind=kind, stage='move', view=view),
                          dict(op='wait', ticks=50), dict(op='galleryStructure', kind=kind, stage='look', view=view),
                          dict(op='wait', ticks=90 if view == 'overview' else 35),
                          dict(op='galleryStructure', kind=kind, stage='capture', view=view, name=name),
                          dict(op='wait', ticks=5)])
    return steps + [dict(op='galleryStructure', side='server', stage='finish'), dict(op='galleryCleanup', side='server')]


def check_plan(host, path):
    path = host.unredirected(path)
    if path.stat().st_size > 65536 or host.read(path) != plan():
        raise ValueError('Only the exact two-machine connected-texture gallery is permitted')
    return host.sha(path)


def authorize(host, args, packs, root):
    """Called after the shared host has already validated every pack and its priority."""
    if (args.registry.resolve() != host.REGISTRY.resolve() or root != host.registered(host.REGISTRY, 'gtsr', 'client')['_path']
            or not args.bundle or not args.client_plan or args.heap_mib != 4096):
        raise ValueError('Connected-texture gallery requires registered GTSR, 4096 MiB, an explicit bundle and plan')
    if [(Path(r['relativePath']).name, r['sha256']) for r in packs['packs']] != list(PACKS):
        raise ValueError('Connected-texture comparison pack identity or precedence changed')
    jar = host.unredirected(Path(packs['sourceInstance']) / 'mods' / RUNTIME)
    if host.sha(jar) != DIGEST or not any(m.get('modid') == 'MyCTMLib' and m.get('version') == '1.5.2-292' for m in host.mods_in(jar)):
        raise ValueError('The pinned MyCTMLib reference artifact was not found')
    if (root / 'mods' / RUNTIME).exists() or any(str(m['modId']).casefold() == 'myctmlib' for m in host.inventory(root / 'mods')):
        raise ValueError('Refusing to replace a pre-existing MyCTMLib installation')
    return dict(planSHA256=check_plan(host, args.client_plan),
                runtime=dict(modId='MyCTMLib', path=str(jar), version='1.5.2-292', sha256=DIGEST))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path)
    dest = parser.parse_args().output
    with dest.open('x', encoding='utf-8') as stream:
        json.dump(plan(), stream, indent=2)
    with dest.with_suffix('.manifest.json').open('x', encoding='utf-8') as stream:
        json.dump({'sha256': hashlib.sha256(dest.read_bytes()).hexdigest(), 'scope': 'GTSR two-machine CTM gallery'}, stream)
