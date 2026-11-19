# Android dependency maintenance

Initialize the pinned repositories before building:

```sh
git submodule update --init external/android/termux external/android/lua
python android/prepare-deps.py
```

Git 2.x and Python 3.12+ are required. `android/build.ps1` and
`termux/build.ps1` use `VTM_PYTHON` or `python.exe` from PATH; direct Gradle
builds use `VTM_PYTHON` or `python` from PATH. Desktop builds do not use this mechanism.

The active Android manifest pins Termux v0.118.3 and Lua 5.4.8.
SSH uses the Maven dependencies declared in the application build file.
Update the gitlinks and manifest together when changing native source versions.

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
`0003-directvt-screen.patch` adds the read-only remote cell grid, selection based
on remote cell spans, and structured input/resize/mouse/paste hooks. The Android
fit renderer and input share integer pixel boundaries, including clipped wide
glyph matrices. Selection popups use intrinsic dimensions before first layout;
visibility and floating toolbar bounds use terminal-local coordinates. The
workspace uses these hooks without feeding DirectVT output through the ANSI parser;
the emulator provides Java screen state for the process-free view.
The application uses a process-free DirectVT binding and Java SSH authentication.
`0004-horizontal-scroll.patch` adapts the supplied Termux horizontal wheel patch:
touch scrolling locks to the dominant pixel axis for each gesture (ties choose
vertical), reports horizontal wheel codes 66/67 using fitted cell widths, and
suppresses vertical flings for horizontal gestures. Cancellation, multitouch and
focus/session changes clear the gesture state. Physical mouse wheels are unchanged.
Lua needs no patch.

`0005-font-family-spacing.patch` selects imported regular/bold/italic/bold-italic
faces consistently for measurement and drawing, and shares configurable cell
widths with sizing and input coordinates. Ordinary italic overhang does not
trigger glyph shrinking. DirectVT paints cell backgrounds before glyph ink;
complete ordinary glyphs may overhang, while incomplete and enlarged matrices
retain fragment clipping. Font fitting still handles genuinely oversized glyphs.

`0006-selection-menu.patch` removes the unused MORE menu entry and its click
handler, and labels the selection drag action Apply. Copy, Paste and the existing
selection drag behavior are preserved, along with upstream public interfaces.

`0007-line-height.patch` adds optional line heights in text-size multiples,
matching Windows Terminal's em units. Unset values retain the original font
metrics and top padding. Custom heights center the baseline without changing
text size, and share cell geometry across sizing, backgrounds, built-in glyphs,
scrolling, pointer input and selection. Font and width changes retain the
configured height. Extremely short cells cannot produce negative glyph scales.
The app always supplies an explicit multiplier (default 1.20); metric-based
defaults remain available through the legacy renderer interfaces.

`0008-drag-magnifier.patch` shows a magnifier immediately when a direct-touch
long press or repeated press enters the drag state. Android 10+ uses the platform
overlay API; Android 9 uses a non-interactive PopupWindow and bounded, single-flight
window PixelCopy requests. Both use a black/white border and a tiny
white dot with a black outline at the actual sampled touch position, including
clamped edge sampling (2 dp white core, 0.5 dp outline, 3 dp overall diameter). Terminal drawing
refreshes the lens under a stationary finger; dismissal invalidates pending copies.
Cell-based repeated-press recognition accepts 0–5 cells independently in each axis
(default 0, same cell). This base patch retains actual mouse coordinates and existing timing;
the legacy pixel-based GestureDragState entry point remains available. Geometry
and tolerance changes clear the gesture chain.

`0009-selection-word-boundaries.patch` adds literal Unicode boundaries for local
long-press selection. ASCII space is always a boundary; additional characters
apply while gesture drag is disabled. Touched delimiters select only their own
glyph, with DirectVT fragment spans and ANSI wide/combining spans kept intact.
Initial expansion stays on one row. Handle movement, text extraction and remote
selection drag use their existing paths. The pure Java boundary helper supports
process-free JVM coverage.

`0010-multi-tap-alignment.patch` upgrades cell tolerance to fixed-anchor alignment.
The first emitted click cell anchors subsequent presses and releases; aligned
jitter below touch slop emits no motion. Actual dragging follows the finger's
relative pixel displacement from that cell center. A completed drag, timeout,
out-of-range press or interruption breaks the chain. Grid clipping is shared by
mouse output and magnifier sampling. The lens samples the effective operation
point while its window follows the finger, on both platform and Android 9 paths.
Existing settings keys and wire formats remain unchanged.

`0011-dp-multi-tap-expansion.patch` replaces the cell-count margin with an
independent 0–48 dp setting (default 0). Repeated presses use raw touch positions
and Euclidean distance from the first emitted cell rectangle; zero preserves
half-open cell ownership. The fixed anchor and relative dragging from 0010 remain.
Pure TapRegion and TerminalGridGeometry helpers share membership, requested-grid
sizing and fitted integer cell edges with the app’s live settings preview.

To change a dependency, edit a disposable exported tree, generate a unified Git
patch against the pinned commit (including added files), and add it to `series`.
Keep patch files in LF format. Never commit changes inside a submodule as a
substitute for a patch. Run `python android/tests/test_prepare_deps.py` and
rebuild the APK after updating pins or patches.

Termux license notices are retained in `android/licenses/licenses/` and included
in APK assets. Native licenses are collected from the actual prepared sources.
Keep upstream notices and attribution when refreshing patches.
