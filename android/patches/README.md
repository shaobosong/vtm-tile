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

`0012-anchored-long-press.patch` adds an optional two-stage long press. The first
long press adjusts a local source point with the existing lens and sends no input.
A second long press sends left-down at the source then an immediate move to the
current finger; subsequent motion is absolute and release completes the workflow.
State queries distinguish lens activity from a remotely held button. Cancellation
and existing interruption paths release a remotely held button once and preserve
the configured long-press mode.

`0013-anchor-toolbar-and-cell-marker.patch` makes a pending short tap exit anchoring
through the ordinary click/chain path, preserving double/triple clicks and relative
multi-tap dragging. Input picking and local anchor painting share clipped cell
geometry. Later patches replace its original presentation while retaining these
input fixes.

`0014-anchor-mask-and-glyph-footprint.patch` replaces the cell outline with a
configurable translucent RGB fill (cyan #00BCD4, 75% transparent by default).
Appearance updates invalidate painting only. Existing magnifier code keeps its
original coordinates and appearance. A pure,
read-only GlyphFootprint helper resolves ANSI cells through TerminalRow mappings
and DirectVT cells through matching text, width/height and fragment offsets. It
returns non-overlapping visible row spans, preserving holes and clipped origins
without grouping adjacent unrelated copies of the same text. Terminal and local
settings previews share footprint, grid and mask painting code; RGB editing is
independent of background editing and transparency is applied exactly once.

`0015-remove-anchor-menu-and-point.patch` leaves the local anchor overlay as a
translucent glyph mask. Touch and timer transitions invalidate the terminal so
local adjustments still repaint without remote input. Selection toolbar bounds
remain private to text selection; the magnifier operation indicator is unchanged.
The app now uses one terminal preview component for both normal appearance and
mask samples, including natural glyph sizes, font styles, fixed frame height and
shared draft background image decoding. Unicode mask targets are derived after
wrapping rather than tied to a fixed grid.

`0016-continuous-magnifier-sampling.patch` separates continuous lens sampling
from the held mouse operation. An aligned repeated press samples the first-cell
center plus the current finger displacement immediately, while operation output
retains its original touch-slop filtering. The platform lens projects its white
point using the operation coordinate and the actual source rectangle. Android 9
captures the operation and sampling rectangle together for each PixelCopy request,
retaining single-flight copies, dirty follow-ups and generation-based cancellation.
Window placement continues to follow the finger. No gesture setting, click-chain
classification or wire event changes are introduced.

`0017-magnifier-sampling-indicator.patch` makes the white point follow the
continuous sample instead of the touch-slop-filtered mouse operation. Both lenses
project the sampling point through the actual source rectangle, retaining correct
edge offsets. Android 9 captures the sample with each PixelCopy request so the
indicator and pixels belong to the same frame. The internal lens interface needs
only sampling and finger coordinates again; gesture state and mouse output remain
unchanged.

To change a dependency, edit a disposable exported tree, generate a unified Git
patch against the pinned commit (including added files), and add it to `series`.
Keep patch files in LF format. Never commit changes inside a submodule as a
substitute for a patch. Run `python android/tests/test_prepare_deps.py` and
rebuild the APK after updating pins or patches.

`0018-scale-lifecycle.patch` forwards scale begin/end events to clients through
default callbacks and resets the view's accumulated factor at gesture boundaries.
The application uses these events to scope integer font-step accumulation to one pinch.

`0019-long-press-actions.patch` defers direct long-press button-down until motion
crosses touch slop. A stationary release opens a native floating ActionMode with
left/right actions and double/triple click overflow actions. Anchored selection stays
local and opens the full menu on release; only an explicit anchor action arms a
one-, two- or three-press drag. Its next long press holds the final press and moves
to the finger, releasing without another menu. The glyph mask is visible only
while a confirmed anchor waits. The Abc anchor action appears only in anchored mode.
Primary titles use 24 dp ImageSpans. On each draw, SystemMenuIconSpan reads night
mode from system Resources and resolves the corresponding framework foreground,
independently of the app setting, owner theme or text Paint. Light system mode uses
dark icons and dark mode uses light icons. Mouse icons restore their first-version geometry: the original outline, mirrored
left/right button fills, a solid centerline and a horizontal divider, without a
separate wheel or inverted capsule. The original owner-theme tint is not restored. The selected-A Abc icon has no caret. No middle-button action is added.
Menus share gesture cancellation and geometry invalidation, with no settings or
DirectVT protocol changes. Copy/Apply text selection retains its native action mode.
Host-only NativeMenuRenderingTest and NativeMenuTransportTest exercise the actual
title factory, framework button layout, graphics and title conversions without SSH
or a phone. They cover 36 production icon cases across system mode, all three app
settings and both owner themes, same-span recoloring after a system switch, wheel
geometry and the caret removal. Reports and PNGs are written to
app/build/reports/native-menu/<test-task>/. These AOSP host checks do not certify
Honor/MagicOS rendering on a physical device.

Termux license notices are retained in `android/licenses/licenses/` and included
in APK assets. Native licenses are collected from the actual prepared sources.
Keep upstream notices and attribution when refreshing patches.
