# Android dependency maintenance

Initialize the pinned repositories before building:

```sh
git submodule update --init --recursive
python android/prepare-deps.py
```

Git 2.x and Python 3.12+ are required. `android/build.ps1` and
`termux/build.ps1` use `VTM_PYTHON` or `python.exe` from PATH; direct Gradle
builds use `VTM_PYTHON` or `python` from PATH. Desktop builds do not use this mechanism.

The gitlinks and `android/dependencies.json` pin Termux v0.118.3, OpenSSH
10.6p2, OpenSSL 3.5.6, zlib 1.3.1 and Lua 5.4.8. Update both the gitlink and
the manifest when changing versions. Preparation rejects missing, modified or
unexpected checkouts rather than silently incorporating local changes.

Each dependency's `series` lists patches in application order. Preparation
exports committed files with `git archive`, checks each patch with `git apply
--check`, then applies it. Only completed exports are published under
`android/build/third-party/<fingerprint>/`. The fingerprint includes the script,
commits, patch order and patch contents. Repeated preparation reuses the result;
changed inputs produce a new directory. Submodules are never patched or built
in place. Build copies also hold native configure/make outputs; after changing
NDK or native configure flags, use a fresh build cache.

Termux's patch preserves the previous terminal emulator/view integration:
AGP/manifest adaptation, owned-session shutdown, keyboard hooks, gestures,
rendering, built-in glyphs and regression tests. Only these two modules are used.
OpenSSH's patch preserves the host-key confirmation bridge and Android sentinel,
secure erasure and resolver compatibility changes. OpenSSL, zlib and Lua
currently need no patches. OpenSSH's pinned release includes `configure`; a
future pin without it requires MSYS2 autoconf and automake (`autoreconf`).

To change a dependency, edit a disposable exported tree, generate a unified Git
patch against the pinned commit (including added files), and add it to `series`.
Keep patch files in LF format. Never commit changes inside a submodule as a
substitute for a patch. Run `python android/tests/test_prepare_deps.py` and
rebuild the APK after updating pins or patches.

Termux license notices are retained in `android/licenses/licenses/` and included
in APK assets. Native licenses are collected from the actual prepared sources.
Keep upstream notices and attribution when refreshing patches.
