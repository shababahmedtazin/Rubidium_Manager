# Shizuku notes (W11.1 STEP 0)

Read 2026-12-06 from the CURRENT sources — do not trust these versions
from memory; re-check Maven Central before bumping.

Sources:
- `RikkaApps/Shizuku-API` master, cloned 2026-12-06 (README, `manifest.gradle`,
  `api/src/main/java/rikka/shizuku/Shizuku.java`,
  `provider/src/main/java/rikka/shizuku/ShizukuProvider.java`, demo app)
- Maven Central metadata for `dev.rikka.shizuku:api` and `:provider`
  (https://repo.maven.apache.org/maven2/dev/rikka/shizuku/api/maven-metadata.xml)
- `RikkaApps/Shizuku` master README + user manual
  https://shizuku.rikka.app/guide/setup/ (crawled 2026-12-06)

## Dependency coordinates (published, verified)

Maven Central latest published version: **13.1.5** (both artifacts).

```kotlin
// gradle/libs.versions.toml
shizuku = "13.1.5"
dev-rikka-shizuku-api = { group = "dev.rikka.shizuku", name = "api", version.ref = "shizuku" }
dev-rikka-shizuku-provider = { group = "dev.rikka.shizuku", name = "provider", version.ref = "shizuku" }
```

```kotlin
// app/build.gradle.kts
implementation(libs.dev.rikka.shizuku.api)
implementation(libs.dev.rikka.shizuku.provider) // only if supporting Shizuku (we do)
```

WARNING: the Shizuku-API master `manifest.gradle` says 13.1.6, but 13.1.6
is NOT published on Maven Central yet (changelog also tops at 13.1.5).
Use 13.1.5 until Maven Central shows a newer release.

## ShizukuProvider (manifest)

Exact entry from the Shizuku-API README / demo manifest:

```xml
<provider
    android:name="rikka.shizuku.ShizukuProvider"
    android:authorities="${applicationId}.shizuku"
    android:multiprocess="false"
    android:enabled="true"
    android:exported="true"
    android:permission="android.permission.INTERACT_ACROSS_USERS_FULL" />
```

The `android:permission` protects the provider from normal apps.
Starting from v12.1.0, Sui is initialized automatically in
`ShizukuProvider`; opt out with
`ShizukuProvider.disableAutomaticSuiInitialization()` before `onCreate()`
(we do NOT opt out — Sui users must not be confused).
For multi-process apps, call `ShizukuProvider.enableMultiProcessSupport()`
in every process that needs the API. Rubidium is single-process, so this
is not needed; `ShizukuProvider.requestBinderForNonProviderProcess()`
is only for non-provider processes.

Package visibility (already in our manifest since Slice 0):

```xml
<queries>
    <package android:name="moe.shizuku.privileged.api" />
</queries>
```

## The API_V23 permission (manifest)

`moe.shizuku.manager.permission.API_V23` is a `dangerous` permission
**declared by the Shizuku manager app itself**. Third-party apps must
declare it:

```xml
<uses-permission android:name="moe.shizuku.manager.permission.API_V23" />
```

Why: the manager's `AuthorizationManager` only lists apps whose
`requestedPermissions` contain `API_V23`, and grants/revokes it as the
Shizuku authorization for that app (`ShizukuSystemApis.grantRuntimePermission`
/ `revokeRuntimePermission`). An app that does not declare it never
appears in Shizuku's authorization list and can never be granted.
Constant: `ShizukuProvider.PERMISSION`
(`rikka.shizuku.ShizukuProvider`, line 77).

## Permission request flow (runtime-permission style)

```kotlin
Shizuku.addRequestPermissionResultListener(listener)   // + remove on destroy
// listener: OnRequestPermissionResultListener(requestCode, grantResult)

if (Shizuku.isPreV11()) {
    // Pre-v11 is unsupported — show "not supported"
} else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
    // Granted
} else if (Shizuku.shouldShowRequestPermissionRationale()) {
    // User chose "Deny and don't ask again"
} else {
    Shizuku.requestPermission(requestCode) // shows the Shizuku dialog
}
```

`Shizuku` methods throw `IllegalStateException` when the binder is not
alive — only call them after a binder is received (see listeners below).
Since v11, failures throw `RuntimeException`, not `RemoteException`.

## Binder lifecycle listeners

```kotlin
Shizuku.addBinderReceivedListener(listener)            // + Sticky variant
Shizuku.addBinderDeadListener(listener)                // binder died (Shizuku stopped)
Shizuku.addRequestPermissionResultListener(listener)
// Each has an optional Handler parameter (since 13.1.0) choosing the callback thread.
// Always remove the matching listener when the screen goes away.
Shizuku.pingBinder(): Boolean                          // is the binder alive right now
```

## Identity: uid and version

- `Shizuku.getUid()`: `0` = root, `2000` = shell (ADB). Throws
  `IllegalStateException` before the binder is received; returns `-1`
  on pre-v11 without permission.
- `Shizuku.getVersion()`: remote service (server) version.
  `Shizuku.getLatestServiceVersion()`: 13 for this library release.
- `Shizuku.isPreV11()`: true when the server is below v11.
- `Shizuku.getSELinuxContext()`: `u:r:shell:s0` for ADB.

## Minimum Shizuku app version

**Server API v11+** (`isPreV11() == false`). Pre-v11 support was dropped
in API 12.1.0: `UserService` was added in v11 and is stable since v12,
and >95% of Shizuku users are on v11+ per Google Play statistics in the
README. The Shizuku app itself requires Android 6.0+. If the server is
pre-v11, show "not supported" — do not attempt to use the API.

## Why Shizuku.newProcess is NOT usable

From the 13.1.1 changelog: "Prepare to remove `Shizuku#newProcess`,
developers should have to use `UserService` instead" (announced two
years earlier). Reasons, from the README/changelog:

