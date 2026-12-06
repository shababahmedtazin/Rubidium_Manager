# Device art — how to add a phone image

W10.5. The Home Device info panel and the About Device screen show a
picture of the phone when one is available, and the drawn procedural
art otherwise. There are two ways to get a picture in: bundle it in
the app (for a model you ship art for) or add your own photo on the
phone (for your own phone only).

No image in this repo is downloaded or scraped. Do NOT copy a photo
from GSMArena or any other site — only use an image you have the
right to ship: the manufacturer's press kit, or a photo you took
yourself, or a CC-licensed image with its attribution kept.

## Option A — your own photos, on the phone (no rebuild)

1. On Home, open the Device info panel.
2. Tap **Front photo**, pick a photo of the phone's front from the
   Photo Picker. Tap **Back photo** for the back.
3. The photo is **copied** into the app's private folder
   (`filesDir/device_art/<slug>_front.webp` /
   `<slug>_back.webp`, e.g. `a069_front.webp`) — the original file is
   not referenced, so the picture survives after the picker
   permission expires. It is downscaled to at most 1200 px on its
   longest side and stored as WebP.
4. The new photo appears on Home and on About Device right away, and
   survives app restarts. If both front and back exist, a small
   Front / Back toggle appears under the picture.
5. **Reset** (in the same row) deletes both photos; the drawn
   procedural art comes back.

Tips: a straight-on photo on a plain background works best. The
panel is ~220 dp tall and roughly 1:2 wide:tall, so a portrait
photo fills it best; anything else is letterboxed (Fit), never
cropped.

## Option B — bundle an image in the app (rebuild needed)

### 1. Prepare the files

- Format: **WebP** (transparent background if the render has one;
  a photo on a plain background is fine as opaque WebP).
- Two files per phone: front and back.
- Size: longest side **1200 px or less** (the panel decodes at its
  own size anyway, but shipping a 4000 px file wastes APK size).
- Aspect: **1:2** (width:height), e.g. 600 × 1200 px. The panel is
  ~114 dp wide × 220 dp tall; other aspects are letterboxed, not
  cropped.

### 2. Name the files

```
app/src/main/assets/device_art/<slug>_front.webp
app/src/main/assets/device_art/<slug>_back.webp
```

`<slug>` is the lowercased model code with non-alphanumerics as `_`:
`A069` → `a069`, `SM-S928B` → `sm_s928b`, `Pixel 8` →
`pixel_8`. (Same rule as `DeviceArtCatalog.normalizeModel`.)

### 3. Add the catalog entry

`app/src/main/assets/devices.json` is a top-level JSON array. Add
one object per phone:

```json
{
  "models": ["A069"],
  "marketingName": "Nothing Phone (4a)",
  "brand": "Nothing",
  "front": "device_art/a069_front.webp",
  "back": "device_art/a069_back.webp",
  "source": "Nothing press kit",
  "license": "© Nothing — press-kit use",
  "attribution": "Image © Nothing",
  "verified": true
}
```

Rules:

- `models`: every model code the entry covers (usually one).
  Lookup is case-insensitive.
- `marketingName`: the name shown in About / Settings, e.g.
  "Nothing Phone (4a)". Used as the fallback match when the model
  code is unknown.
- `front` / `back`: asset-relative paths under `assets/`, or `null`
  when that side has no image. A side with `null` (or a missing
  file) falls back per-side: the other side still shows, and a phone
  with no images at all shows the procedural art. The loader never
  crashes on a missing file.
- `source` / `license` / `attribution`: where the image came from,
  under what licence, and the credit line. These are shown verbatim
  in Settings → About → Licenses & data sources. Never leave them
  blank for a bundled image.
- `verified`: `true` only when the image is confirmed legal to ship
  (press kit or a licence you checked). The shipped A069 entry is
  `"verified": false` with both images `null` — it is a placeholder
  until a legal image is added.

### 4. Rebuild and check

Rebuild the app, open Home → Device info and About Device: the
bundled picture should show. If the procedural art still shows,
check logcat for the asset path (a wrong filename is the usual
cause) and that the entry's `models` contains the phone's
`Build.MODEL`.

## How the lookup works (for debugging)

Priority per side, front and back independently:

1. Your own photo in `filesDir/device_art/<slug>_<side>.webp`
2. Bundled asset from `devices.json` (`front` / `back`)
3. Procedural art (drawn, uses the real camera count)

Model matching: exact model code first (`Build.MODEL`, or the code
in parentheses of "Nothing Phone (4a) (A069)"), then marketing-name
match, then procedural. Images are decoded with `ImageDecoder`
downsampled to the panel size, on a background thread, cached in a
6 MB LRU (`DeviceArtResolver`).

## Current catalog

| Model | Marketing name | Images | Verified |
|---|---|---|---|
| A069 | Nothing Phone (4a) | none yet | No |
