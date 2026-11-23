#!/usr/bin/env bash
# Static MX source-boundary check; --build additionally assembles all launcher variants.
set -euo pipefail
if [[ $# -gt 1 || ( $# -eq 1 && "$1" != --build ) ]]; then
    echo "Usage: $0 [--build]" >&2
    exit 2
fi
cd "$(dirname "$0")/.."
python3 -I - <<'PY'
from pathlib import Path
import hashlib
import json
import re

root = Path.cwd()
common = ['src', 'dagger', 'src_plugins', 'shared/src',
          'modules/widgetpicker/src', 'modules/appfunctions/src', 'modules/concurrent/src']
quickstep = ['quickstep/src', 'quickstep/dagger', 'quickstep/src_protolog']
variants = {
    'withquickstep': common + quickstep + ['generated-src'],
    'withoutquickstep': common + ['src_no_quickstep', 'generated-src'],
    'go': common + quickstep + ['go/quickstep/src', 'generated-src-go'],
}
# The original platform Fling stub is deliberately excluded by its module build.gradle.
stub = root / 'platform_frameworks_libs/sysui_anim_stub'
excluded = stub / 'src/main/java/com/android/systemui/animation/back/FlingOnBackAnimationCallback.java'

def fqcn(path):
    match = re.search(r'^\s*package\s+([\w.]+)', path.read_text(), re.MULTILINE)
    # Some upstream .java files contain only comments and declare no package/type.
    return match[1] + '.' + path.stem if match else None

mx_types = {}
for path in (root / 'mx/src').rglob('*'):
    if path.suffix in ('.java', '.kt'):
        name = fqcn(path)
        if name in mx_types:
            raise SystemExit(f'Duplicate MX source: {name}')
        mx_types[name] = path

for variant, directories in variants.items():
    for directory in [root / item for item in directories] + [stub]:
        for path in directory.rglob('*'):
            if path.suffix not in ('.java', '.kt') or path == excluded:
                continue
            name = fqcn(path)
            if name in mx_types:
                raise SystemExit(f'{variant}: duplicate {name}: {mx_types[name]} and {path}')
    print(f'{variant}: no duplicate MX FQCN in application sources / animation stubs')

stub_build = (stub / 'build.gradle').read_text()
assert "java.exclude 'com/android/systemui/animation/back/FlingOnBackAnimationCallback.java'" in stub_build
assert (root / 'src/com/android/launcher3/util/SettingsCache.java').is_file()
assert not (root / 'mx/src/com/android/launcher3/util/SettingsCache.java').exists()
metadata = json.loads((root / 'mx/android_security_flags.provenance.json').read_text())
assert hashlib.sha256((root / metadata['artifact']).read_bytes()).hexdigest() == metadata['sha256']
print('SettingsCache location, Fling exclusion and security flags SHA256: OK')
PY
if [[ "${1:-}" == --build ]]; then
    java -jar gradle/wrapper/gradle-wrapper.jar \
        assembleWithquickstepDebug assembleWithquickstepRelease \
        assembleWithoutquickstepDebug assembleWithoutquickstepRelease \
        assembleGoDebug assembleGoRelease
fi
