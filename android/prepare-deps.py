"""Export pinned Android submodules and apply ordered patches to build copies."""
import hashlib
import io
import json
import os
from pathlib import Path
import subprocess
import tarfile
import tempfile

ROOT = Path(__file__).resolve().parent.parent


def git(*args, cwd=ROOT):
    return subprocess.check_output(['git', *map(str, args)], cwd=cwd)


def prepare():
    pins = json.loads((ROOT / 'android/dependencies.json').read_text())
    digest = hashlib.sha256(Path(__file__).read_bytes())
    patches = {}
    for name, commit in pins.items():
        source = ROOT / 'external/android' / name
        if not (source / '.git').exists():
            raise RuntimeError(f'Initialize dependency: git submodule update --init external/android/{name}')
        if git('rev-parse', 'HEAD', cwd=source).decode().strip() != commit:
            raise RuntimeError(f'{name}: checkout differs from android/dependencies.json')
        if git('status', '--porcelain', cwd=source).strip():
            raise RuntimeError(f'{name}: submodule has local changes; preserve them before building')
        digest.update(name.encode() + commit.encode())
        directory = ROOT / 'android/patches' / name
        series = directory / 'series'
        patches[name] = []
        if series.exists():
            digest.update(series.read_bytes())
            for entry in series.read_text().splitlines():
                if not entry.strip() or entry.startswith('#'):
                    continue
                patch = directory / entry
                if patch.parent.resolve() != directory.resolve():
                    raise RuntimeError('Patch must be a file in its series directory')
                digest.update(patch.read_bytes())
                patches[name].append(patch)
    cache = ROOT / 'android/build/third-party'
    cache.mkdir(parents=True, exist_ok=True)
    target = cache / digest.hexdigest()[:20]
    if not (target / '.complete').exists():
        # Publish only a completely prepared tree; never reuse a partial export.
        with tempfile.TemporaryDirectory(dir=cache) as temporary:
            work = Path(temporary)
            for name, commit in pins.items():
                destination = work / name
                destination.mkdir()
                archive = git('archive', '--format=tar', commit,
                              cwd=ROOT / 'external/android' / name)
                with tarfile.open(fileobj=io.BytesIO(archive)) as tar:
                    tar.extractall(destination, filter='tar')
                for patch in patches[name]:
                    for flags in (['--check'], []):
                        git('apply', '--unsafe-paths', *flags,
                            '--directory=' + destination.as_posix(), patch)
            (work / '.complete').write_text('Prepared pinned sources\n')
            try:
                os.rename(work, target)
            except OSError:
                if not (target / '.complete').exists():
                    raise
    return target


if __name__ == '__main__':
    print(prepare())
