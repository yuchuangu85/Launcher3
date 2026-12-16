#!/usr/bin/env bash
# Restore Android 17 QPR2 prebuilts from the captured qpr2-deps directory and OrbStack.
# Usage: tools/fetch-framework-prebuilts.sh [--verify-only]
# Set QPR2_DEPS_DIR to use a different copy of the capture; default: sibling qpr2-deps.
# Capture digests identify the actual artifacts, not a Git or Soong build revision.
set -euo pipefail

case "$#:${1:-}" in
  0:) verify_only=false ;;
  1:--verify-only) verify_only=true ;;
  *) printf 'Usage: %s [--verify-only]\n' "$0" >&2; exit 2 ;;
esac

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CAPTURE="${QPR2_DEPS_DIR:-$ROOT/../qpr2-deps}"
DEST="$ROOT/prebuilts/framework"

read_jar() {
  if [[ -z "$2" ]]; then
    cat -- "$CAPTURE/$1"
  else
    # Expand HOME and the positional parameter inside the VM, without consuming the manifest.
    # shellcheck disable=SC2016
    orb -m Yuchuan bash -c 'cat -- "$HOME/aosp-build-android17-qpr2/out/soong/.intermediates/$1"' _ "$2" </dev/null
  fi
}

if [[ -e "$DEST/cuebarlib.jar" ]]; then
  printf 'Warning: %s/cuebarlib.jar is not managed here; :cuebarlib builds from source.\n' "$DEST" >&2
fi

tmp=
trap 'if [[ -n "$tmp" ]]; then rm -f -- "$tmp"; fi' EXIT
if ! "$verify_only"; then
  mkdir -p -- "$DEST"
fi

# Restore the three merged jars byte-for-byte from the capture. Their inputs were
# each module's android_common/javac and android_common/kotlin jars, in that order:
# skip directory entries, keep the first manifest, and reject other differing
# duplicates. Copying the pinned capture also preserves ZIP metadata.
# StatsD headers, view_capture and WindowManager-Shell.jar are unchanged LFS
# compile inputs from the previous Gradle baseline; leave those files untouched.
# Format: <sha256> <filename> [Soong path relative to .intermediates]
while read -r expected jar src; do
  if "$verify_only"; then
    actual=$(read_jar "$jar" "$src" | shasum -a 256)
  else
    tmp=$(mktemp "$DEST/.$jar.XXXXXX")
    read_jar "$jar" "$src" > "$tmp"
    actual=$(shasum -a 256 < "$tmp")
  fi
  actual=${actual%% *}
  if [[ "$actual" != "$expected" ]]; then
    printf 'SHA-256 mismatch for %s: expected %s, got %s\n' "$jar" "$expected" "$actual" >&2
    exit 1
  fi
  if ! "$verify_only"; then
    chmod 644 "$tmp"
    mv -f -- "$tmp" "$DEST/$jar"
    tmp=
  fi
  printf 'OK   %s\n' "$jar"
done <<'JARS'
d11102e100ec2e6e482cbd43aa5ae178f49b89d46dad5744c03c61482f37ba4e SystemUI-statsd.jar
99a7418aa8d812adf635a4a38bda1935a2e2e6b3a4a3f31db01e38693b916ac0 SystemUI.jar
5273317d9d2c4fcd7ab2dd66a2006332d24dd08269aaf9e4643887ab3e8516c2 SystemUISharedLib.jar
5cda540dc3ebb211a91601942b613c7079abe73bd4aa159b5da4349d2f344aff WindowManager-Shell-shared-AOSP.jar
f4850832745a9b8777a61601f67dde2875e15e793e916072abab59a699ee8b3e WindowManager-Shell-shared.jar
5693aa6926ca19622721563291e1544196f75aa25e2f522857058407329b26dc android.appwidget.flags-aconfig-java.jar
fdf57c55622296a6228423afd5ec40c6d4c54fedce155d7f79ef7953d495dfe3 android.companion.flags-aconfig-java.jar
b2f13dbb5247fd80a1de15603d0637ce97fc20ac15b2c8c01e45fc4b42ac503e android.content.pm.flags-aconfig-java.jar
09f34d323476995ac80fdcdae8df56ffe33e59af385d0a4a97a993e48c6c6e1e android.multiuser.flags-aconfig-java.jar
a5f369e5357ec6a9cb8fb3adae1b22d8f3eef400a3d2436010ce257747dc9a25 android.os.flags-aconfig-java.jar
f77c4b169c511d12f5864fff36ece7fc41d282e6e3a0c6c53526019e8fa716a7 android.os.multisensory.flags-aconfig-java.jar
85ee81dea1b07e613299539627722e51ca1e3f04f83f5812723d8e8e3b5dc7b5 android.service.personalcontext.flags-aconfig-java.jar
eab5badc180141fc374cd0d4bfd1ea80d7844d91727b35bb97689d6eb8097bcc android.view.flags-aconfig-java.jar
d4e0d57db7ea289a9bd27730d8ca70af1c9a5b8859b3a52bc2af4feee68e54e4 android.view.inputmethod.flags-aconfig-java.jar
fbf03c1bf1882cead3d3b1c41aab262666b49d19166da613135723af94b96945 android_security_flags.jar
36db9ac30a9e9cf4dec14703608276bdc19115ae608ca5143338d44eb1b0dce4 com.android.hardware.input-aconfig-java.jar
62b8b0144b12846333cdb5253528f91e3bbcaa039549c170d237cda698182fbf com_android_launcher3_flags_lib.jar
48a4cc7bd82f671379f43ea6573a2867f6cfc7a0501b4aa253e2846f93837a45 com_android_systemui_flags_lib.jar
ac0105263a8c57e62c18054a2fcf6f50ebc3b810ac8b5e18b765089ebf5d4d31 com_android_systemui_shared_flags_lib.jar
d37a229e0431376faff2c81b092d42b7ab07c3693c290cbce535c06be79b7215 com_android_window_flags_lib.jar
28348e487b52a8480abf44a0c3b9ccc8a368c80143aebe29a9def0674475fb7f com_android_wm_shell_flags_lib.jar
1f865bff191a9c278bfd5b90b28552a46b0c55516f000f717557a3c63a534239 framework-android17.jar
ece3c8b28f1b0b5d2d4cea91306e349319ceaef65ec5f9e6061a4fc3cfb2782c mediaprovider_exported_aconfig_flag_lib.jar
097d4f2352a5c1d6ce19b9d498fc1920494dc878e557515a4882ed6fa072174e uilatencystats_flags_core_java_lib.jar
JARS
