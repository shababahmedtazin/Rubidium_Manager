# Rubidium — CORE CONTEXT (upload first, always)
Snapshot: 2026-11-28. Pair with `rubidium_context_detail.md` (full feature/screen/backend spec). Together they describe a finished FRONT END (UI + themes, mostly fake data) that now needs the WHOLE BACKEND.

## 0. Your job in this chat (instructions for Claude)
The user (Shabab) wants **prompts to build the backend** of Rubidium: replace every Fake* data source with real Android code, module by module, so each existing screen shows real values. You write the prompts; **Google Antigravity (Gemini 4 Hydrogen, Planning mode)** executes them in a local Android project with the user's phone on adb.
- Use the detail file's per-feature "BACKEND" lines, permission matrix, limits and slice plan (W0–W11). Do not redesign the UI.
- Output prompts as copy-paste markdown in the **/plan-slice template** (below). One slice per prompt; each ends with explicit on-device acceptance checks. Keep prompts compact but concrete (APIs, permissions, fallbacks, files, checks).
- Be honest about Android limits (IMEI blocked, own MAC hidden, /proc/stat blocked, etc.). Prefer Availability states over faking.
- Answer concisely (user is a student on the free Claude plan): lead with the answer, ask at most one question, put long outputs in .md files, don't repeat the context back.
- Search for time-sensitive facts (APIs, quotas, prices) before asserting them.

## 1. User
Shabab, Dhaka (Bangladesh), student, vibe coder (directs AI, doesn't hand-code). Phone: **Nothing Phone (4a)** (test device). Wants: UX-first, token-efficient, researched answers, no fluff.
**Prompt rules for AI coding tools:** tell the tool to edit the codebase directly and reply ONLY with a changelog (never print code); very detailed, ONE task at a time, copy-paste markdown.

## 2. The app
**Rubidium** (`com.shabab.rubidium`): native Android (Kotlin, Jetpack Compose, MVVM, StateFlow, DataStore, Navigation Compose; minSdk 31, targetSdk 35). "Manage the whole device from one spot": CPU-Z / Device Info HW–class Hardware Lab (19 modules) + hardware & used-phone test suite + file manager/cleaner/duplicates/screenshots + app manager/audits/backup + battery suite (stats, always-on notification, alarms, health, water test) + utilities (compass, level, lux, charger tester…) + power-user tools (special-access audit, sideload audit, getprop diff, APK inspector, Shizuku power mode) + device identity & IMEI helper + reports. Name = element 37 (Rb): soft silvery-white metal, reddish-violet flame, Latin "deepest red".

## 3. State (front end)
- Built in Google AI Studio over many prompt packs; user approved the design ("Ink & Signal") and all themes. Tabs: **Home, Tools, Files, Apps** + SearchOrb. Data layer = interfaces in `data/` with `Fake*` implementations; only **device identity** (Build/getprop/StatFs/ActivityManager/battery broadcast) and some **self-contained tests** were specified as real.
- ✅ = user confirmed built; ❓ = prompts delivered, NOT confirmed (verify by code search first). Statuses are inline in the detail file. ❓ groups: parity G1–G3, tests T1–T5, Phone Doctor P1–P6, Home v2 H1–H8, power tools N1–N6, battery/water/polish (AP1, BM1–4, WT1–2, RG, P2–P7).
- Exact class/route names may differ from the detail file: the first step of every slice must let Antigravity read the actual interfaces (/plan-slice does this).

## 4. Backend platform and process (decided)
- **One platform: Google Antigravity + Gemini 4 Hydrogen**, Planning mode, terminal policy Auto + deny list (`rm -rf`, force-push). Android Studio installed only for SDK/adb. User doesn't mind quota delays.
- Left AI Studio for wiring (sandbox timeouts DEADLINE_EXCEEDED; no real hardware) and left Kilo Auto Free (rotating weak free models, may log prompts).
- Project files already delivered (in `rubidium-antigravity-files.zip`): `AGENTS.md`, `.agents/rules/android-reality.md`, `.agents/workflows/plan-slice.md`, `.agents/workflows/verify-on-device.md`, `.antigravityignore`, `docs/prompts/{00-slice-template,W0-capability-probe,W1-battery}.md`.
- **AGENTS.md rules:** plan first and wait for approval; never edit composables except to bind state; implement SAME interfaces in `data/real/` registered in a service locator (keep Fakes for previews + "Simulate availability" dev option); one git branch per slice, commit only when verified; no repo-wide refactors; every capability returns `Availability {Available, NeedsPermission(type), Limited(reason), Unsupported}`, never crash; system I/O on IO dispatcher; sensors/receivers/audio only while visible; live flows `stateIn(WhileSubscribed(5000))`; charts capped 120 points; permissions only from existing explainer screens; IMEI/serials encrypted, never logged; probe unknown APIs on the phone first (docs/capabilities.json). **Done =** build passes + installs + real values on phone + clean logcat + acceptance checks + JVM unit tests for pure logic + evidence (logcat + screenshot); fail twice → write docs/blockers.md and stop.
- **/plan-slice template:**
```
/plan-slice
Slice: <id and name>. Replace <Fake classes> with real implementations of the same interfaces.
Bind only these screens/routes: <list>.
Respect: AGENTS.md, android-reality rule and docs/capabilities.json.
Acceptance checks on my phone: <3–6 concrete checks>.
Out of scope: <list>.
```
then: `Implement the approved plan, then run /verify-on-device and show the evidence.`
- Slice order: **W0** capability probe + service locator + PermissionManager → **W1** Battery → **W2** System/Memory/Storage/Mounts → **W3** CPU/Thermal/Performance → **W4** Sensors/Display + tests that use them → **W5** Camera/Codecs/DRM/Audio → **W6** Wi-Fi/BT/Network&SIM/Location/USB → **W7** Apps + audits → **W8** Files/Clean/Duplicates/Screenshots → **W9** background services (battery notification, alarms, data usage, suggestions inputs) → **W10** reports/backup/Buyer's report/IMEI lookups/spec check data → **W11** Power mode (Shizuku, optional). W0 and W1 prompts already exist.

## 5. Key product rules (must survive backend work)
No fake "boost"/RAM cleaning; destructive = confirm → trash → Undo; label estimates "Estimated"/"Limited"; IMEI can't be read by apps (Android 10+) → user-entered, Keystore-encrypted, masked with eye toggle, tap/long-press copies (sensitive clip, cleared after 60 s), excluded from reports/backups unless opted in; Home suggestions are simple on-device rules, explainable and snoozable; living-theme effects must stay under their budgets and pause when not visible.

## 6. Open items
Phone image catalog for Device info (own devices.json + images; GSMArena has no public API), real IMEI lookups (free TAC API key; Bangladesh NEIR SMS `KYD <IMEI>` to 16002 / `*16161#` / neir.btrc.gov.bd; optional BYO paid blacklist key), Nothing OS version keys unverified (use detection debug dump), app logo/launcher icon (brief at end of detail file), water-test thresholds need tuning on real phones.
