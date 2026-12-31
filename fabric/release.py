"""Publish a new Fabric alpha from the exact commit built by GitHub Actions."""
from hashlib import sha256
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from zipfile import ZipFile

from progress import publication

REPO = 'Luxorium/LuxorFirmaCraft'
BRANCH = 'fabric-26.4.x'
ROOT = Path(__file__).resolve().parent
API = f'repos/{REPO}'


def run(*args):
    return subprocess.check_output(args, text=True).strip()


def api(path, **fields):
    args = ['gh', 'api', f'{API}/{path}']
    for key, value in fields.items():
        args.extend(['-f', f'{key}={value}'])
    return json.loads(run(*args))


def release_for(tag):
    # Listing also returns unpublished drafts to the publishing job.
    rows = run('gh', 'api', '--paginate', f'{API}/releases?per_page=100',
               '--jq', f'.[] | select(.tag_name == "{tag}") | @json')
    return json.loads(rows) if rows else None


def check_tag(tag, commit):
    ref = 'refs/tags/' + tag
    refs = run('git', 'ls-remote', '--tags', 'origin', ref, ref + '^{}')
    if not refs:
        return False
    remote = {name: sha for sha, name in (line.split() for line in refs.splitlines())}
    if remote.get(ref + '^{}', remote[ref]) != commit:
        raise SystemExit(f'{tag} points to a different commit. Existing tags are immutable.')
    return True


def make_tag(tag, title, commit):
    if not check_tag(tag, commit):
        obj = api('git/tags', tag=tag, message=title, object=commit, type='commit')
        api('git/refs', ref='refs/tags/' + tag, sha=obj['sha'])
        if not check_tag(tag, commit):
            raise SystemExit(f'Could not verify {tag}')


def assets(folder, stem, version, commit):
    jar = folder / (stem + '.jar')
    source = folder / (stem + '-source.zip')
    sums = folder / 'SHA256SUMS.txt'
    with ZipFile(jar) as z:
        mod = json.loads(z.read('fabric.mod.json'))
        if mod['id'] != 'tfc' or mod['version'] != version:
            raise SystemExit('JAR metadata differs from the release version')
        for entry in ('META-INF/LICENSE.txt', 'META-INF/README.md', 'META-INF/LICENSE-FastNoiseLite.txt'):
            z.getinfo(entry)
        if any('/sounds/music/' in name for name in z.namelist()):
            raise SystemExit('Unexpected music in the Fabric JAR')
    if run('git', 'ls-tree', '-r', '--name-only', commit, 'src/main/resources/assets/tfc/sounds/music'):
        raise SystemExit('Unexpected soundtrack files in the source tree')
    run('git', 'archive', '--format=zip', '--prefix=LuxorFirmaCraft/', '-o', str(source), commit)
    sums.write_text(''.join(f'{sha256(p.read_bytes()).hexdigest()}  {p.name}\n' for p in (jar, source)))
    return {p.name: (p, 'sha256:' + sha256(p.read_bytes()).hexdigest()) for p in (jar, source, sums)}


def notes(number, mc, commit, coverage):
    done, partial, opened, score = coverage
    text = (ROOT / 'PORT.md').read_text()
    section = re.search(rf'^## Alpha {re.escape(number)} changes\s*\n(.*?)(?=^## |\Z)', text, re.M | re.S)
    changes = section[1].strip() if section else 'See the linked source for changes in this snapshot.'
    return f"""**Port checklist · {score}** · {done} implemented · {partial} partial · {opened} open

[View the reviewed checklist and roadmap](https://github.com/{REPO}/blob/{commit}/fabric/PROGRESS.md). Each partial item earns half credit. This score measures implementation coverage. Stability and world parity require separate checks.

Experimental Fabric build for Minecraft {mc}. Use a separate instance and a fresh world.

{changes}

Install the JAR alongside Fabric API. Use only one version of the mod. This port uses the original `tfc` namespace and includes a native Field Guide without Patchouli.

The release workflow builds the JAR without launching Minecraft or running gameplay tests. See the [build instructions and license notices](https://github.com/{REPO}/blob/{commit}/README.md) and the attached source archive. The soundtrack is excluded."""


