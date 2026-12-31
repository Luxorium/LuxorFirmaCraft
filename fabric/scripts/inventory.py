#!/usr/bin/env python3
"""Static migration inventory for a TFC source tree. Use --details for per-file findings.
Explicit imports approximate dependencies. Same-package calls and patched vanilla APIs
can go undetected. Counts are source observations, never a runtime-compatibility score.
"""
import argparse
from collections import Counter, defaultdict, deque
import json
from pathlib import Path
import re

IMPORT = re.compile(r'^\s*import\s+(?:static\s+)?([\w.*]+);', re.M)
NEO = 'net.neoforged.'
MODS = ('vazkii.patchouli', 'mezz.jei', 'dev.emi', 'snownee.jade', 'mcjty.theoneprobe')
ANNOTATION = re.compile(r'^\s*@(GameTest|GameTestGenerator|Test|TestFactory|Disabled)\b', re.M)
HOOK = re.compile(r'^\s*@(Inject|Redirect|Modify\w+|Wrap\w+|Accessor|Invoker|Shadow|Mutable)\b', re.M)
NEO_ID = re.compile(r'"#?(neoforge:[a-z0-9_./-]+)"')
LOADER = re.compile(r'"loader"\s*:\s*"([^"]+)"')


def java(src, details):
    report = {}
    for root in sorted(src.glob('*/java')):
        imports, neo, reverse = {}, {}, defaultdict(set)
        kinds, tests, integrations, hooks = Counter(), Counter(), Counter(), Counter()
        literal, game, client, minecraft = [], [], [], []
        for path in sorted(root.rglob('*.java')):
            name = '.'.join(path.relative_to(root).with_suffix('').parts)
            code = path.read_text(encoding='utf8')
            imports[name] = IMPORT.findall(code)
            direct = [s for s in imports[name] if s.startswith(NEO)]
            if direct:
                neo[name] = direct
                kinds.update({'.'.join(s.split('.')[2:4]) for s in direct})
            for prefix, found in [('net.minecraft.', minecraft), ('net.minecraft.client.', client),
                                  ('net.minecraft.gametest.', game)]:
                if any(s.startswith(prefix) for s in imports[name]):
                    found.append(name)
            integrations.update(p for p in MODS if any(s.startswith(p + '.') for s in imports[name]))
            if re.search(r'"neoforge[":]', code):
                literal.append(name)
            tests.update(ANNOTATION.findall(code))
            if '@Mixin(' in code:
                hooks.update(HOOK.findall(code))
        # Follow explicit top-level class imports including nested types and static members.
        for name, refs in imports.items():
            for ref in refs:
                while ref and ref not in imports:
                    ref = ref.rpartition('.')[0]
                if ref:
                    reverse[ref].add(name)
        affected = dict.fromkeys(neo)
        queue = deque(affected)
        while queue:
            target = queue.popleft()
            for caller in sorted(reverse[target] - affected.keys()):
                affected[caller] = target
                queue.append(caller)
        summary = dict(files=len(imports), minecraft_files=len(minecraft), minecraft_client_files=len(client),
                       neo_files=len(neo), neo_imports=sum(map(len, neo.values())), neo_files_by_api=kinds,
                       indirect_only_within_source_set=len(affected) - len(neo), neo_literal_files=literal,
                       integration_files=integrations, mixin_annotations=hooks, test_annotations=tests,
                       gametest_import_files=game)
        if details:
            summary.update(neo_dependencies=neo, first_edge_toward_neo={k: v for k, v in affected.items() if v})
        report[root.parent.name] = summary
    return report


def resources(src, details):
    groups, ids, loaders, paths = Counter(), Counter(), Counter(), {}
    for path in sorted(src.glob('*/*/**/*.json')):
        rel = path.relative_to(src)
        if rel.parts[1] not in ('resources', 'templates'):
            continue
        kind = '/'.join([rel.parts[2], rel.parts[4]]) if len(rel.parts) >= 5 else rel.parts[2]
        groups[kind] += 1
        content = path.read_text(encoding='utf8')
        found = set(NEO_ID.findall(content))
        if len(rel.parts) >= 4 and rel.parts[3] == 'neoforge':
            found.add('neoforge namespace')
        ids.update(found)
        custom = set(LOADER.findall(content))
        loaders.update(custom)
        if found or custom:
            paths[str(rel)] = sorted(found | custom)
    summary = dict(json_files=sum(groups.values()), json_by_type=groups, neo_files_by_key=ids,
                   neo_files=sum(any(s.startswith('neoforge') for s in row) for row in paths.values()),
                   loader_files_by_key=loaders)
    if details:
        summary['files'] = paths
    return summary


def inventory(root, details=False):
    src = root / 'src'
    if not (src / 'main/java').is_dir():
        raise SystemExit(f'No src/main/java under {root}')
    resources_root = src / 'main/resources'
    configs = {}
    for path in resources_root.glob('*.mixins.json'):
        config = json.loads(path.read_text())
        sides = {s: config.get(s, []) for s in ('mixins', 'client', 'server')}
        names = [config['package'] + '.' + n for group in sides.values() for n in group]
        missing = [n for n in names if not (src / 'main/java' / (n.replace('.', '/') + '.java')).exists()]
        configs[path.name] = dict(total=len(names), per_side={k: len(v) for k, v in sides.items()},
                                  plugin=config.get('plugin'), missing_in_main=missing)
        if details:
            configs[path.name]['classes'] = sides
    at = resources_root / 'META-INF/accesstransformer.cfg'
    enums = resources_root / 'META-INF/enumextensions.json'
    return dict(java=java(src, details), resources=resources(src, details), mixins=configs,
                access_transformer_rules=sum(bool(x.split('#')[0].strip()) for x in at.read_text().splitlines()) if at.exists() else 0,
                extended_enums=[e['name'] for e in json.loads(enums.read_text())['entries']] if enums.exists() else [])


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root', type=Path, nargs='?', default=Path.cwd())
    parser.add_argument('--details', action='store_true')
    args = parser.parse_args()
    print(json.dumps(inventory(args.root, args.details), sort_keys=True, indent=2))
