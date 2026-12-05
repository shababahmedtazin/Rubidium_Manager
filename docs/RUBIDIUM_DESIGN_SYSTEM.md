# Rubidium Design System ("Ink & Signal")

> **Source of truth:** Extracted directly from `app/src/main/java/com/shabab/rubidium/ui/design/` and `app/src/main/java/com/shabab/rubidium/ui/` (plus `app/src/main/res/`). Every hex color, dimension, duration, easing curve, and formula below matches the live Kotlin/AGSL implementation.

---

## Table of Contents
1. [Theme Packs & Color Tokens](#1-theme-packs--color-tokens)
2. [Typography](#2-typography)
3. [Shapes, Spacing & Dimensions](#3-shapes-spacing--dimensions)
4. [Top Bar (`Plate` & Scaffold Header)](#4-top-bar-plate--scaffold-header)
5. [Bottom Navigation Dock (`Dock`, `SearchOrb`, `FloatingDockBar`)](#5-bottom-navigation-dock-dock-searchorb-floatingdockbar)
6. [Components](#6-components)
7. [Motion & Transitions](#7-motion--transitions)
8. [Visual Effects & Living Ambient System](#8-visual-effects--living-ambient-system)
9. [Layout Principles: "Minimal with a Pinch of Maximal"](#9-layout-principles-minimal-with-a-pinch-of-maximal)
10. [Translation Notes for an XML / Views App](#10-translation-notes-for-an-xml--views-app)
11. [Avoid List](#11-avoid-list)

---

## 1. Theme Packs & Color Tokens

### 1.1 Architecture & Token Computation Rules
Rubidium defines 11 `ThemePack` entries in `RubidiumPalettes.kt` (`ThemePackIds.ALL`):
- **6 Standard Packs** (`ThemePackIds.STANDARD`): `paper`, `graphite`, `cloud`, `moss`, `sand`, `dynamic`.
- **5 Special Packs** (`ThemePackIds.SPECIALS`): `hive` (legacy alias `"honeycomb"`), `atomic_rubidium`, `rubidium_flame`, `contrast` (legacy alias `"voltage"`, referred to as Voltage in modifier comments), `mellow`.

When a `ThemePack` resolves into `RubidiumColorTokens` via `ThemePack.toColorTokens(...)` (`RubidiumPalettes.kt`), several tokens are **computed** from the pack variant's base values:

- **`surfaceTonal`** (standard packs via `buildStandardVariant`):
  - Dark: `lerp(surface, ink, 0.08f)`
  - Light: `lerp(paper, ink, 0.09f)`
  - Special packs specify `surfaceTonal` explicitly.
- **`well`** (recessed track / input / skeleton fill):
  - High contrast (`isHighContrast = true`): `#000000` (dark) or `#DAD5C5` (light).
  - Standard/Special dark: `lerp(paper, #080706, 0.42f)`.
  - Standard/Special light: `lerp(paper, ink, 0.08f)`.
- **`muted`** (secondary text):
  - Starts with `ink` at preferred alpha: `0.88f` (high contrast), `0.76f` (Flame), `0.72f` (Hive), `0.64f` (Atomic Rubidium), `0.60f` (all others).
  - Loops `alpha += 0.04f` (capped at `1.0f`) until `wcagContrastRatio(ink.copy(alpha), surface) >= minRatio` **and** `wcagContrastRatio(ink.copy(alpha), paper) >= minRatio`, where `minRatio` is `7.0f` for `ContrastPack` and `4.5f` for all others.
- **`onInk` / `onSignal`**:
  - Uses `onInkOverride` / `onSignalOverride` if defined; otherwise `pickBestContrastColor(container, darkInk, lightInk, minRatio)`, where `lightInk = if (isDark) ink else surface` and `darkInk = if (isDark) paper else ink` (falling back to `#08080A` or `#FAF9F6` if neither meets `minRatio`).
- **`signalText`** (accent color safe for body/paper text):
  - Uses `signalTextOverride` if defined; otherwise `ensureTextSafeSignal(signal, paper, surface, ink, minRatio)` — returns `signal` if it meets `minRatio` against both `paper` and `surface`, else interpolates `lerp(signal, ink, step * 0.05f)` for `step = 1..20` until both pass, falling back to `ink`.
- **`onPlate` / `plateMuted` / `onDock` / `onDockMuted` / `onDockSelected`**:
  - In standard packs (`buildStandardVariant`), computed via `pickBestContrastColor(..., darkInk, lightInk)` and `mutedForeground(..., preferredAlpha = 0.65f, minRatio = 4.5f)` (stepped by `+0.04f` if contrast `< 4.5`). Special packs specify explicit hex values or custom backgrounds (`#BFC5CD` light / `#424852` dark for Atomic Rubidium metal gradients).
- **`statusBarIconsDark`**: `onPlate.luminance() < 0.24f` (true when header plate text is dark, meaning light background -> dark system status bar icons).
- **`screenBackdrop`**: `Color.Transparent` (`#00000000`) when `ambient !is AmbientSpec.None` (so `AmbientHost` shows through), otherwise `paper`.
- **`PlateStyle` overrides** (applied at runtime in `toColorTokens` based on user preference `PlateStyle`):
  - `PACK_DEFAULT`: uses the variant's `plate`, `onPlate`, `plateMuted`, `statusBarIconsDark`.
  - `TONAL`: sets `plate = surfaceTonal`, recomputes `onPlate` via `pickBestContrastColor`, `plateMuted` (`0.88f` high-contrast / `0.68f` standard), and `statusBarIconsDark`.
  - `ACCENT`: sets `plate = signal`, `onPlate = onSignal`, recomputes `plateMuted` (`0.88f` / `0.68f`), and `statusBarIconsDark = onSignal.luminance() < 0.24f`.

#### Shared Category Hue Constants (`RubidiumPalettes.kt`)
Used by all standard packs, `DynamicPack`, and `AtomicRubidiumPack`:
- `FixedCleanHue`: `#C6F432`
- `FixedFilesHue`: `#FFC93C`
- `FixedAppsHue`: `#2E5CEE`
- `FixedHardwareHue`: `#FF6A3D`

---

### 1.2 Standard Packs (`ThemePackIds.STANDARD`)

#### 1. Paper (`id = "paper"`, default polarity: `LIGHT`)
| Token | Light Hex | Dark Hex | Source / Formula |
| :--- | :--- | :--- | :--- |
| `paper` | `#F2EFE7` | `#141311` | Explicit |
| `surface` | `#FBF9F4` | `#1E1C19` | Explicit |
| `surfaceTonal` | `#DEDBD4` | `#2F2D29` | L: `lerp(paper, ink, 0.09f)` / D: `lerp(surface, ink, 0.08f)` |
| `well` | `#E0DDD6` | `#0F0E0C` | L: `lerp(paper, ink, 0.08f)` / D: `lerp(paper, #080706, 0.42f)` |
| `ink` | `#141311` | `#F2EFE7` | Explicit |
| `onInk` | `#FBF9F4` | `#141311` | `pickBestContrastColor` |
| `muted` | `#99141311` (`#141311` @ 0.60) | `#99F2EFE7` (`#F2EFE7` @ 0.60) | `ink` @ stepped alpha (`>= 4.5:1`) |
| `signal` | `#FF4A1C` | `#FF5B2E` | Explicit |
| `onSignal` | `#141311` | `#141311` | `pickBestContrastColor` |
| `signalText` | `#C43C19` | `#FF5B2E` | L: `lerp(signal, ink, 0.25f)` / D: `signal` (`>= 4.5:1`) |
| `controlOutline` | `null` | `null` | None |
| `plate` | `#141311` | `#282521` | Explicit |
| `onPlate` | `#FBF9F4` | `#F2EFE7` | `pickBestContrastColor` |
| `plateMuted` | `#A6FBF9F4` (`#FBF9F4` @ 0.65) | `#A6F2EFE7` (`#F2EFE7` @ 0.65) | `mutedForeground(0.65f)` |
| `dock` | `#141311` | `#282521` | Defaults to `plate` |
| `onDock` | `#FBF9F4` | `#F2EFE7` | `pickBestContrastColor` |
| `onDockMuted` | `#A6FBF9F4` (`#FBF9F4` @ 0.65) | `#A6F2EFE7` (`#F2EFE7` @ 0.65) | `mutedForeground(0.65f)` |
| `dockSelected` | `#FF4A1C` | `#FF5B2E` | Defaults to `signal` |
| `onDockSelected` | `#141311` | `#141311` | `pickBestContrastColor` |
| `cleanHue` | `#C6F432` | `#C6F432` | `FixedCleanHue` |
| `filesHue` | `#FFC93C` | `#FFC93C` | `FixedFilesHue` |
| `appsHue` | `#2E5CEE` | `#2E5CEE` | `FixedAppsHue` |
| `hardwareHue` | `#FF6A3D` | `#FF6A3D` | `FixedHardwareHue` |
| `warn` | `#B45309` | `#FFC93C` | Standard semantic |
| `danger` | `#C92A1D` | `#FF6A3D` | Standard semantic |
| `statusBarIconsDark` | `false` | `false` | `onPlate.luminance() < 0.24f` |

#### 2. Graphite (`id = "graphite"`, default polarity: `DARK`)
| Token | Light Hex | Dark Hex | Source / Formula |
| :--- | :--- | :--- | :--- |
| `paper` | `#EDEBE6` | `#100F0E` | Explicit |
| `surface` | `#F9F7F3` | `#1A1917` | Explicit |
| `surfaceTonal` | `#DAD8D3` | `#2B2A28` | L: `lerp(paper, ink, 0.09f)` / D: `lerp(surface, ink, 0.08f)` |
| `well` | `#DCDAD5` | `#0D0C0B` | L: `lerp(paper, ink, 0.08f)` / D: `lerp(paper, #080706, 0.42f)` |
| `ink` | `#171614` | `#F1EEE6` | Explicit |
| `onInk` | `#F9F7F3` | `#100F0E` | `pickBestContrastColor` |
| `muted` | `#A3171614` (`#171614` @ 0.64) | `#99F1EEE6` (`#F1EEE6` @ 0.60) | L stepped `0.60 -> 0.64` / D `0.60` |
| `signal` | `#FF5B2E` | `#FF5B2E` | Explicit |
| `onSignal` | `#171614` | `#100F0E` | `pickBestContrastColor` |
| `signalText` | `#AE4325` | `#FF5B2E` | L: `lerp(signal, ink, 0.35f)` / D: `signal` |
| `controlOutline` | `null` | `null` | None |
| `plate` | `#171614` | `#262421` | Explicit |
| `onPlate` | `#F9F7F3` | `#F1EEE6` | `pickBestContrastColor` |
| `plateMuted` | `#A6F9F7F3` (`#F9F7F3` @ 0.65) | `#A6F1EEE6` (`#F1EEE6` @ 0.65) | `mutedForeground(0.65f)` |
| `dock` | `#171614` | `#262421` | Defaults to `plate` |
| `onDock` | `#F9F7F3` | `#F1EEE6` | `pickBestContrastColor` |
| `onDockMuted` | `#A6F9F7F3` (`#F9F7F3` @ 0.65) | `#A6F1EEE6` (`#F1EEE6` @ 0.65) | `mutedForeground(0.65f)` |
| `dockSelected` | `#FF5B2E` | `#FF5B2E` | Defaults to `signal` |
| `onDockSelected` | `#171614` | `#100F0E` | `pickBestContrastColor` |
| `cleanHue` | `#C6F432` | `#C6F432` | `FixedCleanHue` |
| `filesHue` | `#FFC93C` | `#FFC93C` | `FixedFilesHue` |
| `appsHue` | `#2E5CEE` | `#2E5CEE` | `FixedAppsHue` |
| `hardwareHue` | `#FF6A3D` | `#FF6A3D` | `FixedHardwareHue` |
| `warn` | `#B45309` | `#FFC93C` | Standard semantic |
| `danger` | `#C92A1D` | `#FF6A3D` | Standard semantic |
| `statusBarIconsDark` | `false` | `false` | `onPlate.luminance() < 0.24f` |

#### 3. Cloud (`id = "cloud"`, default polarity: `LIGHT`)
| Token | Light Hex | Dark Hex | Source / Formula |
| :--- | :--- | :--- | :--- |
| `paper` | `#ECEFF4` | `#0E1320` | Explicit |
| `surface` | `#F8FAFD` | `#161D2E` | Explicit |
| `surfaceTonal` | `#D8DBE1` | `#272E3E` | L: `lerp(paper, ink, 0.09f)` / D: `lerp(surface, ink, 0.08f)` |
| `well` | `#DADDE3` | `#0B0E15` | L: `lerp(paper, ink, 0.08f)` / D: `lerp(paper, #080706, 0.42f)` |
| `ink` | `#0E1320` | `#ECEFF4` | Explicit |
| `onInk` | `#F8FAFD` | `#0E1320` | `pickBestContrastColor` |
| `muted` | `#990E1320` (`#0E1320` @ 0.60) | `#99ECEFF4` (`#ECEFF4` @ 0.60) | `0.60` alpha |
| `signal` | `#FF3D6E` | `#FF4F7C` | Explicit |
| `onSignal` | `#0E1320` | `#0E1320` | `pickBestContrastColor` |
| `signalText` | `#C3335A` | `#FF4F7C` | L: `lerp(signal, ink, 0.25f)` / D: `signal` |
| `controlOutline` | `null` | `null` | None |
| `plate` | `#0E1320` | `#212B40` | Explicit |
| `onPlate` | `#F8FAFD` | `#ECEFF4` | `pickBestContrastColor` |
| `plateMuted` | `#A6F8FAFD` (`#F8FAFD` @ 0.65) | `#A6ECEFF4` (`#ECEFF4` @ 0.65) | `mutedForeground(0.65f)` |
| `dock` | `#0E1320` | `#212B40` | Defaults to `plate` |
| `onDock` | `#F8FAFD` | `#ECEFF4` | `pickBestContrastColor` |
| `onDockMuted` | `#A6F8FAFD` (`#F8FAFD` @ 0.65) | `#A6ECEFF4` (`#ECEFF4` @ 0.65) | `mutedForeground(0.65f)` |
| `dockSelected` | `#FF3D6E` | `#FF4F7C` | Defaults to `signal` |
| `onDockSelected` | `#0E1320` | `#0E1320` | `pickBestContrastColor` |
| `cleanHue` | `#C6F432` | `#C6F432` | `FixedCleanHue` |
| `filesHue` | `#FFC93C` | `#FFC93C` | `FixedFilesHue` |
| `appsHue` | `#2E5CEE` | `#2E5CEE` | `FixedAppsHue` |
| `hardwareHue` | `#FF6A3D` | `#FF6A3D` | `FixedHardwareHue` |
| `warn` | `#B45309` | `#FFC93C` | Standard semantic |
| `danger` | `#C92A1D` | `#FF6A3D` | Standard semantic |
| `statusBarIconsDark` | `false` | `false` | `onPlate.luminance() < 0.24f` |

#### 4. Moss (`id = "moss"`, default polarity: `DARK`)
| Token | Light Hex | Dark Hex | Source / Formula |
| :--- | :--- | :--- | :--- |
| `paper` | `#E9F0E6` | `#0D1210` | Explicit |
| `surface` | `#F5F9F3` | `#151C18` | Explicit |
| `surfaceTonal` | `#D6DDD3` | `#262D28` | L: `lerp(paper, ink, 0.09f)` / D: `lerp(surface, ink, 0.08f)` |
| `well` | `#D8DFD5` | `#0B0D0C` | L: `lerp(paper, ink, 0.08f)` / D: `lerp(paper, #080706, 0.42f)` |
| `ink` | `#111A14` | `#E9F0E6` | Explicit |
| `onInk` | `#F5F9F3` | `#0D1210` | `pickBestContrastColor` |
| `muted` | `#A3111A14` (`#111A14` @ 0.64) | `#99E9F0E6` (`#E9F0E6` @ 0.60) | L stepped `0.60 -> 0.64` / D `0.60` |
| `signal` | `#0D7A56` | `#C6F432` | Explicit |
| `onSignal` | `#F5F9F3` | `#0D1210` | `pickBestContrastColor` |
| `signalText` | `#0D7A56` | `#C6F432` | Passes `>= 4.5:1` directly |
| `controlOutline` | `null` | `null` | None |
| `plate` | `#111A14` | `#1E2822` | Explicit |
| `onPlate` | `#F5F9F3` | `#E9F0E6` | `pickBestContrastColor` |
| `plateMuted` | `#A6F5F9F3` (`#F5F9F3` @ 0.65) | `#A6E9F0E6` (`#E9F0E6` @ 0.65) | `mutedForeground(0.65f)` |
| `dock` | `#111A14` | `#1E2822` | Defaults to `plate` |
| `onDock` | `#F5F9F3` | `#E9F0E6` | `pickBestContrastColor` |
| `onDockMuted` | `#A6F5F9F3` (`#F5F9F3` @ 0.65) | `#A6E9F0E6` (`#E9F0E6` @ 0.65) | `mutedForeground(0.65f)` |
| `dockSelected` | `#0D7A56` | `#C6F432` | Defaults to `signal` |
| `onDockSelected` | `#F5F9F3` | `#0D1210` | `pickBestContrastColor` |
| `cleanHue` | `#C6F432` | `#C6F432` | `FixedCleanHue` |
| `filesHue` | `#FFC93C` | `#FFC93C` | `FixedFilesHue` |
| `appsHue` | `#2E5CEE` | `#2E5CEE` | `FixedAppsHue` |
| `hardwareHue` | `#FF6A3D` | `#FF6A3D` | `FixedHardwareHue` |
| `warn` | `#B45309` | `#FFC93C` | Standard semantic |
| `danger` | `#C92A1D` | `#FF6A3D` | Standard semantic |
| `statusBarIconsDark` | `false` | `false` | `onPlate.luminance() < 0.24f` |

#### 5. Sand (`id = "sand"`, default polarity: `LIGHT`)
| Token | Light Hex | Dark Hex | Source / Formula |
| :--- | :--- | :--- | :--- |
| `paper` | `#EFE6D8` | `#18130D` | Explicit |
| `surface` | `#F9F3E9` | `#231C14` | Explicit |
| `surfaceTonal` | `#DDD4C6` | `#332C24` | L: `lerp(paper, ink, 0.09f)` / D: `lerp(surface, ink, 0.08f)` |
| `well` | `#DFD6C8` | `#110E0A` | L: `lerp(paper, ink, 0.08f)` / D: `lerp(paper, #080706, 0.42f)` |
| `ink` | `#231A10` | `#EFE6D8` | Explicit |
| `onInk` | `#F9F3E9` | `#18130D` | `pickBestContrastColor` |
| `muted` | `#A3231A10` (`#231A10` @ 0.64) | `#99EFE6D8` (`#EFE6D8` @ 0.60) | L stepped `0.60 -> 0.64` / D `0.60` |
| `signal` | `#0E7C66` | `#22B89A` | Explicit |
| `onSignal` | `#F9F3E9` | `#18130D` | `pickBestContrastColor` |
| `signalText` | `#10725D` | `#22B89A` | L: `lerp(signal, ink, 0.10f)` / D: `signal` |
| `controlOutline` | `null` | `null` | None |
| `plate` | `#231A10` | `#2E251B` | Explicit |
| `onPlate` | `#F9F3E9` | `#EFE6D8` | `pickBestContrastColor` |
| `plateMuted` | `#A6F9F3E9` (`#F9F3E9` @ 0.65) | `#A6EFE6D8` (`#EFE6D8` @ 0.65) | `mutedForeground(0.65f)` |
| `dock` | `#231A10` | `#2E251B` | Defaults to `plate` |
| `onDock` | `#F9F3E9` | `#EFE6D8` | `pickBestContrastColor` |
| `onDockMuted` | `#A6F9F3E9` (`#F9F3E9` @ 0.65) | `#A6EFE6D8` (`#EFE6D8` @ 0.65) | `mutedForeground(0.65f)` |
| `dockSelected` | `#0E7C66` | `#22B89A` | Defaults to `signal` |
| `onDockSelected` | `#F9F3E9` | `#18130D` | `pickBestContrastColor` |
| `cleanHue` | `#C6F432` | `#C6F432` | `FixedCleanHue` |
| `filesHue` | `#FFC93C` | `#FFC93C` | `FixedFilesHue` |
| `appsHue` | `#2E5CEE` | `#2E5CEE` | `FixedAppsHue` |
| `hardwareHue` | `#FF6A3D` | `#FF6A3D` | `FixedHardwareHue` |
| `warn` | `#B45309` | `#FFC93C` | Standard semantic |
| `danger` | `#C92A1D` | `#FF6A3D` | Standard semantic |
| `statusBarIconsDark` | `false` | `false` | `onPlate.luminance() < 0.24f` |

#### 6. Dynamic (`id = "dynamic"`, default polarity: `FOLLOW_SYSTEM`)
Built dynamically by `buildDynamicPack(context)` in `RubidiumPalettes.kt`:
- **API < 31 fallback**: uses `PaperPack.light` and `GraphitePack.dark` (exact hexes above).
- **API 31+ (`dynamicLightColorScheme` / `dynamicDarkColorScheme`)**:
  - `paper = scheme.background`
  - `surface = scheme.surfaceContainerLow`
  - `surfaceTonal = scheme.surfaceContainerHigh`
  - `ink = scheme.onBackground`
  - `plate = scheme.primaryContainer` (or `lerp(rawPlate, #FAF9F6/#08080A, 0.22f)` if best contrast `< 4.5`)
  - `signal = scheme.primary` (or `lerp(rawSignal, #FAF9F6/#08080A, 0.22f)` if best contrast `< 4.5`)
  - `dock = scheme.surfaceContainerHigh`, `dockSelected = signal`
  - `onPlate`, `onSignal`, `onDock` = highest-contrast candidate from `[scheme.on*, ink, paper, surface, #08080A, #FAF9F6]`; `plateMuted` / `onDockMuted` start at `0.68f` alpha; `onDockSelected = onSignal`.
  - `cleanHue`, `filesHue`, `appsHue`, `hardwareHue` remain `FixedCleanHue` / `FixedFilesHue` / `FixedAppsHue` / `FixedHardwareHue`; `warn` and `danger` match `buildStandardVariant`.

---

### 1.3 Special Packs (`ThemePackIds.SPECIALS`)

#### 7. Hive (`id = "hive"`, legacy `"honeycomb"`, default polarity: `DARK`, **dark-only**: `light = null`)
| Token | Dark Hex | Light Hex | Source / Formula |
| :--- | :--- | :--- | :--- |
| `paper` | `#140C03` | *N/A (`light = null`)* | Explicit |
| `surface` | `#1F1408` | *N/A* | Explicit |
| `surfaceTonal` | `#2B1B07` | *N/A* | Explicit |
| `well` | `#0F0A04` | *N/A* | `lerp(paper, #080706, 0.42f)` |
| `ink` | `#FFF1D6` | *N/A* | Explicit |
| `onInk` | `#2A1700` | *N/A* | `onInkOverride` |
| `muted` | `#B8FFF1D6` (`#FFF1D6` @ 0.72) | *N/A* | `0.72` alpha (`AmbientSpec.Hive`) |
| `signal` | `#FFB000` | *N/A* | Explicit |
| `onSignal` | `#2A1700` | *N/A* | `onSignalOverride` |
| `signalText` | `#FFB000` | *N/A* | Passes `>= 4.5:1` directly |
| `controlOutline` | `null` | *N/A* | None |
| `plate` | `#2B1B07` | *N/A* | Explicit |
| `onPlate` | `#FFE9B8` | *N/A* | Explicit |
| `plateMuted` | `#A6FFE9B8` (`#FFE9B8` @ 0.65) | *N/A* | `mutedForeground(0.65f)` |
| `dock` | `#2B1B07` | *N/A* | Explicit |
| `onDock` | `#FFF1D6` | *N/A* | Explicit |
| `onDockMuted` | `#A6FFF1D6` (`#FFF1D6` @ 0.65) | *N/A* | `mutedForeground(0.65f)` |
| `dockSelected` | `#FFB000` | *N/A* | Explicit |
| `onDockSelected` | `#2A1700` | *N/A* | Explicit |
| `cleanHue` | `#C9F02F` | *N/A* | `lerp(FixedCleanHue, #FFB000, 0.06f)` |
| `filesHue` | `#FFC838` | *N/A* | `lerp(FixedFilesHue, #FFB000, 0.06f)` |
| `appsHue` | `#3B61E0` | *N/A* | `lerp(FixedAppsHue, #FFB000, 0.06f)` |
| `hardwareHue` | `#FF6E39` | *N/A* | `lerp(FixedHardwareHue, #FFB000, 0.06f)` |
| `warn` | `#FFB000` | *N/A* | Explicit |
| `danger` | `#FF6E39` | *N/A* | `lerp(FixedHardwareHue, #FFB000, 0.06f)` |
| `statusBarIconsDark` | `false` | *N/A* | Explicit |

*Hive Ambient Spec (`AmbientSpec.Hive`)*: `baseColor = #140C03`, `combLineColor = #FFB000`, `glowColor = #FFB000`, `baseLineAlpha = 0.07f`, `originGlowAlpha = 0.08f`.
*Hive Effects (`ThemeEffects`)*: `ambientKind = HIVE`, `glow = 1f`, `hexShapes = true`, `pressStyle = SPRING`, `hasCombRim = true`.

#### 8. Atomic Rubidium (`id = "atomic_rubidium"`, default polarity: `FOLLOW_SYSTEM`)
| Token | Light Hex | Dark Hex | Source / Formula |
| :--- | :--- | :--- | :--- |
| `paper` | `#E7EAEE` | `#0E1116` | Explicit |
| `surface` | `#F4F6F9` | `#171C23` | Explicit |
| `surfaceTonal` | `#DDE1E6` | `#21252C` | Explicit |
| `well` | `#D6D9DE` | `#0B0D0F` | L: `lerp(paper, ink, 0.08f)` / D: `lerp(paper, #080706, 0.42f)` |
| `ink` | `#151922` | `#EDF1F7` | Explicit |
| `onInk` | `#F4F6F9` | `#0E1116` | `pickBestContrastColor` |
| `muted` | `#A3151922` (`#151922` @ 0.64) | `#A3EDF1F7` (`#EDF1F7` @ 0.64) | `0.64` alpha (`AmbientSpec.AtomicRubidium`) |
| `signal` | `#D93025` | `#FF5238` | Explicit |
| `onSignal` | `#FAF9F6` | `#140D0B` | L: fallback `#FAF9F6` / D: `onSignalOverride` |
| `signalText` | `#C52E25` | `#FF5238` | L: `lerp(signal, ink, 0.10f)` / D: `signal` |
| `controlOutline` | `null` | `null` | None |
| `plate` | `#DDE1E6` | `#21252C` | Explicit |
| `onPlate` | `#151922` | `#EDF1F7` | Explicit |
| `plateMuted` | `#B8151922` (`#151922` @ 0.72) | `#B8EDF1F7` (`#EDF1F7` @ 0.72) | `mutedForeground(..., 0.72f)` vs `#BFC5CD` (L) / `#424852` (D) |
| `dock` | `#DDE1E6` | `#21252C` | Explicit |
| `onDock` | `#151922` | `#EDF1F7` | Explicit |
| `onDockMuted` | `#AD151922` (`#151922` @ 0.68) | `#ADEDF1F7` (`#EDF1F7` @ 0.68) | `mutedForeground(..., 0.68f)` vs `#BFC5CD` (L) / `#424852` (D) |
| `dockSelected` | `#BFC5CD` | `#14171B` | Explicit |
| `onDockSelected` | `#151922` | `#EDF1F7` | Explicit |
| `cleanHue` | `#C6F432` | `#C6F432` | `FixedCleanHue` |
| `filesHue` | `#FFC93C` | `#FFC93C` | `FixedFilesHue` |
| `appsHue` | `#2E5CEE` | `#2E5CEE` | `FixedAppsHue` |
| `hardwareHue` | `#FF6A3D` | `#FF6A3D` | `FixedHardwareHue` |
| `warn` | `#9C4D00` | `#FFC93C` | Explicit |
| `danger` | `#B32018` | `#FF6A3D` | Explicit |
| `statusBarIconsDark` | `true` | `false` | Explicit |

*Atomic Rubidium Ambient Spec (`AmbientSpec.AtomicRubidium`)*:
- Light: `baseColor = #E7EAEE`, `surfaceTonalColor = #DDE1E6`, `sheenColor = #F7F8FA`, `grainColor = #8E96A2`, `bevelHighlight = #FFFFFF`, `bevelShadow = #8E96A2`.
- Dark: `baseColor = #0E1116`, `surfaceTonalColor = #1B212A`, `sheenColor = #4B525D`, `grainColor = #8E96A2`, `bevelHighlight = #FFFFFF`, `bevelShadow = #8E96A2`.
*Atomic Rubidium Effects (`ThemeEffects`)*: `ambientKind = ATOMIC_RUBIDIUM`, `glow = 0f`, `hexShapes = false`, `pressStyle = SPRING`, `hasBevelHairlines = true`, `hasMetalGradient = true`.

#### 9. Rubidium Flame (`id = "rubidium_flame"`, default polarity: `DARK`)
| Token | Light Hex | Dark Hex | Source / Formula |
| :--- | :--- | :--- | :--- |
| `paper` | `#FDF2F5` | `#120B09` | Explicit |
| `surface` | `#FFFAFB` | `#1D110D` | Explicit |
| `surfaceTonal` | `#F5DDE5` | `#2A1812` | Explicit |
| `well` | `#EBE0E3` | `#0E0908` | L: `lerp(paper, ink, 0.08f)` / D: `lerp(paper, #080706, 0.42f)` |
| `ink` | `#1D0D14` | `#FFEFE5` | Explicit |
| `onInk` | `#FFFAFB` | `#120B09` | `pickBestContrastColor` |
| `muted` | `#C21D0D14` (`#1D0D14` @ 0.76) | `#C2FFEFE5` (`#FFEFE5` @ 0.76) | `0.76` alpha (`AmbientSpec.RubidiumFlame`) |
| `signal` | `#C0124F` | `#FF4D87` | Explicit |
| `onSignal` | `#FFFAFB` | `#120B09` | `onSignalOverride` |
| `signalText` | `#C0124F` | `#FF4D87` | Passes `>= 4.5:1` directly |
| `controlOutline` | `null` | `null` | None |
| `plate` | `#2A0C18` | `#2A1812` | Explicit |
| `onPlate` | `#FFEFF4` | `#FFE7D8` | Explicit |
| `plateMuted` | `#B8FFEFF4` (`#FFEFF4` @ 0.72) | `#B8FFE7D8` (`#FFE7D8` @ 0.72) | `mutedForeground(..., 0.72f)` |
| `dock` | `#2A0C18` | `#2A1812` | Explicit |
| `onDock` | `#FFEFF4` | `#FFEFE5` | Explicit |
| `onDockMuted` | `#ADFFEFF4` (`#FFEFF4` @ 0.68) | `#ADFFEFE5` (`#FFEFE5` @ 0.68) | `mutedForeground(..., 0.68f)` |
| `dockSelected` | `#C0124F` | `#FF4D87` | Explicit |
| `onDockSelected` | `#FFFAFB` | `#120B09` | Explicit |
| `cleanHue` | `#C6F432` | `#CBE933` | L: `FixedCleanHue` / D: `lerp(FixedCleanHue, #FF6A3D, 0.08f)` |
| `filesHue` | `#FFC93C` | `#FFC13C` | L: `FixedFilesHue` / D: `lerp(FixedFilesHue, #FF6A3D, 0.08f)` |
| `appsHue` | `#2E5CEE` | `#2E5CEE` | `FixedAppsHue` |
| `hardwareHue` | `#E0527F` | `#FF4D87` | Explicit |
| `warn` | `#9C4D00` | `#FFB347` | Explicit |
| `danger` | `#C0124F` | `#B3123F` | Explicit |
| `statusBarIconsDark` | `false` | `false` | Explicit |

*Rubidium Flame Ambient Spec (`AmbientSpec.RubidiumFlame`)*:
- Light: `baseColor = #FDF2F5`, `heatBedColor = #5A0A26`, `flameDeep = #E8A0B5`, `flameMid = #E0527F`, `flameViolet = #B04BD9`, `flamePeak = #F6C2E8`, `emberColor = #C0124F`, `alphaCap = 0.20f`.
- Dark: `baseColor = #120B09`, `heatBedColor = #5A0A26`, `flameDeep = #B3123F`, `flameMid = #FF4D87`, `flameViolet = #D96BF0`, `flamePeak = #F6D6FF`, `emberColor = #FF4D87`, `alphaCap = 0.34f`.
*Rubidium Flame Effects (`ThemeEffects`)*: `ambientKind = RUBIDIUM_FLAME`, `glow = 0.75f`, `hexShapes = false`, `pressStyle = SPRING`, `hasFlameRim = true`.

#### 10. Contrast / Voltage (`id = "contrast"`, alias `"voltage"`, default polarity: `DARK`, `isHighContrast = true`, 7:1 WCAG AAA)
| Token | Light Hex | Dark Hex | Source / Formula |
| :--- | :--- | :--- | :--- |
| `paper` | `#F6F4EC` | `#09090B` | Explicit |
| `surface` | `#FDFCF8` | `#16161A` | Explicit |
| `surfaceTonal` | `#E6E2D5` | `#222228` | Explicit |
| `well` | `#DAD5C5` | `#000000` | `isHighContrast` well branch |
| `ink` | `#09090B` | `#FAFAF5` | Explicit |
| `onInk` | `#FAFAF5` | `#09090B` | `onInkOverride` |
| `muted` | `#E009090B` (`#09090B` @ 0.88) | `#E0FAFAF5` (`#FAFAF5` @ 0.88) | `0.88` alpha (`>= 7.0:1`) |
| `signal` | `#9E1C00` | `#FFE600` | Explicit |
| `onSignal` | `#FAFAF5` | `#09090B` | `onSignalOverride` |
| `signalText` | `#9E1C00` | `#FFE600` | Passes `>= 7.0:1` directly |
| `controlOutline` | `#09090B` | `#FAFAF5` | Explicit (`2.dp` outline active) |
| `plate` | `#09090B` | `#FFE600` | Explicit |
| `onPlate` | `#FFE600` | `#09090B` | Explicit |
| `plateMuted` | `#EBFAFAF5` (`#FAFAF5` @ 0.92) | `#EB09090B` (`#09090B` @ 0.92) | Explicit |
| `dock` | `#09090B` | `#FAFAF5` | Explicit |
| `onDock` | `#FAFAF5` | `#09090B` | Explicit |
| `onDockMuted` | `#E0FAFAF5` (`#FAFAF5` @ 0.88) | `#09090B` | Explicit |
| `dockSelected` | `#FFE600` | `#09090B` | Explicit |
| `onDockSelected` | `#09090B` | `#FFE600` | Explicit |
| `cleanHue` | `#00FF85` | `#00FF85` | `ContrastCleanHue` |
| `filesHue` | `#FFE600` | `#FFE600` | `ContrastFilesHue` |
| `appsHue` | `#7EC2FF` | `#7EC2FF` | `ContrastAppsHue` |
| `hardwareHue` | `#FF9654` | `#FF9654` | `ContrastHardwareHue` |
| `warn` | `#6B3E00` | `#FF88B8` | Explicit (`ContrastDarkWarn`) |
| `danger` | `#990024` | `#FF88B8` | Explicit (`ContrastDarkWarn`) |
| `statusBarIconsDark` | `false` | `true` | Explicit |

*Contrast/Voltage Effects (`ThemeEffects`)*: `ambientKind = NONE`, `glow = 0f`, `hexShapes = false`, `pressStyle = HARD_SHIFT` (`4.dp` hard-offset shadow/press shift, zero blur, `3.dp` signal focus ring).

#### 11. Mellow — Mild Material Theme (`id = "mellow"`, default polarity: `FOLLOW_SYSTEM`, `isTonalHues = true`)
| Token | Light Hex | Dark Hex | Source / Formula |
| :--- | :--- | :--- | :--- |
| `paper` | `#F2F5F3` | `#101614` | Explicit |
| `surface` | `#FAFCFB` | `#181F1D` | Explicit |
| `surfaceTonal` | `#E2EBE7` | `#26332F` | Explicit |
| `well` | `#E1E4E2` | `#0D100E` | L: `lerp(paper, ink, 0.08f)` / D: `lerp(paper, #080706, 0.42f)` |
| `ink` | `#1A2321` | `#E1EAE6` | Explicit |
| `onInk` | `#FAFCFB` | `#101614` | `pickBestContrastColor` |
| `muted` | `#A31A2321` (`#1A2321` @ 0.64) | `#99E1EAE6` (`#E1EAE6` @ 0.60) | L stepped `0.60 -> 0.64` / D `0.60` |
| `signal` | `#3F7F74` | `#7FC4B8` | Explicit |
| `onSignal` | `#FAFCFB` | `#101614` | `pickBestContrastColor` |
| `signalText` | `#3D7A70` | `#7FC4B8` | L: `lerp(signal, ink, 0.05f)` / D: `signal` |
| `controlOutline` | `null` | `null` | None |
| `plate` | `#D4E4DE` | `#26332F` | Explicit |
| `onPlate` | `#1A2321` | `#E1EAE6` | Explicit |
| `plateMuted` | `#B01A2321` (`#1A2321` @ 0.69) | `#A6E1EAE6` (`#E1EAE6` @ 0.65) | L stepped `0.65 -> 0.69` / D `0.65` |
| `dock` | `#E2EBE7` | `#26332F` | Explicit |
| `onDock` | `#1A2321` | `#E1EAE6` | Explicit |
| `onDockMuted` | `#A61A2321` (`#1A2321` @ 0.65) | `#A6E1EAE6` (`#E1EAE6` @ 0.65) | `mutedForeground(0.65f)` |
| `dockSelected` | `#3F7F74` | `#7FC4B8` | Explicit |
| `onDockSelected` | `#FAFCFB` | `#101614` | Explicit |
| `cleanHue` | `#D6E8B5` | `#3B4F24` | `MellowLightCleanHue` / `MellowDarkCleanHue` |
| `filesHue` | `#F3E6B0` | `#54481F` | `MellowLightFilesHue` / `MellowDarkFilesHue` |
| `appsHue` | `#C9DAF4` | `#284266` | `MellowLightAppsHue` / `MellowDarkAppsHue` |
| `hardwareHue` | `#F4CDBD` | `#5E3427` | `MellowLightHardwareHue` / `MellowDarkHardwareHue` |
| `warn` | `#966418` | `#E0B866` | Explicit |
| `danger` | `#B33B2E` | `#E58A7E` | Explicit |
| `statusBarIconsDark` | `true` | `false` | Explicit |

*Mellow Behavior*: `isTonalHues = true` causes `onHue(hue)` to use `ink`/`surface` (light) or `paper`/`ink` (dark) instead of pure `#141311`/`#F8FAFD`, keeping tonal category cards soft and calm.

---

### 1.4 Special Display Test & Material3 Bridge Tokens
- **`DisplayTestColorTokens`** (`ThemePack.kt`): `pureRed` (`#FFFF0000`), `pureGreen` (`#FF00FF00`), `pureBlue` (`#FF0000FF`), `pureWhite` (`#FFFFFFFF`), `pureBlack` (`#FF000000`), `smpteYellow` (`#FFFFFF00`), `smpteCyan` (`#FF00FFFF`), `smpteMagenta` (`#FFFF00FF`), `neutralGray50` (`#FF808080`).
- **Material 3 `ColorScheme` mapping** (`RubidiumTheme.kt`):
  `primary = signal`, `onPrimary = onSignal`, `primaryContainer = plate`, `onPrimaryContainer = onPlate`, `secondary = ink`, `onSecondary = onInk`, `tertiary = cleanHue`, `background = paper`, `onBackground = ink`, `surface = surface`, `onSurface = ink`, `surfaceVariant = surfaceTonal`, `onSurfaceVariant = muted`, `error = danger`.
- **Window / Splash XML** (`res/values/themes.xml`): `Theme.Rubidium` (parent `android:Theme.Material.NoActionBar`) sets `android:windowBackground = #FFF2EFE7` and `android:windowSplashScreenBackground = #FFF2EFE7` (Paper light background).

---

## 2. Typography

### 2.1 Font Families (`RubidiumTypography.kt`)
- **`BricolageGrotesqueFamily`**: `R.font.bricolage_grotesque` — `FontWeight.ExtraBold` (800). Used for display numerals, headlines, and titles.
- **`GeistFamily`**: `R.font.geist` — `FontWeight.Medium` (500). Used for body prose, micro labels, and dock labels.
- *(Note: `res/font/plus_jakarta_sans.ttf` exists in resources, and `com.example.ui.theme.Type.kt` exists as an unused starter template, but neither is referenced by `RubidiumTypography`.)*
- Every `RubidiumTypographyTokens` style sets `fontFeatureSettings = "tnum"` (tabular numerals) so live telemetry counters and digits never jitter horizontally.

### 2.2 Text Style Scale (`RubidiumTypographyTokens`)
| Token | Font Family | Weight | Size | Line Height | Letter Spacing | Features | M3 Mapping | Where Used |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `display` | `BricolageGrotesqueFamily` | `ExtraBold` (800) | `72.sp` | `76.sp` | `-2.0.sp` | `tnum` | `displayLarge` | `Numeral(DISPLAY_72)` hero metrics (`FilesScreen` used GB, `AppsScreen` count, `CleanPlateContent` bytes, `CleanCelebrationFullScreen` freed headline, `StatTile(heroValue=true)`, `DesignLabScreen`). |
| `title` | `BricolageGrotesqueFamily` | `ExtraBold` (800) | `32.sp` | `36.sp` | `-0.8.sp` | `tnum` | `headlineLarge`, `titleLarge` | Expanded `Plate` headline, `HeroTile` title, `StatTile` value, `GlanceTileBase` numeral (`TITLE_32`), `LiveStat` numeral, `Dialog` title, `EmptyState` title, `Numeral(DISPLAY_72)` unit label, `TestScaffoldTopBar` title. |
| `numeralCompact` | `BricolageGrotesqueFamily` | `ExtraBold` (800) | `22.sp` | `26.sp` | `-0.4.sp` | `tnum` | *(Custom)* | `VitalStatCard` (`NowVitalsRow`: Storage free, RAM free, Battery %, Temp) via `Numeral(VITAL_22)`. |
| `panelTitle` | `BricolageGrotesqueFamily` | `ExtraBold` (800) | `16.sp` | `22.sp` | `-0.2.sp` | `tnum` | `titleMedium`, `labelLarge` | Collapsed `Plate` title, `SectionHeader` title, `InkButton` text, `ListRow` title, `ToolTile` title, `DefinitionGrid` values, `ActionCapsule` / `SelectionActionCapsule` title, `SpecGroup` header, `ExpandRow` title, `RubidiumCoinTile` `"Rb"`. |
| `body` | `GeistFamily` | `Medium` (500) | `16.sp` | `22.sp` | `0.sp` (default) | `tnum` | `bodyLarge`, `bodyMedium` | `Dialog` message, `Toast` message, `HeroTile` status, `SpecRow` / `AboutSpecRow` / `AboutImeiRow` values, `RubidiumSearchBar` & `BasicTextField` input/placeholder, `EmptyState` guidance, `DropdownMenuItem`, `InfoSheet` body. |
| `label` | `GeistFamily` | `Medium` (500) | `12.sp` | `16.sp` | `0.sp` (default) | `tnum` | `labelMedium`, `labelSmall` | `Plate` overline, `ListRow` subtitle, `ToolTile` status & badge, `StatTile` label, `Chip` & `Segmented` labels, `SectionHeader` action label, `SpecRow` & `DefinitionGrid` labels, `MorphLoader` label, `RubidiumCoinTile` `"37"`, `BarChart` axis labels. |

**Local Inline Overrides:**
- `Dock` tab labels (`InkDock.kt`): `typography.label.copy(fontSize = 12.sp, lineHeight = 14.sp)`.
- `DeviceArt` procedural illustration (`DeviceArt.kt`): front clock uses `typography.panelTitle.copy(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)`; back monogram uses `typography.label.copy(fontWeight = FontWeight.Bold)`.
- `MonogramShapeTile` (`InkContainers.kt`): `typography.body` with `fontWeight = FontWeight.ExtraBold`.

---

## 3. Shapes, Spacing & Dimensions

### 3.1 Corner Radii (`RubidiumRadiiTokens`)
All scaled radii multiply by `radiusScale` (user setting `0.8f..1.2f`, default `1.0f`), except `dock` and `pill` which stay fixed at `999.dp`:

| Token | Formula (`scale = 1.0f`) | Component Usage |
| :--- | :--- | :--- |
| `panel` | `(28f * scale).dp` (`28.dp`) | `Panel`, `HeroTile`, `ToolTile`, `StatTile`, `ListRow`, `Dialog`, `AppSwipeableRow`, `PaletteSwatchPanel`, `SpecialPackPreviewCard`, `ActionCapsule` (Apps selection). |
| `plateBottom` | `(40f * scale).dp` (`40.dp`) | `Plate` bottom-left and bottom-right corners (`topStart = 0.dp`, `topEnd = 0.dp`). |
| `thumbnail` | `(20f * scale).dp` (`20.dp`) | Media/file preview thumbnails. |
| `chip` | `(12f * scale).dp` (`12.dp`) | `Chip`, `Segmented` (outer & inner segments), `Skeleton`, `SpecRow`, `ExpandRow` toggle, `PaletteSwatchPanel` swatch strip, focus ring (`inkPressable`). |
| `badge` | `(4f * scale).dp` (`4.dp`) | `SegBar` track & fill, `CoreBarColumn`, `BarChart` bars, `Sheet` drag handle, `Onboarding` progress dots, `VitalStatCard` skeleton bar. |
| `inner` | `(16f * scale).dp` (`16.dp`) | `RubidiumSearchBar`, `NowImeiInputField`, `VitalStatCard`, `LineChart` & `BarChart` well containers, `GlanceTileBase` pressed corner morph target, `SpecialPackPreviewCard` mini plate/panel. |
| `sheetTop` | `(32f * scale).dp` (`32.dp`) | `Sheet` (`ModalBottomSheet`) top-left and top-right corners (`M3 Shapes.extraLarge`). |
| `dock` | `999.dp` (fixed) | `Dock`, `FloatingDockBar`, `ActionCapsule` default, `SelectionActionCapsule`. |
| `pill` | `999.dp` (fixed) | `InkButton` (all variants), `InkSwitch` track & thumb, `InkSlider` track & thumb, `SearchOrb`, `Toast`, `LabPill`, `LabLimitedBadge`, `ToolsSearchPlateField`. |

**Material 3 `Shapes` mapping** (`RubidiumTheme.kt`): `small = chip`, `medium = inner`, `large = panel`, `extraLarge = sheetTop`.

### 3.2 Expressive Organic Shapes (`ExpressiveShapes.kt`)
Built with `androidx.graphics.shapes.RoundedPolygon` and `Morph` (normalized to `[0..1]` and scaled to component bounds):

| `RubidiumShape` | Primitive | Vertices / Radii | Rounding | Press-Morph Target (`pressProgress -> 1f`) |
| :--- | :--- | :--- | :--- | :--- |
| `COOKIE_9` | `star` | `9`, `innerRadius = 0.80f` | `0.24f` / `0.24f` | `RoundedPolygon.circle(9)` |
| `CLOVER_4` | `star` | `4`, `innerRadius = 0.56f` | `0.42f` / `0.18f` | `star(4, innerRadius = 0.78f, rounding = 0.32f)` |
| `SUNNY` | `star` | `8`, `innerRadius = 0.76f` | `0.18f` / `0.18f` | `RoundedPolygon.circle(8)` |
| `FLOWER` | `star` | `6`, `innerRadius = 0.64f` | `0.38f` / `0.20f` | `star(6, innerRadius = 0.84f, rounding = 0.28f)` |
| `BURST` | `star` | `12`, `innerRadius = 0.72f` | `0.10f` / `0.10f` | `star(12, innerRadius = 0.86f, rounding = 0.18f)` |
| `GEM` | polygon | `8` | `0.18f` | `RoundedPolygon.circle(8)` |
| `PENTAGON` | polygon | `5` | `0.22f` | `RoundedPolygon.circle(5)` |
| `SOFT_BURST` | `star` | `10`, `innerRadius = 0.78f` | `0.26f` / `0.26f` | `RoundedPolygon.circle(10)` |
| `PILL` | `rectangle` | `w = 1.45f, h = 1.0f` | `0.50f` | `RoundedPolygon.circle(8)` |

**Hive Hex Override (`hexShapes = true`)**:
- When active, `ShapeTile`, `MonogramShapeTile`, `InkSwitch` thumb, `InkSlider` thumb, and `CleanCelebrationFullScreen` particles replace the above shapes with `hexPolygonPair`: 6-vertex `RoundedPolygon(6, CornerRounding(0.22f))` morphing to `circle(6)`.
- `MorphLoader` in Hive cycles through `hexMorphSequencePolygons` (4 steps):
  1. `RoundedPolygon(6, rounding = 0.22f)`
  2. `star(6, innerRadius = 0.78f, rounding = 0.28f, innerRounding = 0.22f)`
  3. `RoundedPolygon(6, rounding = 0.36f)`
  4. `star(6, innerRadius = 0.86f, rounding = 0.16f, innerRounding = 0.18f)`

### 3.3 Spacing Scale (`RubidiumSpacingTokens` & `DensityMode`)
| Token | `COMPACT` | `COMFORTABLE` ("Default") | `SPACIOUS` |
| :--- | :--- | :--- | :--- |
| `none` | `0.dp` | `0.dp` | `0.dp` |
| `xs` | `4.dp` | `4.dp` | `4.dp` |
| `sm` | `8.dp` | `8.dp` | `8.dp` |
| `md` | `12.dp` | `12.dp` | `12.dp` |
| `gap` | `12.dp` | `16.dp` | `20.dp` |
| `pagePadding` | `16.dp` | `24.dp` | `24.dp` |
| `cardPadding` | `16.dp` | `24.dp` | `24.dp` |
| `sectionGap` | `32.dp` | `40.dp` | `40.dp` |
| `dockHeight` | `72.dp` | `72.dp` | `72.dp` |
| `dockMargin` | `16.dp` | `16.dp` | `16.dp` |
| `dockContentClearance` | `116.dp` | `116.dp` | `120.dp` |

### 3.4 Size, Stroke & Shadow Tokens (`RubidiumSizeTokens`)
- **Touch & Chrome**: `minTouchTarget = 48.dp`, `buttonHeight = 56.dp`, `plateCollapsedHeight = 72.dp`, `searchOrbSize = 64.dp`, `listRowMinHeight = 72.dp`, `maxContentWidth = 680.dp`, `compactBreakpoint = 600.dp`.
- **Shape Tiles & Icons**: `shapeTileSize = 52.dp`, `shapeTileSmall = 40.dp`, `shapeTileLarge = 64.dp`, `iconSize = 24.dp`, `iconSm = 20.dp`, `signalDot = 8.dp`, `liveDotSize = 10.dp`, `appDetailIconSize = 72.dp` (`radius = 22.dp`), `appStackItemSize = 44.dp`.
- **Controls & Indicators**: `switchWidth = 60.dp`, `switchHeight = 36.dp`, `switchThumbSize = 28.dp`, `sliderTrackHeight = 16.dp`, `sliderThumbSize = 28.dp`, `appCheckboxSize = 26.dp`, `swipeActionThreshold = 84.dp`, `sheetDragWidth = 40.dp`, `sheetDragHeight = 4.dp`, `onboardingActiveDotWidth = 24.dp`. *(Legacy unused dock tokens in `RubidiumSizeTokens`: `dockIndicatorWidth = 64.dp`, `dockIndicatorHeight = 32.dp`, `dockIndicatorRadius = 16.dp` — superseded by full-slot pill math in `InkDock.kt`.)*
- **Data Viz & Charts**: `segBarHeight = 14.dp`, `storageBarHeight = 16.dp`, `miniBarHeight = 12.dp`, `segBarGap = 2.dp`, `chartHeight = 120.dp`, `miniChartHeight = 56.dp`, `microSparklineHeight = 36.dp`, `microSparklineWidth = 64.dp`, `coreColumnHeight = 76.dp`, `skeletonHeight = 20.dp`, `vitalSkeletonHeight = 26.dp`, `subtitleSkeletonHeight = 14.dp`, `subtitleSkeletonWidth = 216.dp`, `vitalTileMinHeight = 76.dp`.
- **Strokes**:
  - `controlOutline` (`InkModifiers.kt`): `2.dp` solid border (Contrast/Voltage only; `1.5.dp` in `SpecialPackPreviewCard` mini cards).
  - `chartLineStroke = 3.dp`, `gridLineStroke = 2.dp`, `specialPackStroke = 3.dp`, `focusRingStroke = 3.dp`.
  - Plate bottom rim: `3.dp` (`StrokeCap.Round`) in Hive, `2.dp` (`StrokeCap.Round`) in Rubidium Flame.
  - Machined metal bevel hairline (`bevelHairline` / `atomicMetalSurface`): `1.dp` (`coerceAtLeast(1f)` px).
- **Elevation & Shadows**:
  - `tactileRaised` / `tactileInset` (`InkModifiers.kt`): `tactileBlur = 8.dp`, `tactileOffset = 3.dp` (`+3dp, +3dp` dark shadow; `-3dp, -3dp` light highlight), scaled by `depthScale` (`0.4f..1.6f`, disabled when `<= 0.05f`).
  - `dockShadow`: `dockShadowBlur = 16.dp`, `dockShadowOffsetY = 8.dp`, `colors.ink` at `0.18f` (light) / `0.36f` (dark) `* depthScale`.
  - `HardShift` (`ContrastPack`): `hardShiftOffset = 4.dp` solid offset block (`0.dp` blur).
  - `atomicMetalShadow`: `#5B6573` at `0.22f` alpha, `blur = 16.dp`, `offsetY = 6.dp` (generic shapes draw solid `#5B6573` @ `0.14f`).
  - `Sheet` (`ModalBottomSheet`): `tonalElevation = 0.dp`.

---

## 4. Top Bar (`Plate` & Scaffold Header)

Implemented by `Plate`, `ScaffoldPlateOverlay`, `InkLazyScaffold`, `InkGridScaffold`, and `InkScaffold` in `Plate.kt` + `PlateActions.kt`:

- **Geometry & Insets**:
  - **Width & Screen-Edge Inset**: `fillMaxWidth()` inside the scaffold container (`widthIn(max = 680.dp)`), with **`0.dp` horizontal edge inset** — the plate sits flush against the top and left/right edges of the content column (`topStart = 0.dp`, `topEnd = 0.dp`).
  - **Bottom Corner Radius**: `radii.plateBottom` = `40.dp * radiusScale` (`bottomStart` and `bottomEnd`). Preserved in both expanded and collapsed states.
  - **Height**: `windowInsetsPadding(WindowInsets.statusBars)` + `heightIn(min = 72.dp)` (`sizes.plateCollapsedHeight`). Expanded height grows dynamically with `overline`, `expandedTitleMaxLines`, and optional `plateContent` (e.g., search field, `72.sp` `Numeral`, `SegBar`, `Segmented` tabs).
  - **Internal Padding**: `horizontal = spacing.pagePadding` (`24.dp` Default/Spacious, `16.dp` Compact); `vertical = spacing.cardPadding` (`24.dp` expanded) or `spacing.gap` (`16.dp` collapsed).
- **Fill & Stroke**:
  - Base fill: `hue ?: colors.plate`, crossfaded via `animateColorAsState` over `motion.colorCrossfadeMs` (`450ms`).
  - **Theme Adaptations**:
    - *Standard / Mellow / Contrast*: solid `plateColor` fill, no border stroke. (Contrast respects `PlateStyle`: dark `#09090B` with `#FFE600` title in light mode; `#FFE600` with `#09090B` title in dark mode.)
    - *Hive*: `plateColor` fill + static background hex lattice (`cellR = 28.dp`, `gap = 3.dp`, `lerp(plateColor, White, 0.04f)`) + `3.dp` horizontal-gradient bottom-arc rim (`Transparent -> 45% -> 60% -> 45% -> Transparent` of `colors.signal`).
    - *Rubidium Flame*: `plateColor` fill + breathing `2.dp` horizontal-gradient bottom-arc rim (`heatBedColor -> flameDeep -> flameMid -> flameDeep -> heatBedColor`, base alpha `0.32f` modulated by `1 + 0.10 * Breath(5.5s)`).
    - *Atomic Rubidium* (when `hue == null && colors.plate != colors.signal`): replaces solid fill with `atomicMetalSurface(MetalRole.PLATE, textSafe = true)` + `atomicMetalShadow` (`#5B6573` @ `22%`, `16.dp` blur, `6.dp` Y).
  - **System Status Bar**: `SideEffect` sets `WindowCompat.getInsetsController(...).isAppearanceLightStatusBars = statusBarDarkIcons` (`fgColor.luminance() < 0.24f`).
- **Title, Overline & Icon Buttons**:
  - `overline` (hidden when collapsed): `typography.label` (`12.sp` Geist Medium), color `fgMuted` (`plateMuted`), `maxLines = 1`. Defaults to `timeBasedGreeting()` (`"Good morning"` 5–11, `"Good afternoon"` 12–16, `"Good evening"` 17–4).
  - `title`: `AnimatedContent` crossfades (`150ms` `EmphasizedEasing`) between `typography.title` (`32.sp` Bricolage ExtraBold, `maxLines = expandedTitleMaxLines`) when expanded and `typography.panelTitle` (`16.sp` Bricolage ExtraBold, `maxLines = 1`) when collapsed. Optional `onLongPressTitle` (used on `NowScreen` to open `DesignLabScreen`).
  - **Action Buttons**:
    - Default Settings action (when `plateActions` is empty and `headerAction == null`): `ShapeTile(shape = RubidiumShape.GEM, hue = colors.signal, size = 40.dp)` inside a `48.dp × 48.dp` `minTouchTarget` box.
    - `PlateActions` (`PlateActions.kt`): up to `2` visible `IconButton`s (`48.dp` min touch target, `24.dp` icon, `8.dp` gap, color `fgColor` / disabled `0.38f` alpha) + overflow `MoreVert` `DropdownMenu` (`colors.surface` container, `typography.body` items, `20.dp` leading icons, `48.dp` row min height).
- **Scroll Behavior**:
  - `InkLazyScaffold` / `InkGridScaffold` collapse when `collapseOnScroll && (firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 24)` (`24` px scroll offset threshold).
  - `Plate` overlays the `LazyColumn` / `LazyVerticalGrid` at `zIndex(1f)`; list top content padding tracks `expandedPlateHeightPx + topContentGap` (`16.dp`) so the first item starts cleanly beneath the expanded plate and scrolls smoothly underneath it.
  - Optional `stickySubHeader` renders directly below `Plate` on a `colors.paper` strip (`padding(horizontal = horizontalPadding, vertical = 4.dp)`).

---

## 5. Bottom Navigation Dock (`Dock`, `SearchOrb`, `FloatingDockBar`)

Implemented in `InkDock.kt` and hosted at the bottom center (`zIndex(2f)`) of top-level tabs (`Now`, `Tools`, `Files`, `Apps`) in `RubidiumApp.kt`:

- **Geometry & Insets**:
  - `FloatingDockBar` wrapper: `fillMaxWidth()`, `windowInsetsPadding(WindowInsets.navigationBars)`, outer margin `spacing.dockMargin` = **`16.dp`** on all sides.
  - Inner `Row`: `spacedBy(spacing.md)` = **`12.dp`** between the `Dock` (`weight(1f)`) and `SearchOrb`.
  - `Dock` container: fixed **`72.dp`** height, `RoundedCornerShape(999.dp)` (`radii.dock`), internal horizontal padding `4.dp` (`spacing.xs`), holding 4 equal-width (`weight(1f)`) `72.dp`-tall slots (`Now`, `Tools`, `Files`, `Apps`).
  - `SearchOrb`: **`64.dp × 64.dp`** (`sizes.searchOrbSize`) `CircleShape`, `24.dp` `Icons.Rounded.Search` tinted `colors.onDock`, pressed scale `0.96f` (or `4.dp` hard shift).
- **Fill, Stroke & Shadow**:
  - **Standard / Mellow / Flame**: `background(colors.dock)` + `dockShadow` (`16.dp` blur, `8.dp` Y-offset, `colors.ink` @ `0.18f` light / `0.36f` dark * `depthScale`). No border stroke.
  - **Contrast (Voltage)**: `background(colors.dock)` (`#09090B` light / `#FAFAF5` dark) + **`2.dp` `controlOutline`** in `colors.onDock` + **`4.dp` hard-offset** shadow block (`0.dp` blur) in `colors.signal` (or `ink` if contrast `<= 2.2`).
  - **Hive**: `#2B1B07` fill + `dockShadow` + **`24.dp` blur amber glow** behind the selected pill (`colors.dockSelected` `#FFB000` @ `0.25f * effects.glow` alpha).
  - **Atomic Rubidium**: `atomicMetalShadow` (`#5B6573` @ `22%`, `16.dp` blur, `6.dp` Y) + `atomicMetalSurface(MetalRole.DOCK)` on the bar + `atomicMetalSurface(MetalRole.DOCK_PILL)` (inset darkened/beveled steel) on the pill.
- **Selected Pill (`dock_selected_pill`)**:
  - **Size & Coverage**: Covers the entire active button slot rather than just the icon! Width = `slotWidth - 8.dp` (`4.dp` inset on both left and right edges of the slot). Resting height = **`56.dp`** vertically centered inside the `72.dp` dock (`8.dp` top/bottom margin inside the dock). Shape = `CircleShape` (full pill). Fill = `colors.dockSelected`.
  - **Label & Icon Behavior**: All 4 tab labels remain visible at all times (`GeistFamily` Medium, `12.sp`, `lineHeight = 14.sp`, `maxLines = 1`, `softWrap = false`, `2.dp` below the `24.dp` icon).
    - Text color crossfades (`tween(120ms)` normal, `150ms` reduced motion) between `colors.onDockSelected` (selected) and `unselectedColor` (`colors.onDockMuted` in high contrast, `colors.onDock.copy(alpha = 0.60f)` otherwise).
    - Icons crossfade (`120ms` / `150ms`) from `Icons.Outlined.*` to `Icons.Rounded.*` and play a pop on newly selected tabs: scale `1.0f -> 1.08f` (`tween(70ms)`) -> `1.0f` (`spring(dampingRatio = 0.7f, stiffness = 520f)`).
- **Exact Pill Morph & Slide Animation**:
  - Driven by two independent `Animatable<Float>` values in slot coordinates: `leftSlotAnim` (initialized to `selectedIndex`) and `rightSlotAnim` (initialized to `selectedIndex + 1`).
  - **Moving Right (`targetCenter >= currentCenter`)**: `rightSlotAnim` (leading edge) uses `spring(dampingRatio = 0.75f, stiffness = 700f)`; `leftSlotAnim` (trailing edge) uses `spring(dampingRatio = 0.85f, stiffness = 380f)`.
  - **Moving Left**: `leftSlotAnim` uses the faster `700f` spring and `rightSlotAnim` uses the slower `380f` spring.
  - Because the leading edge outruns the trailing edge mid-flight, the pill **stretches horizontally** across slots and **flattens vertically** by up to `3.dp` (`flattenDp = ((rightSlotAnim - leftSlotAnim - 1f) / 0.35f).coerceIn(0f, 1f) * 3f`), thinning from `56.dp` down to `53.dp` while sliding, then springing back to `56.dp` on arrival.
  - **Reduced Motion**: Both edges animate synchronously with `tween(150ms)` (zero vertical squash).
  - **Interactions**: Tap switches immediately; press scales tab content to `0.97f` (`expressiveSpring()`); double-tap on active tab (`<= 400ms` window) emits scroll-to-top via `LocalDockScrollToTopEvents`; long-press opens `SectionActionsSheet`.
  - **Scroll Visibility**: `NestedScrollConnection` in `RubidiumApp.kt` hides `FloatingDockBar` when vertical scroll `available.y < -12f` px and reveals it when `available.y > 12f` px (`slideInVertically`/`slideOutVertically` + `fadeIn`/`fadeOut`, `280ms`, `EmphasizedEasing`).

---

## 6. Components

### 6.1 Containers & Cards
| Component | Dimensions & Radius | Colors & States |
| :--- | :--- | :--- |
| **`Panel`** (`InkContainers.kt`) | `fillMaxWidth()`, default radius `28.dp` (`radii.panel`), default padding `24.dp` (`spacing.cardPadding`). | Fill: `hue ?: colors.surface` (or `atomicMetalSurface(HERO_PANEL)` when `metalFinish = true`), animated via `expressiveSpring()`. Content color: `colors.onHue` or `colors.ink`. `controlOutline` (`2.dp`) in Contrast. Optional `inkPressable` when `onClick != null`. |
| **`HeroTile`** (`HeroTile.kt`) | `Panel(hue = hue)`, radius `28.dp`, padding `24.dp`, min touch `48.dp` when clickable. | Bold full-saturation `hue` fill with WCAG-checked `onHue` text (`overline` 12sp @ `0.78` alpha, `title` 32sp, `body` 16sp @ `0.88` alpha), optional `miniVisual`, `INK` primary button + `QUIET` secondary button. Uses `pressFeedback`. |
| **`ToolTile`** (`ToolTile.kt`) | Neutral `Panel` (`hue = null`), radius `28.dp`, padding `16.dp` (`spacing.gap`), paired with `toolSharedBounds`. | Top row: `40.dp` `ShapeTile` + optional `CircleShape` badge (`"Soon"` / `"New"`) on `colors.well`. Bottom: `panelTitle` (2 lines max) + `label` status (`colors.muted`, 2 lines max). Uses `pressFeedback`. |
| **`StatTile`** (`InkContainers.kt`) | `Panel(hue = panelFill)`, radius `28.dp`, padding `16.dp`. | Label (`0.65` / `0.88` alpha) + `Numeral` (`title` 32sp or `display` 72sp if `heroValue`) + optional `12.dp` `SegBar` or `56.dp` compact `LineChart`. |
| **`GlanceTileBase`** (`GlanceTileBase.kt`) | `fillMaxWidth()`, radius `28.dp` morphing to `16.dp` (`radii.inner`) on press, padding `24.dp`. | Idle: `colors.surface` + `hue` `40.dp` `ShapeTile`. Attention (`isAttention = true`): solid `hue` fill + `colors.ink` `ShapeTile` + `"Attention"` `SignalDot` badge. Long-press opens `Sheet` with up to 3 quick actions. |
| **`VitalStatCard`** (`NowDeviceSections.kt`) | `minHeight = 76.dp`, radius `16.dp` (`radii.inner`), padding `8.dp × 12.dp`. | `colors.surfaceTonal` fill + `controlOutline`. Loading shows `75% × 26.dp` `well` skeleton; loaded shows `22.sp` `Numeral` + optional charging bolt (`signalText`). |

### 6.2 Chips & Segmented Controls
| Component | Dimensions & Radius | Colors & States |
| :--- | :--- | :--- |
| **`Chip`** (`InkControls.kt`) | Min touch `48.dp`, radius `12.dp` (`radii.chip`), padding `16.dp × 8.dp`. | Unselected: `colors.surface` bg, `colors.ink` text. Selected: `selectedColor` (default `colors.ink`) bg, `onInk`/`onSignal`/`onHue` text. `controlOutline` in Contrast. Optional `8.dp` `SignalDot` (uses `colors.signal` when selected). |
| **`Segmented`** (`InkControls.kt`) | `fillMaxWidth()`, min item height `48.dp`, outer & inner radius `12.dp` (`radii.chip`), `4.dp` padding & gap. Scrollable if `> 3` options. | Track: `colors.well` + `controlOutline`. Active segment: `colors.ink` bg, `colors.onInk` text (`12.sp`). Inactive: `Transparent` bg, `colors.muted` text. Disabled: container `alpha = 0.48f`. |
| **`LabPill`** (`LabSpecComponents.kt`) | Radius `999.dp` (`radii.pill`), padding `12.dp × 4.dp`. | `hue` fill, `colors.onHue(hue)` `12.sp` text (`maxLines = 1`). |
| **`LabLimitedBadge`** (`LabSpecComponents.kt`) | Radius `999.dp`, padding `8.dp × 4.dp`. | `colors.well` fill + `colors.warn` `SignalDot` + `"Limited"` (`colors.ink`, `12.sp`). |

### 6.3 Buttons & Expressive Tiles
| Component | Dimensions & Radius | Colors & States |
| :--- | :--- | :--- |
| **`InkButton`** (`InkButton.kt`) *(alias `SoftButton`)* | Min height `56.dp` (`sizes.buttonHeight`), `ICON` variant `56.dp × 56.dp`, radius `999.dp` (`radii.pill`). Padding: `24.dp × 12.dp` (normal), `16.dp × 12.dp` (`TEXT`), `8.dp × 8.dp` (`compact`). Icon: `20.dp` (`24.dp` in `ICON`). | **Variants**: `INK` (`hue ?: colors.ink`, text `onInk`/`onHue`, or `atomicMetalSurface(BUTTON)` in Atomic); `SIGNAL` (`hue ?: colors.signal`, text `onSignal`/`onHue`); `QUIET` (`colors.surface`, text `hue` if WCAG-safe else `ink`); `TEXT` (`Transparent`, text `hue` if WCAG-safe against container else `ink`/`onColor`); `ICON` (`hue ?: colors.surface`, `iconSize = 24.dp`). **Disabled**: fill `alpha = 0.45f`, text `colors.muted`. **Outline**: `controlOutline` on non-`TEXT` variants (`ink` if contrast `>= 2.2`, else `fgColor`). **Press**: `pressFeedback` (`0.96f` scale + haptic). |
| **`ShapeTile`** (`InkContainers.kt`) | Default `52.dp` (`shapeTileSmall = 40.dp`, `shapeTileLarge = 64.dp`). Touch box `>= 48.dp` when clickable. | Clipped to `RubidiumShape` (or rounded hexagon in Hive). Contrast-guarded `effectiveHue` (`>= 3.0:1` or `4.5:1` HC against container) + `onHue` `24.dp` icon. On press: morphs polygon toward circle/softer star (`expressiveSpring()`) or `4.dp` hard shift in Contrast. Top `1.dp` white edge highlight (`0.22f` dark / `0.55f` light) in Atomic Rubidium. |
| **`RubidiumCoinTile`** (`InkContainers.kt`) | `52.dp` `CircleShape`. | Displays `"37"` (`12.sp` `label`) over `"Rb"` (`16.sp` `panelTitle`). Uses `atomicMetalSurface(COIN)` + `colors.ink` in Atomic Rubidium; `colors.hardwareHue` elsewhere. |
| **`SearchOrb`** (`InkDock.kt`) | `64.dp` `CircleShape`. | `colors.dock` + `dockShadow` + `tactileRaised` (or `atomicMetalSurface(ORB)` + `atomicMetalShadow` in Atomic Rubidium) + `controlOutline`. `24.dp` icon in `colors.onDock`. |

### 6.4 Switches, Sliders & Inputs
| Component | Dimensions & Radius | Colors & States |
| :--- | :--- | :--- |
| **`InkSwitch`** (`InkControls.kt`) | Touch box `>= 48.dp`; track `60.dp × 36.dp` (`999.dp` pill), thumb `28.dp` (`CircleShape`, or rounded hex in Hive), `4.dp` horizontal padding (`24.dp` travel). | Track uses `tactileInset`: `onColor` (`signal`) when `checked`, `colors.well` when off (`expressiveSpring()`). Thumb uses `tactileRaised` with `colors.surface` (flips inset on press). `controlOutline` on track & thumb. Disabled: `alpha = 0.45f`. |
| **`InkSlider`** (`InkControls.kt`) | Height `48.dp` touch target; track `16.dp` tall (`999.dp` pill); thumb `28.dp` (`CircleShape` or rounded hex) with `8.dp` center `SignalDot`. | Track: `tactileInset` (`colors.well`) + `onColor` fill (`min 2%` width) + `controlOutline`. Thumb: `tactileRaised` (`colors.surface`) + `controlOutline`. Supports tap, drag, keyboard arrow keys (`5%` or `1/steps`), and haptic detents. Disabled: `alpha = 0.45f`. |
| **`RubidiumSearchBar`** (`InkUxComponents.kt`) | `minHeight = 56.dp`, radius `16.dp` (`radii.inner`), padding `16.dp × 4.dp`. | Fill: `containerColor` (default `colors.well`) + `controlOutline`. `20.dp` search icon tinted `accentColor`, `16.sp` `body` text, `Clear` `ICON` button when non-empty. On focus, reveals `AnimatedVisibility` `LazyRow` of recent (`↻`) and suggestion `Chip`s. |

### 6.5 List Rows
| Component | Dimensions & Radius | Colors & States |
| :--- | :--- | :--- |
| **`ListRow`** (`InkRows.kt`) | `minHeight = 72.dp`, radius `28.dp` (`radii.panel`), padding `8.dp × 12.dp`. | **Flat / Uncontained by default**: `Transparent` bg when unselected, `colors.surface` when `selected = true`. Optional `52.dp` `ShapeTile` leading (`16.dp` gap), `panelTitle` title, `label` subtitle (`hue` when selected if WCAG-safe), `trailingContent`, `pressFeedback` + ripple. |
| **`SpecRow`** (`LabSpecComponents.kt`) | `minHeight = 48.dp`, radius `12.dp` (`radii.chip`), padding `8.dp × 4.dp`. | `12.sp` `muted` label + `16.sp` `ink` value (`muted` when unsupported/limited), optional `"Limited"` pill, optional eye toggle (`isSensitive`) & info icon. Tap/long-press copies to clipboard. |
| **`ExpandRow`** (`LabSpecComponents.kt`) | `Panel` (`16.dp` padding) with `>= 48.dp` header toggle (`12.dp` radius). | `ExpandMore` icon (`24.dp`) rotates `0° <-> 180°` via `expressiveSpring()`; body reveals with `fadeIn() + expandVertically()`. |
| **`AppSwipeableRow`** (`AppsListComponents.kt`) | Swipe threshold `84.dp` (`sizes.swipeActionThreshold`), clamped at `1.4x`, radius `28.dp`. | Swiping right reveals `colors.signal` `"Launch"` rail; swiping left reveals `colors.hardwareHue` `"Uninstall"` rail. |
| **`NeedsAccessRow`** (`InkUxComponents.kt`) | `Panel(hue = colors.surfaceTonal)`. | `52.dp` `COOKIE_9` `ShapeTile` + `colors.warn` `SignalDot` + `"Without it: ..."` label + full-width `INK` Grant button. |

### 6.6 Dialogs, Bottom Sheets, Overlays & Toasts
| Component | Dimensions & Radius | Colors & States |
| :--- | :--- | :--- |
| **`Dialog`** (`InkOverlays.kt`) | Material 3 `AlertDialog`, radius `28.dp` (`radii.panel`). | `containerColor = colors.surface`, `title` (`32.sp` `ink`), `message` (`16.sp` `muted`), `confirmButton` (`InkButtonVariant.SIGNAL`, `hue = accentColor`), `dismissButton` (`InkButtonVariant.QUIET`, `"Cancel"`). |
| **`Sheet`** (`InkOverlays.kt`) | `ModalBottomSheet(skipPartiallyExpanded = true)`, top corners `32.dp` (`radii.sheetTop`), `tonalElevation = 0.dp`. | `containerColor = colors.surface`, `contentColor = colors.ink`. Drag handle: `40.dp × 4.dp` (`4.dp` radius) in `colors.muted.copy(alpha = 0.40f)`. Content padded `24.dp` horizontally and `40.dp` bottom + `navigationBarsPadding`. |
| **`ActionCapsule` & `OverlayActionCapsule`** (`InkDock.kt`, `Plate.kt`) | `fillMaxWidth()` (max `680.dp`), default radius `999.dp` (`radii.dock`), padding `16.dp` (`spacing.gap`). Sits at `zIndex(3f)` above dock clearance. | `colors.dock` fill + `dockShadow` + `controlOutline`. Used for sticky clean CTA (`CleanScreen`) and multi-select batch actions (`AppsScreen`, `SelectionActionCapsule`). |
| **`Toast`** (`InkOverlays.kt`) | `fillMaxWidth()`, margin `16.dp × 8.dp`, radius `999.dp` (`radii.pill`), padding `16.dp × 12.dp`. Placed above dock + capsule at `zIndex(4f)`. | `colors.dock` fill + `dockShadow` + `controlOutline` + `8.dp` `SignalDot` + `body` text in `colors.onDock` + optional `SIGNAL` `InkButton` action. Timed undo snackbars auto-dismiss at `UNDO_TIMEOUT_MS = 8_000L` ms. |

### 6.7 Progress Bars, Data Viz, Empty & Loading States
| Component | Dimensions & Radius | Colors & States |
| :--- | :--- | :--- |
| **`SegBar`** (`InkDataViz.kt`) | Height `14.dp` (`segBarHeight`; `16.dp` storage bar; `12.dp` mini bar), radius `4.dp` (`radii.badge`). Multi-segment gap `2.dp` (`segBarGap`). | Flat solid fill (`hue`, min visible width `4%` in single-bar mode) inside `colors.well` track. Progress animates via `expressiveSpring()`. Zero gradients. |
| **`CoreBarColumn`** (`InkDataViz.kt`) | `12.dp × 76.dp`, radius `4.dp`. | Vertical fill (`hue ?: colors.ink`, min `8%` height) inside `colors.well`, animated via `expressiveSpring()`. |
| **`LineChart`** (`InkDataViz.kt`) | Height `120.dp` (full) / `56.dp` (compact), container radius `16.dp`, stroke `3.dp` (`StrokeCap.Round`), end dot `10.dp`. | Full mode wraps in `colors.well` (`12.dp × 8.dp` pad). Smooth cubic Bezier path (`resolvedLineColor`, switches from `ink` to `signal` on Hive/Flame). |
| **`BarChart`** (`InkDataViz.kt`) | Height `120.dp`, container radius `16.dp`, bar radius `4.dp`, gap `8.dp`. | `colors.well` outer box, `colors.surface` full-height bar tracks, `resolvedBarColor` (`ink` or `signal` on Hive/Flame) fills. |
| **`LinearProgressIndicator`** (`WaterTestScreen.kt`, `WaterEjectScreen.kt`) | `8.dp` height, `fillMaxWidth()`. | `color = accent`, `trackColor = colors.well`. Used only for real-time 3s/countdown hardware test timers. |
| **`EmptyState`** (`EmptyStates.kt`, `InkOverlays.kt`) | Wrapped in `Panel`, `136.dp × 136.dp` (`sizes.emptyArtSize`) flat 2-color Canvas illustration. | 6 geometric kinds (`NO_FILES`, `NO_RESULTS`, `NEEDS_PERMISSION`, `NOTHING_HERE_YET`, `ALL_CLEAR`, `OFFLINE`) drawn in `colors.ink`, `accentColor`, and `colors.surface` cutouts + `title` (32sp) + `guidance` (16sp `muted`) + optional `INK` CTA. |
| **`MorphLoader`** (`InkDataViz.kt`) | `80.dp × 80.dp` (`sizes.scanLoaderSize`), optional `12.sp` `muted` label `8.dp` below. | Continuously morphs through `[COOKIE_9, CLOVER_4, SOFT_BURST, SUNNY]` (or 4-step hex sequence in Hive) over `2800ms` (`LinearEasing`, `RepeatMode.Restart`). Frozen at step `0` when `isReducedMotion = true`. |
| **`Skeleton`** (`InkDataViz.kt`) | `fillMaxWidth()`, default height `20.dp`, radius `12.dp` (`radii.chip`). | `colors.well` fill pulsing alpha `0.45f <-> 0.90f` over `900ms` (`LinearEasing`, `RepeatMode.Reverse`). Static `0.65f` alpha under `isReducedMotion`. |
| **`StateContainer`** (`InkOverlays.kt`) | `fillMaxWidth()` wrapper around `ResourceState<T>`. | `Loading`: `Panel` with `MorphLoader` + 2 `Skeleton`s. `Error`: `Panel` with `BURST` `ShapeTile(danger)` + `"Read Fault Detected"` + `SIGNAL` Retry button. |

---

## 7. Motion & Transitions

### 7.1 Core Motion Tokens (`Motion.kt` & `RubidiumDimensions.kt`)
- **`EmphasizedEasing`**: `CubicBezierEasing(0.2f, 0f, 0f, 1f)`
- **`expressiveSpring()`**: `spring(dampingRatio = 0.7f, stiffness = 400f)` (or `snap()` / `spring(stiffness = Spring.StiffnessHigh)` when `isReducedMotion = true`)
- **`fastTween()`**: `150ms`, `EmphasizedEasing` (`0ms` if reduced motion)
- **`defaultTween()`**: `350ms`, `EmphasizedEasing` (`0ms` if reduced motion)
- **`transitionDurationMs`**: `280ms` (`0ms` if reduced motion)
- **`colorCrossfadeMs`**: `450ms` (`0ms` if reduced motion)
- **`isReducedMotion`**: `userReducedMotion || (Settings.Global.ANIMATOR_DURATION_SCALE == 0f)`

### 7.2 Complete Animation Inventory
| Element / Transition | Duration / Spring | Easing / Curve | Reduced Motion Behavior |
| :--- | :--- | :--- | :--- |
| **Press Feedback (`Modifier.pressFeedback`, `inkPressable`, `SearchOrb`)** | `spring(0.7f, 400f)` to scale `0.96f` + `TextHandleMove` haptic | Spring | Scale stays `1f` (snaps), no haptic tick in `pressFeedback` |
| **HardShift Press (`Contrast` / Voltage)** | Instant translation `(+4.dp, +4.dp)` on press (`3.dp` focus ring) | Instant / step | Same (`HARD_SHIFT`) |
| **Top-Level Tab Switch (`RubidiumApp.kt` `NavHost`)** | Enter slide `±28%` `350ms` + fade `150ms`; Exit slide `∓18%` `350ms` + fade `150ms` | `EmphasizedEasing` | `0ms` |
| **Drill-In / Sub-Screen Push (`NavHost`)** | Enter `scaleIn(0.92f -> 1f)` `350ms` + `fadeIn` `150ms`; Exit `scaleOut(1f -> 1.04f)` `350ms` + `fadeOut` `150ms` | `EmphasizedEasing` | `0ms` |
| **Back Pop (`NavHost`)** | `popEnter` `scaleIn(1.04f -> 1f)` `350ms` + `fadeIn` `150ms`; `popExit` `scaleOut(1f -> 0.92f)` `350ms` + `fadeOut` `150ms` | `EmphasizedEasing` | `0ms` |
| **Shared Element Bounds (`SharedTransitionLayout`)** | `toolSharedBounds("tool_<id>")` across `ToolsScreen`, `FilesScreen`, `AppsScreen`, `CleanScreen` | Compose SharedTransition default | Instant |
| **Theme Palette Color Crossfade (`animatePaletteTokens`, `Plate`)** | `450ms` | `tween(450)` (default FastOutSlowIn) | `snap()` |
| **Ambient Living Layer Crossfade (`AmbientHost`)** | `600ms` on theme switch; `400ms` on strength/mode change | `tween(600)` / `tween(400)` | `0ms` |
| **Floating Dock Show / Hide (`FloatingDockBar`)** | `slideInVertically`/`slideOutVertically` + `fadeIn`/`fadeOut`, `280ms` | `EmphasizedEasing` | `0ms` |
| **Dock ↔ Selection Capsule Swap** | `fadeIn` + `fadeOut`, `280ms` | Linear tween | `0ms` |
| **Dock Selected Pill Slide & Morph** | Leading edge `spring(0.75f, 700f)`, trailing edge `spring(0.85f, 380f)`; height squashes up to `-3.dp` (`56dp -> 53dp`) | Dual-spring | `tween(150ms)` both edges, `0dp` squash |
| **Dock Tab Icon & Label Crossfade** | `120ms` color & icon fade; icon pop `1.08f` (`70ms`) -> `1.0f` (`spring(0.7f, 520f)`) | Linear + spring | `150ms` fade, no pop (`1f`) |
| **Dock Tab Press** | `0.97f` scale via `expressiveSpring()` | Spring | `snap()` |
| **`Plate` Title Collapse** | `150ms` `fadeIn` togetherWith `fadeOut` | `EmphasizedEasing` | `0ms` |
| **`ShapeTile` & `GlanceTileBase` Press Morph** | `expressiveSpring()` (`progress 0f -> 1f`); `GlanceTileBase` also morphs corner `28.dp -> 16.dp` & tile scale `-6%` | Spring | `snap()` |
| **`InkSwitch` / `InkSlider` / `Numeral` / `SegBar`** | `expressiveSpring()` (`0.7f, 400f`) | Spring | `snap()` |
| **`MorphLoader`** | `2800ms` continuous 4-shape morph cycle | `LinearEasing`, `Restart` | Frozen at index `0` |
| **`Skeleton`** | `900ms` alpha `0.45f <-> 0.90f` | `LinearEasing`, `Reverse` | Static `0.65f` alpha |
| **`CleanCelebrationFullScreen` Peak** | Badge morph `spring(0.65f, 380f)`, byte count-up `760ms` tween, 12-shape particle burst `1100ms` tween | Spring + linear | All `snapTo(1f)` |
| **Hive Grow-In Reveal (`AmbientHost`)** | `650ms` radial reveal from plate origin | `FastOutSlowInEasing` | Instant `1f` |

---

## 8. Effects & Living Ambient System

### 8.1 Living Rulebook & Governance (`LivingBudget.kt`, `AmbientPolicy.kt`, `BudgetGuard.kt`, `LivingClock.kt`, `Breath.kt`)
- **Breathing Curve (`Breath`)**: Triangle wave transformed by `cubic-bezier(0.45, 0, 0.55, 1)` (4-iteration Newton-Raphson), returning `[-1f, 1f]`. Read strictly inside draw scopes (`LivingClock.timeSeconds`).
- **Simultaneous Features Cap**: `MAX_MOVING_FEATURES = 2` (1 breath + at most 1 traveling event separated by `>= 9s`).
- **Strength Multipliers**: `SUBTLE = 1.0f`, `BALANCED = 1.5f`, `VIVID = 2.0f` (hard-capped at `MAX_STRENGTH_MULTIPLIER = 2.0f`). `REDUCED` mode halves the multiplier (`0.5f`) and caps framerate at `15 fps`.
- **Luminance Swing Ceilings** (at Subtle `1.0x`): `BASE_LUMA_SWING_BUDGET = 0.03f` (`±3%`), `FLAME_LUMA_SWING_BUDGET = 0.05f` (`±5%`), `TRAVELING_LUMA_BUDGET = 0.024f`.
- **GPU Budget & Auto-Downgrade**: `GPU_COST_BUDGET_MS = 1.5f`. `FrameTimeP95Monitor` (90-frame ring buffer) downgrades `FULL (30 fps shader / 15 fps canvas)` -> `REDUCED (15 fps)` -> `FROZEN (0 fps)` if p95 draw time exceeds `12ms` for `3000ms` continuously.
- **Freeze Conditions**: `LivingBackgroundMode.OFF`, `reducedMotion`, `animatorScaleZero`, `isPowerSaveMode`, `!isResumed`, `!isWindowFocused`, `!isScreenOn`, or `LivingClock.isSuppressed` (active during live performance/fullscreen/camera/mic hardware tests).
- **`BudgetGuard`**: Debug-only 1 Hz monitor logging warnings if luminance swing or feature count exceeds `LivingBudget` or p95 > `1.5ms`.

### 8.2 Per-Theme Effects
- **Standard 6 (`Paper`, `Graphite`, `Cloud`, `Moss`, `Sand`, `Dynamic`) & `Mellow`**:
  - `ambientKind = NONE`, `glow = 0f`, `hexShapes = false`, `pressStyle = SPRING`.
  - Tactile seasoning (`tactileRaised` / `tactileInset` / `dockShadow`) uses `White @ 60%` (light) / `16%` (dark) highlight and `ink @ 18%` (light) / `42%` (dark) shadow with `8.dp` blur and `3.dp` offset (`16.dp` blur / `8.dp` Y for dock).
- **Contrast / Voltage**:
  - `ambientKind = NONE`, `glow = 0f`, `pressStyle = HARD_SHIFT`, `controlOutline != null` (`2.dp` crisp borders everywhere).
  - Zero blur shadows: `tactileRaised` and `dockShadow` draw a solid **`4.dp` hard-offset block** (`signal` or `ink`), and focused elements draw a `3.dp` `signal` rounded outline.
- **Hive (`HIVE_AGSL` on API 33+ / `HiveCanvasFallback` on API 31–32)**:
  - **Hex Lattice**: Flat-top `28.dp` cell radius (`3.dp` gap in Canvas fallback, `1.dp`-scale crisp hairline stroke) in `#FFB000` at `baseLineAlpha = 0.07f`.
  - **Grow-In**: Radial reveal from plate origin `(width * 0.5f, min(height * 0.18f, 148.dp))` over `650ms`.
  - **Breath**: `HIVE_BREATH_CYCLE_SEC = 6.0f`, modulating line & glow alpha by `1 + 0.10f * Breath`.
  - **Pulse Ring**: Every `8.0f`s, one Gaussian ring (`sigma = 64.dp`) expands outward from the origin at `200.dp/s` with peak extra alpha `+0.12f`.
  - **Origin Glow**: Radial glow at origin (`maxRadius = 320.dp`), `originGlowAlpha = 0.08f` (dark) / `0.10f` (light).
  - **Legibility Mask**: Vertical mask `1.0` down to `30%` screen height fading to `0.25` at bottom; center list-row text column hard-capped so line alpha never exceeds **`0.12f`** at pulse peak.
  - **Chrome**: `hexShapes = true` on `ShapeTile`, switches, sliders, loaders; `Plate` gets `hasCombRim` (`3.dp` gradient rim + 4% white hex grid); `Dock` selected pill gets `24.dp` blur `#FFB000` (`0.25f` alpha) glow.
- **Atomic Rubidium (`ATOMIC_RUBIDIUM` & `ATOMIC_METAL_AGSL`)**:
  - **Background (`ATOMIC_RUBIDIUM_AGSL`)**: Soft vertical satin tone shift with gentle sine warp (zero stripes, zero grain), `0.012` pastel iridescence, `8.0s` `±2.5%` luma breath (`ATOMIC_SATIN_LUMA_AMP = 0.025f`), and `12.0s` passing diagonal light (`28%` band width, `1.8s` duration, `+4%` luma).
  - **Machined Metal Chrome (`atomicMetalSurface`)**: Applied **strictly** to `PLATE`, `DOCK`, `DOCK_PILL`, `BUTTON` (`INK` primary), `ORB`, `COIN`, `HERO_PANEL`.
    - Shared screen-space 8-stop environment ramp (`L80..L97` `#BFC5CD..#F7F8FA` light; `L14..L44` `#14171B..#4B525D` dark) driven by `screenUv`, `2-octave domainFlowH`, curvature bulge (`0.04`), and device tilt (`TYPE_GRAVITY` / `TYPE_ACCELEROMETER` low-pass `0.1f`, or `14.0s` sine drift if no sensor).
    - Prismatic R/B fringe (`±0.004` ramp offset, clamped `<= 4/255` chroma delta) on `PLATE`/`DOCK`/`DOCK_PILL`/`BUTTON`.
    - `8.0s` contrast breath (`±3%`), pastel iridescence (`4%` dark / `3%` light), `12.0s` passing light, 6:1 anisotropic specular streak (`~7%` height, `2.dp` falloff, `+5%` dark / `+8%` light), stretched micro-grain (`x=0.8, y=240, ±1.5%`).
    - **Text-Safe Clamp**: Clamps light metal `>= #BFC5CD` (L\*80) and dark metal `<= #424852` (L\*32) before drawing `1.dp` top/bottom opaque bevel edges.
    - **API 31–32 Fallback**: `4 × 512` pre-rendered `ImageBitmap` strip panning `±6%` over `20.0s` + linear gradient passing light + `1.dp` bevel strokes (zero fringe, zero grain).
- **Rubidium Flame (`RUBIDIUM_FLAME_AGSL` / `RubidiumFlameCanvasFallback`)**:
  - **Region**: Bottom `min(28% screen height, 240.dp)` (`FLAME_REGION_HEIGHT_FRAC`, `FLAME_REGION_MAX_DP`).
  - **Heat Bed**: `#5A0A26` at `0.14f` alpha fading upward (`pow(1 - yNorm, 1.4)`), modulated `±20%`.
  - **Flame Tongues**: Domain-warped 3-octave fBm (`fbm3`) rising over time, mapped to a 5-stop ramp (`#5A0A26 -> flameDeep -> flameMid -> flameViolet -> flamePeak`), capped at `alphaCap = 0.34f` (dark) / `0.20f` (light) with `1/255` anti-banding dither.
  - **Text Legibility Mask**: Scrollable center text column attenuates flame alpha to `0.08x` above the dock skirt while keeping bottom and side edges full strength.
  - **Breath & Gusts**: `5.5s` breath (`±6%` height, `±10%` alpha) + deterministic `2.4s` traveling left-to-right `+12%` height gust every `9.4s–13.5s` (`54.9s` macro cycle).
  - **Embers**: Up to `8` rising `2.dp` circles on API 33+ (`6` on API 31–32 fallback), spawning every `1.2s`, fading out before `40%` screen height (`maxAlpha = 0.60f`). Disabled in `REDUCED`/`OFF`.
  - **Plate Heat Rim**: `2.dp` breathing horizontal gradient along the bottom curve (`0.32f` base alpha).

---

## 9. Layout Principles: "Minimal with a Pinch of Maximal"

Rubidium balances high-contrast, expressive focal points ("the pinch of maximal") against calm, breathable editorial negative space ("minimal"):

1. **One Anchor Plate, Quiet Canvas Below**
   - Every major screen opens with a heavy, full-width `Plate` rounded to `40.dp` at the bottom (`#141311` ink in Paper Light, `#282521` in Paper Dark, or brushed steel in Atomic Rubidium) paired with an oversized `32.sp` or `72.sp` `Bricolage Grotesque` headline.
   - Immediately below the plate, the canvas drops back to quiet, unbordered `paper` (`#F2EFE7` / `#141311`) with generous `24.dp` side margins and `40.dp` vertical gaps between sections.
   - *Example (`NowScreen`)*: The top plate holds the greeting, device headline, and a tactile `56.dp` search bar; below it, `NowVitalsRow` uses four compact `surfaceTonal` tiles (`22.sp` numerals), while `"Continue"` and `"System shortcuts"` sit quietly without extra card chrome.

2. **Flat Rows on Paper vs. Elevated Panels Only for Grouped Telemetry**
   - `ListRow` items (`72.dp` min height) have **no card background** at rest (`Color.Transparent` on `paper`), preventing "card-inside-card" clutter. Visual punch comes solely from the leading `52.dp` `ShapeTile` (a solid saturated cookie/clover/gem/burst icon stamp).
   - `Panel` containers (`surface`, `28.dp` corners, `24.dp` padding) are reserved for genuinely grouped data: `NowAboutDevicePanel`, `SpecGroup` tables in `ModuleScaffold`, or 2-column `ToolTile` grids in `ToolsScreen` and `FilesScreen`.

3. **Strict Hierarchy of Color Saturation**
   - **Maximal moments**: Full-saturation category hues (`cleanHue` `#C6F432`, `filesHue` `#FFC93C`, `appsHue` `#2E5CEE`, `hardwareHue` `#FF6A3D`) are reserved for:
     - `HeroTile` calls-to-action (e.g., `"Full phone checkup"` in `hardwareHue` and `"Used phone check"` in `filesHue` on `ToolsScreen`; `"Attention"` `GlanceTileBase` cards on `NowScreen`).
     - `CleanScreen`'s `cleanHue` plate and full-screen `CleanCelebrationFullScreen` lime takeover (`12` bursting `RubidiumShape` particles + `72.sp` freed counter).
     - Small `ShapeTile` stamps, `8.dp` `SignalDot`s, and `SegBar` fills.
   - **Quiet moments**: Everything else—lists, spec rows, settings cards (`SettingsScreen`), and `FileBrowser` rows—stays neutral (`paper`, `surface`, `well`, `ink`, `muted`) so alerts and actions read instantly.

4. **Floating Pill Island at the Bottom, Clamped Reading Width**
   - Instead of a full-width edge-to-edge bottom navigation bar, `FloatingDockBar` floats `16.dp` above the navigation bar as an ink-colored pill paired with an external `64.dp` `SearchOrb`—leaving `paper` (or living embers/hex lattice) visible around the corners.
   - All scaffolds clamp content to `maxContentWidth = 680.dp`, preserving readable line lengths on tablets and foldables.

---

## 10. Translation Notes for an XML / Views App

To replicate Rubidium faithfully in a traditional Android Views + Material Components XML codebase:

### 10.1 Theme Attributes & Palettes (`attrs.xml`, `themes.xml`, `colors.xml`)
- Define custom theme attributes in `res/values/attrs.xml` rather than relying solely on `colorPrimary`/`colorSurface`:
  - `rbPaper` -> map to `android:colorBackground` / `android:windowBackground`.
  - `rbSurface` -> `colorSurface`; `rbSurfaceTonal` -> `colorSurfaceContainerHigh`; `rbWell` -> `colorSurfaceContainerLowest` / custom track tint.
  - `rbInk` -> `colorOnBackground` / `colorOnSurface`; `rbOnInk` -> `colorOnSecondary`; `rbMuted` -> `colorOnSurfaceVariant` (using the exact RGBA hexes with stepped alpha per pack).
  - `rbSignal` -> `colorPrimary`; `rbOnSignal` -> `colorOnPrimary`; `rbSignalText` -> custom `attr/rbSignalText` (pre-computed text-safe accent hexes for light themes like `#C43C19` in Paper Light).
  - `rbPlate`, `rbOnPlate`, `rbPlateMuted`, `rbDock`, `rbOnDock`, `rbOnDockMuted`, `rbDockSelected`, `rbOnDockSelected`, `rbCleanHue`, `rbFilesHue`, `rbAppsHue`, `rbHardwareHue`, `rbWarn`, `rbDanger`, `rbControlOutline` (`@null` on standard packs, `#09090B` / `#FAFAF5` on Contrast/Voltage).
- Use `Theme.Material3.DayNight.NoActionBar` (or `.Light`/`.Dark` overlays for fixed-polarity packs like Hive) and apply `ThemeOverlay` overlays for each of the 11 packs via `ContextThemeWrapper` or `AppCompatDelegate` / `Activity.setTheme()`.
- Set `<item name="android:windowLightStatusBar">` according to `statusBarIconsDark` (via `WindowInsetsControllerCompat.setAppearanceLightStatusBars`).

### 10.2 Typography (`res/font/` & `styles.xml`)
- Add `bricolage_grotesque.ttf` (`fontWeight="800"`) and `geist.ttf` (`fontWeight="500"`) font-family XML descriptors in `res/font/`.
- Create `TextAppearance.Rubidium.*` styles:
  - `Display` (`72sp`, `lineHeight="76sp"`, `letterSpacing="-0.0278"` [`-2/72`], `fontFeatureSettings="tnum"`), `Title` (`32sp` / `36sp`, `-0.025`), `NumeralCompact` (`22sp` / `26sp`, `-0.018`), `PanelTitle` (`16sp` / `22sp`, `-0.0125`), `Body` (`16sp` / `22sp`), `Label` (`12sp` / `16sp`).
- Map them to `textAppearanceDisplayLarge`, `textAppearanceHeadlineLarge`, `textAppearanceTitleMedium`, `textAppearanceBodyLarge`, `textAppearanceLabelMedium` in the base theme.

### 10.3 Shapes & Components
- **Panels & Dialogs**: Use `ShapeAppearanceOverlay` with `cornerFamily="rounded"` and `cornerSize="28dp"` (`panel`), `16dp` (`inner`), `12dp` (`chip`), `32dp` top corners (`sheetTop`), `50%` (`pill`/`dock`).
- **Top `Plate`**: Custom `LinearLayout` / `ConstraintLayout` inside `AppBarLayout` (or pinned header `ViewGroup` above `RecyclerView` with `clipToPadding="false"` and top padding equal to expanded plate height + `16dp`). Give it a `MaterialShapeDrawable` with `topLeft=0dp`, `topRight=0dp`, `bottomLeft=40dp`, `bottomRight=40dp`, and handle `ViewCompat.setOnApplyWindowInsetsListener` for `WindowInsetsCompat.Type.statusBars()`. On `RecyclerView.OnScrollListener`, toggle collapsed state when `computeVerticalScrollOffset() > 24` px and transition title `TextAppearance` (`32sp` -> `16sp`) with `150ms` `FastOutSlowInInterpolator` / `PathInterpolator(0.2f, 0f, 0f, 1f)`.
- **`Panel` / `HeroTile` / `ToolTile`**: `MaterialCardView` with `cardElevation="0dp"`, `strokeWidth="0dp"` (`2dp` in Contrast/Voltage), `cardCornerRadius="28dp"`, `contentPadding="24dp"` (or `16dp`), `cardBackgroundColor="?attr/rbSurface"` (or hue).
- **`InkButton`**: `MaterialButton` (`Widget.Material3.Button.UnelevatedButton`) with `cornerRadius="999dp"`, `minHeight="56dp"`, `insetTop="0dp"`, `insetBottom="0dp"`, `elevation="0dp"`, `stateListAnimator="@null"` (replace with custom touch listener using `SpringAnimation` to `0.96f` scale, or `translationX/Y = +4dp` in Voltage).
- **`Chip` & `Segmented`**: `Chip` (`chipCornerRadius="12dp"`, `minHeight="48dp"`, `chipStrokeWidth="0dp"` or `2dp` in Contrast). For `Segmented`, use a horizontal `LinearLayout` with `12dp` `rbWell` background (`4dp` padding) and `weight="1"` `TextView` children (`12dp` active `rbInk` drawable).
- **`InkSwitch` & `InkSlider`**: Custom `View` (or `MaterialSwitch` / `Slider` with custom `TrackDrawable` & `ThumbDrawable`) sized `60dp × 36dp` (`28dp` thumb) and `16dp` slider track (`28dp` thumb), drawing dual-offset `8dp`-blur inset/raised `Paint.setShadowLayer` on software/hardware-accelerated `Canvas` (`LAYER_TYPE_SOFTWARE` or `RenderEffect` on API 31+ if needed for `ShadowLayer` compatibility, or two offset radial/linear gradient `Drawable`s for pure hardware acceleration).
- **`ShapeTile`**: Custom `View` or `ShapeableImageView` backed by `androidx.graphics.shapes.RoundedPolygon` + `Morph` (`androidx.graphics:graphics-shapes:1.0.1` works directly in Views via `Morph.toPath(progress, android.graphics.Path)` and `canvas.clipPath()`).
- **`Dock` + `SearchOrb`**: Custom `FrameLayout` (`72dp` height, `16dp` margin, `12dp` gap to `64dp` circular `ImageButton` `SearchOrb`). Draw the `56dp`-tall capsule pill in `dispatchDraw()` or as a child `View` driven by two `SpringAnimation`s (`stiffness=700, damping=0.75` for leading edge; `stiffness=380, damping=0.85` for trailing edge), subtracting up to `3dp` height while `|right - left| > 1` slot.
- **Dialogs & Sheets**: `MaterialAlertDialogBuilder` with custom `shapeAppearanceOverlay` (`28dp`), `backgroundTint="?attr/rbSurface"`, and `InkButton` positive/negative buttons. `BottomSheetDialog` with `32dp` top corners, `backgroundTint="?attr/rbSurface"`, `elevation="0dp"`, and a `40dp × 4dp` rounded drag handle `View`.
- **`SegBar`**: Custom lightweight `View` drawing rounded `4dp` rectangles (`colors.well` track + solid segment fills with `2dp` gaps).
- **Ambient Shaders (API 33+)**: Create `RuntimeShader(HIVE_AGSL / ATOMIC_RUBIDIUM_AGSL / RUBIDIUM_FLAME_AGSL)` on a root `View`, update uniforms in `onDraw()` driven by a `Choreographer.FrameCallback` throttled to `30 fps` (`15 fps` reduced), and draw with `canvas.drawPaint(paint)`.

---

## 11. Avoid List

Patterns explicitly rejected, replaced, or banned by Rubidium's design system and static audit rules (`ContractAuditTest.kt`, `InkDataViz.kt`, `InkModifiers.kt`, `ExpressiveShapes.kt`):

1. **Purple gradient progress bars (and starter Material purple)**
   - *Avoid*: Multi-stop purple/violet gradients on progress bars or leftover Material template purple (`#6650a4` / `#BB86FC` / `#D0BCFF` in unused `com.example.ui.theme` and `res/values/colors.xml`).
   - *Use instead*: Flat, solid-color `SegBar` (`14.dp`–`16.dp` tall, `4.dp` corner radius, `2.dp` gaps between segments) over a quiet `colors.well` track.
2. **Rectangular glow halos**
   - *Avoid*: Unclipped rectangular drop shadows or rectangular ambient halos around pills, docks, or tiles.
   - *Use instead*: `dockShadow` and Hive's amber glow (`24.dp` blur) explicitly use `drawRoundRect(..., r, r)` / `CircleShape` / `clipPath` matching the component's pill or polygon silhouette; standard `Panel`s use zero glow and zero drop shadow.
3. **Thin, outlined, cheap-looking styling**
   - *Avoid*: `1.dp` hairline borders around every card, button, and chip on normal themes (which looks noisy and fragile).
   - *Use instead*: Standard packs, `Hive`, `Atomic Rubidium`, `Rubidium Flame`, and `Mellow` set `controlOutline = null` and separate layers via tonal contrast (`paper` vs `surface` vs `surfaceTonal`) plus soft `tactileRaised` highlights. Outlines appear **only** in the 7:1 `Contrast` (Voltage) pack as bold **`2.dp`** high-contrast borders (`#09090B` / `#FAFAF5`) or `3.dp` signal focus rings.
4. **Oversized sharp hexagons**
   - *Avoid*: Giant, razor-sharp 6-sided polygons used as full-width cards, buttons, or heavy decorative stamps.
   - *Use instead*: `ExpressiveShapes` restricts hexagons to `40.dp`–`64.dp` `ShapeTile`s (`28.dp` thumbs/dots) with generous `CornerRounding(0.22f)` (morphing to `circle(6)` on press), while `Hive`'s background comb lattice uses small `28.dp`-radius `1.dp` hairlines capped at `<= 0.12f` alpha behind list text.
5. **Layout & UX anti-patterns enforced by static audit (`ContractAuditTest`)**
   - *Banned in `com.shabab.rubidium`*: `.offset(...)` / `.absoluteOffset(...)` (use `graphicsLayer { translationX/Y }` instead), `.verticalScroll(...)` (use `LazyColumn` / `LazyVerticalGrid`), `IntrinsicSize.Max` (use `IntrinsicSize.Min`), and fake-utility copy (`"RAM clean"`, `"boost RAM"`, `"free RAM"`, `"memory boost"`, `"speed boost"`).