def verify(release, files, *, allow_missing=False):
    uploaded = set()
    for asset in release['assets']:
        name = asset['name']
        if name not in files:
            raise SystemExit(f'Unexpected release asset {name}')
        path, digest = files[name]
        if asset['state'] != 'uploaded' or asset['size'] != path.stat().st_size or asset['digest'] != digest:
            raise SystemExit(f'GitHub asset differs from this build: {name}')
        uploaded.add(name)
    missing = files.keys() - uploaded
    if missing and not allow_missing:
        raise SystemExit(f'Missing release assets: {missing}')
    return [str(files[name][0]) for name in sorted(missing)]


def main():
    mode, = sys.argv[1:]
    if mode not in ('plan', 'publish'):
        raise SystemExit('Expected plan or publish')
    commit = run('git', 'rev-parse', 'HEAD')
    if (os.environ['GITHUB_REPOSITORY'] != REPO or os.environ['GITHUB_REF'] != 'refs/heads/' + BRANCH
            or os.environ['GITHUB_SHA'] != commit):
        raise SystemExit('Expected the Fabric branch and exact triggering commit')
    version, = re.findall(r"""^version\s*=\s*['"]([^'"]+)['"]\s*$""", (ROOT / 'build.gradle').read_text(), re.M)
    alpha = re.fullmatch(r'(\d+\.\d+\.\d+)-alpha\.([1-9]\d*(?:\.[1-9]\d*)?)', version)
    if not alpha:
        print('Skipping non-alpha version')
        return
    tag = 'v' + version
    release = release_for(tag)
    if release and not release['draft']:
        print(f'{tag} is already published. Leaving it unchanged.')
        return
    coverage = publication(alpha[2])
    check_tag(tag, commit)
    mc, = re.findall(r'^minecraft_version=([0-9.]+)$', (ROOT / 'gradle.properties').read_text(), re.M)
    stem = f'LuxorFirmaCraft-Fabric-{mc}-{version}'
    if mode == 'plan':
        with open(os.environ['GITHUB_OUTPUT'], 'a') as output:
            print(f'version={version}\njar={stem}.jar', file=output)
        return

    folder = Path(os.environ['RUNNER_TEMP']) / 'release'
    files = assets(folder, stem, version, commit)
    title = f'LuxorFirmaCraft {alpha[1]} Alpha {alpha[2]} · Fabric {mc} · {coverage[3]} checklist'
    make_tag(tag, title, commit)
    if not release:
        release = json.loads(run('gh', 'api', f'{API}/releases', '-f', f'tag_name={tag}',
                                 '-f', f'target_commitish={commit}', '-f', f'name={title}',
                                 '-f', 'body=' + notes(alpha[2], mc, commit, coverage), '-F', 'draft=true', '-F', 'prerelease=true'))
    if not release['draft'] or not release['prerelease'] or release['tag_name'] != tag or release['name'] != title:
        raise SystemExit('Refusing to modify an unrelated release')
    missing = verify(release, files, allow_missing=True)
    if missing:
        run('gh', 'release', 'upload', tag, *missing, '--repo', REPO)
    path = 'releases/' + str(release['id'])
    verify(api(path), files)
    run('gh', 'api', '--method', 'PATCH', f'{API}/{path}', '-F', 'draft=false', '-F', 'prerelease=true')
    public = api('releases/tags/' + tag)
    verify(public, files)
    if public['draft'] or not public['prerelease'] or not check_tag(tag, commit):
        raise SystemExit('Could not verify the published prerelease')
    print(public['html_url'])


if __name__ == '__main__':
    main()