1. It communicates in **plain text** — inefficient and unreliable
   (the same class of problem as parsing `pm` output by hand).
2. It has **no tty support** — an interactive shell is impossible
   (the `rish` project covers that use case instead).
3. `UserService` **replaces it in all cases**: it runs the app's own
   code in a privileged process, which is strictly more powerful than
   executing a command string.

Rubidium therefore never calls `newProcess`. Every privileged action
goes through `bindUserService` + the allow-listed `AllowedCommand`
sealed class (W11.1).

## How bindUserService works

```kotlin
val args = Shizuku.UserServiceArgs(
    ComponentName(context.packageName, ShizukuUserService::class.java.name)
)
    .daemon(false)
    .tag("rubidium-power")          // explicit: class name is unstable after R8
    .version(BuildConfig.VERSION_CODE)
    .debuggable(BuildConfig.DEBUG)
    .processNameSuffix("power")
Shizuku.bindUserService(args, connection)   // ServiceConnection: onServiceConnected / onServiceDisconnected
Shizuku.unbindUserService(args, connection, remove = true)
Shizuku.peekUserService(args, connection)   // check if the service is running
```

- The service class must implement `IBinder` — in practice it extends
  the AIDL-generated `Stub` (e.g. `IPrivilegedShell.Stub`).
- The service runs in a **different process** as root (uid 0) or shell
  (uid 2000). It is NOT a normal Android app process: a `Context` is
  available (constructor with a `Context` parameter exists since v13,
  annotate it `@Keep`; the default constructor is always required),
  but many APIs do not work there (`registerReceiver`,
  `getContentResolver`, …). There are **no non-SDK restrictions** in
  the user-service process.
- `tag` identifies the service: if unset, the class name is used, which
  is unstable after ProGuard/R8 — always set an explicit tag.
- If `version` mismatches a running service, a new one starts and the
  old one's `destroy()` is called.
- `unbindUserService` does **NOT kill the user-service process**.
  Implement the reserved `destroy()` method in the AIDL
  (`void destroy() = 16777114;` — transaction code 16777115 on the
  server side) and call `System.exit(0)` there. The demo's
  `UserService.destroy()` does exactly this.
- `daemon(true)` keeps the service running after unbind; we use
  `daemon(false)` and bind only while a Power screen is visible.
- Demo reference: `demo/src/main/java/rikka/shizuku/demo/DemoActivity.java`
  (`bindUserService` / `unbindUserService`, permission check first) and
  `demo/src/main/java/rikka/shizuku/demo/service/UserService.java`.

## Starting Shizuku (for the setup sheet — official user manual)

Download: https://shizuku.rikka.app/download/ (also GitHub
`RikkaApps/Shizuku` releases and Google Play).

- **With root:** start directly in the Shizuku app.
- **Via wireless debugging (Android 11+):** enable Developer options →
  USB debugging → Wireless debugging → in Shizuku tap Pairing, enter
  the 6-digit code from "Pair device with pairing code". Pairing is
  once; **after every reboot the start steps must be repeated** (system
  limitation). If start fails, toggle wireless debugging off/on.
- **By computer (Android 10 and below, or any version):** enable USB
  debugging, `adb devices`, allow the prompt, then (Shizuku v11.2.0+):

  ```
  adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh
  ```

- Shizuku randomly stops: allow it to run in the background; do not
  disable USB debugging / Developer options; on Android 11+ enable
  "Disable adb authorization timeout".

## What ADB (shell) can and cannot do

Privilege is the shell uid's Android permissions (see the AOSP Shell
`AndroidManifest.xml` linked in the README) plus uid/capabilities/
SELinux in Linux. Shell **cannot** read other apps' private data
(`/data/user/0/<package>`). Root (uid 0) can. Rubidium treats uid 2000
and uid 0 the same for its allow-listed commands — no command in the
allow-list needs root-only access, and nothing in W11 touches
`/data/user/0/<package>` or system partitions.

## R8 / ProGuard notes

- Always set an explicit `UserServiceArgs.tag` (class name is unstable
  after obfuscation).
- `@Keep` the `Context` constructor of the user service.
- The `provider` artifact ships `consumer-rules.pro` (applied
  automatically).

## Desugaring

Required only if minSdk is 23 (API 13.1.0 changelog). Rubidium
`minSdk = 31`, so no desugaring is needed for Shizuku.
