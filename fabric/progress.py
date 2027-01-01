"""Produce one reviewed checklist and score for the fork and its release workflow."""
from collections import Counter
import csv
import io
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parent
REPO = 'https://github.com/Luxorium/LuxorFirmaCraft'
# Alphas which finished Alpha 8 findings early
EARLY = {'7.4': 'matching devices, survival, the world and animals to TFC', '7.5': 'opening world generation to add-ons'}


def rows(name):
    with (ROOT / name).open(encoding='utf-8', newline='') as file:
        yield from csv.DictReader(file)


def read_history():
    audit = list(rows('port-plan.csv'))
    items = {row['ref']: row for row in sorted(audit, key=lambda r: r['ref'])}
    if len(items) != len(audit) or len(items) != 617:
        raise ValueError('Baseline changed. Review scope and preserve historical scores.')
    state = dict.fromkeys(items, 'open')
    history = {}
    evidence = {}
    previous = ()
    for row in rows('milestones.csv'):
        number, status = row['alpha'], row['status']
        if not re.fullmatch(r'[1-9]\d*(?:\.[1-9]\d*)?', number):
            raise ValueError(number)
        key = tuple(map(int, number.split('.')))
        refs = row['refs'].split()
        if key < previous or not row['evidence'].strip() or (status == 'unchanged') != (not refs):
            raise ValueError(row)
        previous = key
        for ref in refs:
            if ref not in state or status not in ('open', 'partial', 'implemented') or state[ref] == status:
                raise ValueError(row)
            state[ref] = status
            evidence[ref] = number, row['evidence']
        history[number] = state.copy()
    if Counter(history['6'].values()) != {'implemented': 51, 'partial': 156, 'open': 410}:
        raise ValueError('The reviewed Alpha 6 baseline has changed')
    return items, history, evidence


def summary(state):
    counts = Counter(state.values())
    done, partial = counts['implemented'], counts['partial']
    score = f'{(done + partial / 2) / len(state):.1%}'
    return done, partial, counts['open'], score


def outstanding(history, number, baseline):
    return [ref for ref, original in history['6'].items()
            if original == baseline and history[number][ref] != 'implemented']


def publication(number):
    items, history, evidence = read_history()
    if number != next(reversed(history)):
        raise ValueError('Record the review for this alpha in milestones.csv first')
    for phase, group in ((7, 'partial'), (8, 'open')):
        left = outstanding(history, number, group)
        if int(number.split('.')[0]) >= phase and left:
            raise ValueError(f'Alpha {phase} scope still has {len(left)} pending items including {left[:5]}')
    for filename, content in reports(items, history, evidence).items():
        if (ROOT / filename).read_bytes() != content.encode():
            raise ValueError('Stale checklist. Run python3 fabric/progress.py')
    return summary(history[number])


def reports(items, history, evidence):
    version = next(reversed(history))
    state = history[version]
    developing = f"version = '0.1.0-alpha.{version}-dev'" in (ROOT / 'build.gradle').read_text(encoding='utf-8')
    phase = 'in development' if developing else 'review'
    done, partial, opened, score = summary(state)
    table = io.StringIO()
    writer = csv.writer(table, lineterminator='\n')
    writer.writerow(['ref', 'target', 'status', 'priority', 'domain', 'area', 'action', 'source', 'last review', 'evidence'])
    groups = {'implemented': 'Baseline', 'partial': 'Alpha 7', 'open': 'Alpha 8'}
    for key, row in items.items():
        early = evidence.get(key, ('',))[0]
        target = f'Alpha {early}' if early in EARLY and state[key] == 'implemented' else groups[history['6'][key]]
        writer.writerow([key, target, state[key], row['priority'], row['domain'], row['area'],
                         row['change'], row['source_url'], *evidence.get(key, ('6', 'No credit assigned'))])
    lines = [f'# LuxorFirmaCraft · {score} checklist coverage', '',
             f'Alpha {version} {phase} · **{done} implemented** · **{partial} partial** · **{opened} open**',
             '', '[All 617 tasks](checklist.csv) · [Change history](milestones.csv) · [Source audit](port-plan.csv)', '',
             'Each finding earns one point for an implemented change, half for a working subset and zero otherwise. '
             'Reviews measure code coverage of the checklist. The findings overlap and vary in size. '
             'The score cannot predict hours remaining, runtime stability or identical worlds. '
             'Scores through Alpha 6 are retrospective source reviews.', '',
             '## Road to 1.0.0', '']
    for phase, baseline, total, goal in [(7, 'partial', 156, 'finish every partial item from Alpha 6'),
                                        (8, 'open', 410, 'implement the remaining Alpha 6 findings')]:
        left = len(outstanding(history, version, baseline))
        lines.append(f'- **Alpha {phase}** · {total-left}/{total} · {goal}.')
        if phase == 7:
            for early, goal in EARLY.items():
                matched = sum(number == early and state[key] == 'implemented' for key, (number, _) in evidence.items())
                lines.append(f'- **Alpha {early}** · {matched} Alpha 8 findings finished early by {goal}.')
    lines += ['- **Beta** · Compare worlds at identical seeds, coordinates and settings. Play through progression. Check save and reload, dedicated servers, multiplayer, performance and Vulkan compatibility.',
              '- **Release candidate** · Verify the exact proposed build, fix blockers and repeat the affected checks.',
              '- **1.0.0** · Ship the complete Fabric port with verified behavior, attribution, source and checksums.',
              '', '## Work by area', '',
              '| Area | Implemented | Partial | Open | Coverage |', '|---|---:|---:|---:|---:|']
    for domain in dict.fromkeys(row['domain'] for row in items.values()):
        values = {k: state[k] for k in items if items[k]['domain'] == domain}
        lines.append('| ' + domain + ' | ' + ' | '.join(map(str, summary(values))) + ' |')
    lines += ['', '## Release history', '', '| Tag | Implemented | Partial | Open | Coverage |', '|---|---:|---:|---:|---:|']
    for number, values in reversed(history.items()):
        if developing and number == version:
            continue
        tag = f'v0.1.0-alpha.{number}'
        lines.append(f'| [{tag}]({REPO}/releases/tag/{tag}) | ' + ' | '.join(map(str, summary(values))) + ' |')
    lines += ['', 'Alpha 4 had a world creation crash. Alpha 5 failed at startup. Both have hotfixes. '
              'Fixes can leave coverage unchanged.', '',
              'For a new alpha, append reviewed changes and evidence to `milestones.csv`, then run '
              '`python3 fabric/progress.py`. Use `unchanged` with an empty reference field for a fix that leaves the score unchanged.', '']
    return {'PROGRESS.md': '\n'.join(lines), 'checklist.csv': table.getvalue()}


if __name__ == '__main__':
    for filename, content in reports(*read_history()).items():
        (ROOT / filename).write_bytes(content.encode())
