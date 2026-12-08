package com.shabab.rubidium.data.fake

import com.shabab.rubidium.data.model.AppComponentEntry
import com.shabab.rubidium.data.model.AppComponentsInfo
import com.shabab.rubidium.data.model.AppPermissionEntry
import com.shabab.rubidium.data.model.AppPermissionRisk
import com.shabab.rubidium.data.model.AppRecord
import com.shabab.rubidium.data.model.AppSigningInfo
import kotlin.math.sin

internal object FakeAppSeedCatalog {

    private data class SeedSpec(
        val pkg: String,
        val name: String,
        val ver: String,
        val system: Boolean,
        val recentUpdate: Boolean,
        val daysSinceUsed: Int,
        val apkMb: Int,
        val dataMb: Int,
        val cacheMb: Int,
        val batteryPct: Float,
        val fgFrac: Float,
        val wifiMb: Float,
        val mobileMb: Float,
        val minSdk: Int = 26,
        val targetSdk: Int = 35,
        val installer: String = if (system) "System Preload" else "Google Play Store",
        val debuggable: Boolean = false
    )

    fun buildSeedApps(): List<AppRecord> {
        val now = 1742000000000L
        val day = 86_400_000L
        val hour = 3_600_000L
        val mb = 1024L * 1024L

        val specs = listOf(
            // 64 User apps
            SeedSpec("org.thoughtcrime.securesms", "Signal", "7.34.2", false, true, 0, 128, 840, 194, 14.8f, 0.72f, 640f, 185f, 26, 35, "Google Play Store"),
            SeedSpec("com.spotify.music", "Spotify", "9.0.18", false, true, 0, 146, 2140, 612, 18.4f, 0.36f, 1420f, 390f, 26, 35, "Google Play Store"),
            SeedSpec("org.mozilla.fenix", "Firefox Nightly", "137.0a1", false, true, 0, 184, 520, 448, 16.2f, 0.84f, 1680f, 410f, 26, 36, "Obtainium"),
            SeedSpec("md.obsidian", "Obsidian", "1.7.7", false, false, 0, 96, 310, 82, 4.1f, 0.91f, 118f, 22f, 28, 34, "Google Play Store"),
            SeedSpec("com.google.android.youtube", "YouTube", "20.08.35", false, true, 0, 192, 680, 920, 22.6f, 0.88f, 3240f, 620f, 28, 35, "Google Play Store"),
            SeedSpec("com.discord", "Discord", "268.14", false, false, 0, 158, 440, 385, 11.4f, 0.62f, 890f, 240f, 26, 35, "Google Play Store"),
            SeedSpec("org.videolan.vlc", "VLC Player", "3.6.3", false, false, 1, 78, 120, 64, 6.2f, 0.94f, 95f, 8f, 24, 34, "F-Droid"),
            SeedSpec("com.whatsapp", "WhatsApp", "2.25.6", false, true, 0, 118, 3420, 410, 13.9f, 0.54f, 1120f, 310f, 24, 35, "Google Play Store"),
            SeedSpec("org.telegram.messenger", "Telegram", "11.8.0", false, false, 1, 132, 1860, 540, 9.7f, 0.58f, 1340f, 290f, 24, 35, "Direct APK"),
            SeedSpec("ch.protonmail.android", "Proton Mail", "4.7.1", false, false, 0, 84, 190, 56, 2.8f, 0.65f, 68f, 19f, 28, 35, "Obtainium"),
            SeedSpec("com.instagram.android", "Instagram", "371.0.0", false, true, 0, 168, 920, 780, 19.5f, 0.78f, 2150f, 740f, 28, 35, "Google Play Store"),
            SeedSpec("com.google.android.apps.maps", "Maps", "25.09.02", false, false, 1, 174, 480, 390, 10.6f, 0.76f, 410f, 195f, 29, 36, "Google Play Store"),
            SeedSpec("com.strava", "Strava", "398.4", false, false, 2, 112, 145, 74, 8.9f, 0.41f, 84f, 42f, 26, 34, "Google Play Store"),
            SeedSpec("com.duolingo", "Duolingo", "6.19.2", false, true, 0, 98, 220, 92, 5.4f, 0.89f, 145f, 38f, 26, 35, "Google Play Store"),
            SeedSpec("au.com.shiftyjelly.pocketcasts", "Pocket Casts", "7.83", false, false, 1, 64, 1480, 188, 7.1f, 0.28f, 860f, 120f, 26, 35, "Google Play Store"),
            SeedSpec("com.termux", "Termux", "0.118.1", false, false, 0, 108, 1240, 112, 3.9f, 0.86f, 320f, 14f, 24, 28, "F-Droid", debuggable = true),
            SeedSpec("com.nutomic.syncthingandroid", "Syncthing", "1.28.1", false, false, 2, 42, 68, 28, 6.8f, 0.19f, 940f, 12f, 24, 33, "F-Droid", debuggable = true),
            SeedSpec("com.onepassword.android", "1Password", "8.10.62", false, false, 0, 92, 110, 24, 1.4f, 0.92f, 28f, 6f, 29, 35, "Google Play Store"),
            SeedSpec("com.reddit.frontpage", "Reddit", "2025.09.1", false, false, 1, 142, 310, 490, 12.2f, 0.83f, 1290f, 360f, 28, 35, "Google Play Store"),
            SeedSpec("com.audible.application", "Audible", "3.94.0", false, false, 34, 88, 1940, 120, 0.4f, 0.30f, 18f, 2f, 28, 34, "Google Play Store"),
            SeedSpec("com.valvesoftware.steamlink", "Steam Link", "1.3.14", false, false, 41, 76, 48, 32, 0.2f, 0.95f, 12f, 0f, 26, 33, "Google Play Store"),
            SeedSpec("com.retroarch.aarch64", "RetroArch", "1.20.0", false, false, 38, 246, 2680, 94, 0.6f, 0.96f, 14f, 0f, 24, 31, "Obtainium"),
            SeedSpec("com.chess", "Chess", "4.7.12", false, false, 4, 116, 165, 86, 4.3f, 0.90f, 76f, 24f, 26, 34, "Google Play Store"),
            SeedSpec("com.adobe.lrmobile", "Lightroom", "10.2.1", false, false, 12, 264, 1820, 430, 5.1f, 0.85f, 340f, 45f, 29, 35, "Google Play Store"),
            SeedSpec("com.Slack", "Slack", "25.03.10", false, true, 0, 136, 380, 265, 7.6f, 0.60f, 310f, 88f, 29, 35, "Google Play Store"),
            SeedSpec("notion.id", "Notion", "0.6.24", false, false, 3, 86, 290, 148, 3.2f, 0.82f, 162f, 44f, 28, 34, "Google Play Store"),
            SeedSpec("org.kde.krita", "Krita", "5.2.9", false, false, 47, 298, 940, 110, 0.3f, 0.98f, 6f, 0f, 24, 33, "F-Droid"),
            SeedSpec("com.flightradar24.android", "FlightRadar", "9.28.0", false, false, 53, 94, 210, 76, 0.2f, 0.74f, 9f, 3f, 26, 34, "Google Play Store"),
            SeedSpec("com.github.android", "GitHub", "1.182.0", false, true, 0, 68, 140, 62, 3.6f, 0.87f, 210f, 48f, 28, 35, "Google Play Store"),
            SeedSpec("app.revanced.manager", "ReVanced Manager", "1.24.0", false, false, 5, 38, 42, 18, 0.8f, 0.91f, 34f, 4f, 26, 34, "Obtainium"),
            SeedSpec("dev.imranr.obtainium", "Obtainium", "1.1.45", false, true, 1, 32, 28, 14, 1.1f, 0.45f, 185f, 16f, 26, 35, "Obtainium"),
            SeedSpec("org.fdroid.fdroid", "F-Droid", "1.21.1", false, false, 2, 24, 64, 96, 1.2f, 0.68f, 164f, 8f, 24, 34, "Direct APK"),
            SeedSpec("eu.siacs.conversations", "Conversations", "2.16.4", false, false, 6, 18, 86, 22, 1.7f, 0.24f, 42f, 11f, 26, 34, "F-Droid"),
            SeedSpec("com.bitwarden.authenticator", "Bitwarden Auth", "2025.2.0", false, true, 0, 26, 16, 6, 0.5f, 0.95f, 2f, 0f, 28, 35, "Google Play Store"),
            SeedSpec("com.x8bit.bitwarden", "Bitwarden", "2025.2.2", false, true, 0, 54, 48, 14, 1.3f, 0.88f, 22f, 6f, 28, 35, "Google Play Store"),
            SeedSpec("org.wikipedia", "Wikipedia", "2.7.5051", false, false, 3, 44, 145, 78, 1.6f, 0.92f, 112f, 18f, 24, 34, "Google Play Store"),
            SeedSpec("org.fossify.gallery", "Fossify Gallery", "1.5.2", false, false, 1, 22, 34, 88, 1.4f, 0.97f, 0f, 0f, 26, 35, "F-Droid"),
            SeedSpec("com.simplemobiletools.notes.pro", "Simple Notes", "6.18.0", false, false, 4, 14, 24, 4, 0.4f, 0.98f, 0f, 0f, 24, 33, "F-Droid"),
            SeedSpec("it.feio.android.omninotes", "Omni Notes", "6.3.1", false, false, 19, 28, 62, 12, 0.3f, 0.95f, 4f, 0f, 24, 33, "F-Droid"),
            SeedSpec("com.shabab.rubidium.dev", "Rubidium Debug", "0.9.4-dev", false, true, 0, 46, 32, 18, 2.9f, 0.94f, 12f, 0f, 31, 36, "ADB Sideload", debuggable = true),
            SeedSpec("com.openai.chatgpt", "ChatGPT", "1.2025.063", false, true, 0, 88, 210, 64, 5.8f, 0.82f, 290f, 94f, 28, 35, "Google Play Store"),
            SeedSpec("com.anthropic.claude", "Claude", "1.2503.4", false, true, 0, 74, 134, 42, 4.4f, 0.86f, 215f, 62f, 28, 35, "Google Play Store"),
            SeedSpec("com.netflix.mediaclient", "Netflix", "9.6.0", false, false, 2, 152, 920, 310, 9.1f, 0.91f, 2480f, 140f, 28, 35, "Google Play Store"),
            SeedSpec("com.amazon.mShop.android.shopping", "Amazon Shopping", "30.4.0", false, false, 5, 164, 380, 290, 3.3f, 0.78f, 320f, 84f, 28, 35, "Google Play Store"),
            SeedSpec("com.ubercab", "Uber", "4.568.10002", false, false, 9, 178, 195, 114, 2.1f, 0.84f, 88f, 52f, 26, 35, "Google Play Store"),
            SeedSpec("com.airbnb.android", "Airbnb", "25.10", false, false, 22, 186, 260, 148, 0.9f, 0.89f, 64f, 24f, 28, 35, "Google Play Store"),
            SeedSpec("com.todoist", "Todoist", "v11640", false, true, 0, 62, 118, 46, 2.3f, 0.68f, 48f, 12f, 28, 35, "Google Play Store"),
            SeedSpec("com.linear.app", "Linear", "2.18.1", false, true, 1, 58, 94, 38, 2.0f, 0.81f, 96f, 28f, 29, 35, "Google Play Store"),
            SeedSpec("com.figma.mirror", "Figma", "25.4.1", false, false, 8, 82, 110, 74, 1.8f, 0.92f, 142f, 16f, 29, 34, "Google Play Store"),
            SeedSpec("com.tailscale.ipn", "Tailscale", "1.80.3", false, true, 0, 66, 38, 16, 4.9f, 0.14f, 410f, 168f, 26, 35, "Google Play Store"),
            SeedSpec("com.wireguard.android", "WireGuard", "1.0.20231018", false, false, 3, 18, 12, 4, 2.2f, 0.18f, 260f, 95f, 24, 34, "F-Droid"),
            SeedSpec("org.kiwix.kiwixmobile", "Kiwix", "3.13.0", false, false, 15, 52, 4210, 64, 0.8f, 0.96f, 24f, 0f, 24, 34, "F-Droid"),
            SeedSpec("com.kunzisoft.keepass.free", "KeePassDX", "4.1.2", false, false, 1, 34, 48, 12, 0.7f, 0.95f, 0f, 0f, 24, 35, "F-Droid"),
            SeedSpec("net.osmand.plus", "OsmAnd~", "4.9.10", false, false, 7, 134, 2840, 210, 3.1f, 0.88f, 180f, 14f, 24, 34, "F-Droid"),
            SeedSpec("com.bambuna.podcastaddict", "Podcast Addict", "2025.3", false, false, 11, 48, 920, 140, 2.4f, 0.34f, 340f, 48f, 24, 35, "Google Play Store"),
            SeedSpec("com.garmin.android.apps.connectmobile", "Garmin Connect", "5.10.1", false, true, 0, 142, 310, 96, 5.2f, 0.22f, 92f, 34f, 28, 35, "Google Play Store"),
            SeedSpec("com.whoop.android", "WHOOP", "4.98.0", false, false, 4, 118, 164, 62, 3.5f, 0.26f, 44f, 18f, 28, 34, "Google Play Store"),
            SeedSpec("com.paypal.android.p2pmobile", "PayPal", "8.79.0", false, false, 6, 154, 148, 86, 1.1f, 0.91f, 36f, 14f, 28, 35, "Google Play Store"),
            SeedSpec("com.revolut.revolut", "Revolut", "10.68.1", false, true, 0, 198, 240, 118, 2.7f, 0.86f, 78f, 29f, 29, 35, "Google Play Store"),
            SeedSpec("com.dukascopy.connect", "Sensor Logger", "1.39.0", false, false, 2, 36, 184, 24, 1.9f, 0.78f, 16f, 0f, 26, 35, "ADB Sideload", debuggable = true),
            SeedSpec("com.android.chrome", "Chrome", "134.0.6998", false, true, 0, 224, 860, 740, 11.8f, 0.89f, 1840f, 430f, 29, 36, "Google Play Store"),
            SeedSpec("com.google.android.apps.photos", "Google Photos", "7.21.0", false, true, 0, 162, 1420, 580, 6.4f, 0.56f, 1920f, 210f, 28, 36, "Google Play Store"),
            SeedSpec("com.google.android.apps.docs", "Drive", "2.25.090", false, false, 1, 112, 340, 210, 2.5f, 0.71f, 410f, 64f, 28, 35, "Google Play Store"),
            SeedSpec("org.localsend.localsend_app", "LocalSend", "1.17.0", false, true, 1, 46, 28, 16, 1.4f, 0.88f, 620f, 0f, 24, 35, "F-Droid"),

            // 22 System apps
            SeedSpec("android", "Android System", "16", true, false, 0, 210, 1120, 180, 8.2f, 0.14f, 180f, 45f, 36, 36, "System Preload"),
            SeedSpec("com.google.android.apps.nexuslauncher", "Pixel Launcher", "16", true, true, 0, 48, 96, 42, 3.1f, 0.88f, 24f, 4f, 36, 36, "System Preload"),
            SeedSpec("com.android.systemui", "System UI", "16", true, false, 0, 62, 84, 38, 4.8f, 0.62f, 4f, 0f, 36, 36, "System Preload"),
            SeedSpec("com.google.android.gms", "Google Play Services", "25.09.32", true, true, 0, 248, 640, 290, 9.4f, 0.12f, 310f, 92f, 28, 35, "Google Play Store"),
            SeedSpec("com.android.vending", "Play Store", "45.1.18", true, true, 0, 74, 340, 215, 2.7f, 0.48f, 520f, 34f, 26, 35, "System Preload"),
            SeedSpec("com.google.android.GoogleCamera", "Camera", "9.7.047", true, false, 1, 168, 220, 140, 5.9f, 0.94f, 18f, 2f, 34, 35, "Google Play Store"),
            SeedSpec("com.google.android.dialer", "Phone", "164.0", true, false, 0, 56, 72, 24, 1.9f, 0.76f, 12f, 8f, 30, 35, "Google Play Store"),
            SeedSpec("com.google.android.apps.messaging", "Messages", "20250218", true, false, 0, 82, 380, 92, 2.4f, 0.68f, 88f, 36f, 28, 35, "Google Play Store"),
            SeedSpec("com.android.settings", "Settings", "16", true, false, 0, 44, 58, 18, 1.3f, 0.90f, 2f, 0f, 36, 36, "System Preload"),
            SeedSpec("com.google.android.packageinstaller", "Package Installer", "16", true, false, 5, 22, 16, 8, 0.3f, 0.85f, 0f, 0f, 36, 36, "System Preload"),
            SeedSpec("com.android.providers.media.module", "Media Storage", "16", true, false, 0, 38, 184, 62, 1.8f, 0.18f, 0f, 0f, 31, 36, "System Preload"),
            SeedSpec("com.android.bluetoothmidiservice", "Bluetooth MIDI", "16", true, false, 62, 12, 8, 4, 0.1f, 0.25f, 0f, 0f, 34, 36, "System Preload"),
            SeedSpec("com.android.bluetooth", "Bluetooth", "16", true, false, 0, 28, 36, 12, 2.1f, 0.10f, 0f, 0f, 34, 36, "System Preload"),
            SeedSpec("com.android.nfc", "NFC Service", "16", true, false, 1, 16, 14, 4, 0.6f, 0.12f, 0f, 0f, 34, 36, "System Preload"),
            SeedSpec("com.android.networkstack", "Network Stack", "16", true, false, 0, 32, 24, 8, 1.1f, 0.08f, 6f, 2f, 30, 36, "System Preload"),
            SeedSpec("com.google.android.webview", "Android System WebView", "134.0.6998", true, true, 0, 186, 94, 110, 1.9f, 0.72f, 44f, 12f, 29, 36, "Google Play Store"),
            SeedSpec("com.android.permissioncontroller", "Permission Controller", "16", true, false, 0, 26, 20, 6, 0.5f, 0.82f, 0f, 0f, 31, 36, "System Preload"),
            SeedSpec("com.android.documentsui", "Files (AOSP)", "16", true, false, 3, 24, 18, 8, 0.4f, 0.90f, 0f, 0f, 30, 36, "System Preload"),
            SeedSpec("com.google.android.inputmethod.latin", "Gboard", "15.1.04", true, true, 0, 128, 210, 74, 2.8f, 0.95f, 46f, 8f, 28, 35, "Google Play Store"),
            SeedSpec("com.android.cellbroadcastreceiver.module", "Wireless Emergency Alerts", "16", true, false, 90, 10, 6, 2, 0.1f, 0.40f, 0f, 0f, 31, 36, "System Preload"),
            SeedSpec("com.google.android.carrier", "Carrier Services", "2025.02", true, false, 0, 34, 28, 10, 0.8f, 0.14f, 12f, 18f, 28, 35, "Google Play Store"),
            SeedSpec("com.android.shell", "Shell", "16", true, false, 14, 8, 4, 2, 0.1f, 0.50f, 0f, 0f, 36, 36, "System Preload", debuggable = true)
        )

        val sortedByData = specs.sortedByDescending { it.wifiMb + it.mobileMb }
        val rankMap = sortedByData.mapIndexed { i, s -> s.pkg to (i + 1) }.toMap()

        return specs.mapIndexed { idx, s ->
            val lastUsed = if (s.daysSinceUsed == 0) {
                now - ((idx % 9) + 1) * hour
            } else {
                now - s.daysSinceUsed * day
            }
            val updated = if (s.recentUpdate) now - ((idx % 5) + 1) * day else now - ((idx % 40) + 12) * day
            val installed = now - (140L + idx * 7L) * day

            val bat7d = (0 until 7).map { d ->
                val wave = 0.72f + 0.35f * sin((idx * 1.3 + d * 0.9)).toFloat()
                (s.batteryPct * wave).coerceAtLeast(0.1f)
            }
            // W7.3 — Fake preview: 30-day battery wave + foreground/service
            // minutes derived from the seed's battery share / fg fraction.
            val bat30d = (0 until 30).map { d ->
                val wave = 0.72f + 0.35f * sin((idx * 1.3 + d * 0.9)).toFloat()
                (s.batteryPct * wave).coerceAtLeast(0.1f)
            }
            val fgMsToday = (s.batteryPct * 15f * 60_000f).toLong()
            val svcMsToday = ((1f - s.fgFrac) * s.batteryPct * 8f * 60_000f).toLong()
            val wifi30 = (0 until 30).map { d ->
                val wave = 0.55f + 0.60f * sin((idx * 0.7 + d * 0.45)).toFloat()
                (s.wifiMb * wave).coerceAtLeast(0f)
            }
            val mob30 = (0 until 30).map { d ->
                val wave = 0.50f + 0.65f * sin((idx * 1.1 + d * 0.55)).toFloat()
                (s.mobileMb * wave).coerceAtLeast(0f)
            }

            val apkRoot = if (s.system) "/system_ext/priv-app" else "/data/app/~~${hexSlug(idx)}==/${s.pkg}-v${idx % 9 + 1}"
            val apkPath = if (s.system) "$apkRoot/${s.name.replace(" ", "")}/${s.name.replace(" ", "")}.apk" else "$apkRoot/base.apk"

            AppRecord(
                packageName = s.pkg,
                name = s.name,
                versionName = s.ver,
                versionCode = 1400 + idx * 17,
                isSystem = s.system,
                isRecentlyUpdated = s.recentUpdate,
                installedMillis = installed,
                updatedMillis = updated,
                lastUsedMillis = lastUsed,
                apkSizeBytes = s.apkMb * mb,
                dataSizeBytes = s.dataMb * mb,
                cacheSizeBytes = s.cacheMb * mb,
                batteryPercentToday = s.batteryPct,
                battery7d = bat7d,
                batteryForegroundFraction = s.fgFrac,
                wifiMbToday = s.wifiMb,
                mobileMbToday = s.mobileMb,
                wifi30dMb = wifi30,
                mobile30dMb = mob30,
                dailyDataRank = rankMap[s.pkg] ?: (idx + 1),
                permissions = buildPermissionsFor(idx, s.system),
                hueIndex = idx,
                minSdk = s.minSdk,
                targetSdk = s.targetSdk,
                installerSource = s.installer,
                apkPath = apkPath,
                isDebuggable = s.debuggable,
                signing = buildSigningFor(s.pkg, s.name, s.system, s.debuggable, idx),
                components = buildComponentsFor(s.pkg, s.system, idx),
                nativeAbis = buildAbisFor(idx, s.system),
                nativeLibraries = buildNativeLibsFor(s.pkg, idx, s.system),
                battery30d = bat30d,
                foregroundMsToday = fgMsToday,
                foregroundServiceMsToday = svcMsToday
            )
        }
    }

    private fun hexSlug(idx: Int): String = "%06X".format((idx * 7919 + 4123) and 0xFFFFFF)

    private fun buildSigningFor(
        pkg: String,
        name: String,
        isSystem: Boolean,
        debuggable: Boolean,
        idx: Int
    ): AppSigningInfo {
        val schemes = when {
            isSystem -> listOf("v2", "v3", "v3.1")
            debuggable -> listOf("v1", "v2")
            idx % 3 == 0 -> listOf("v2", "v3", "v4")
            else -> listOf("v1", "v2", "v3")
        }
        val algorithm = if (idx % 4 == 0) "ECDSA-SHA256 (P-256)" else "SHA256withRSA (2048-bit)"
        val org = when {
            isSystem -> "Android Platform"
            debuggable -> "Local Debug Keystore"
            else -> name
        }
        val subject = "CN=$org, OU=Release Engineering, O=$org, L=Mountain View, C=US"
        val issuer = if (debuggable) "CN=Android Debug, O=Android, C=US" else subject

        val sha256 = (0 until 32).joinToString(":") { b ->
            val v = ((pkg.hashCode() * 31 + idx * 17 + b * 73) xor (b shl 3)) and 0xFF
            "%02X".format(v)
        }
        val sha1 = (0 until 20).joinToString(":") { b ->
            val v = ((pkg.hashCode() * 19 + idx * 29 + b * 41) xor (b shl 2)) and 0xFF
            "%02X".format(v)
        }
        return AppSigningInfo(
            schemeFlags = schemes,
            algorithm = algorithm,
            subject = subject,
            issuer = issuer,
            validFrom = if (isSystem) "2020-04-01" else "2022-08-14",
            validTo = if (isSystem) "2050-04-01" else "2049-08-14",
            sha256Fingerprint = sha256,
            sha1Fingerprint = sha1
        )
    }

    private fun buildComponentsFor(pkg: String, isSystem: Boolean, idx: Int): AppComponentsInfo {
        val shortPkg = pkg.substringAfterLast('.')
        val activities = listOf(
            AppComponentEntry("$pkg.MainActivity", exported = true),
            AppComponentEntry("$pkg.DeepLinkRouterActivity", exported = idx % 2 == 0),
            AppComponentEntry("$pkg.SettingsActivity", exported = false),
            AppComponentEntry("$pkg.ui.${shortPkg}PickerActivity", exported = isSystem || idx % 3 == 0)
        )
        val services = listOf(
            AppComponentEntry("$pkg.sync.BackgroundSyncService", exported = false),
            AppComponentEntry("$pkg.ipc.MessengerBridgeService", exported = isSystem || idx % 4 == 0),
            AppComponentEntry("androidx.work.impl.background.systemjob.SystemJobService", exported = false)
        )
        val receivers = listOf(
            AppComponentEntry("$pkg.BootCompletedReceiver", exported = true),
            AppComponentEntry("androidx.profileinstaller.ProfileInstallReceiver", exported = true),
            AppComponentEntry("$pkg.NetworkStateReceiver", exported = false)
        )
        val providers = listOf(
            AppComponentEntry("$pkg.FileShareProvider", exported = false),
            AppComponentEntry("androidx.startup.InitializationProvider", exported = false)
        )
        return AppComponentsInfo(
            activities = activities,
            services = services,
            receivers = receivers,
            providers = providers
        )
    }

    private fun buildAbisFor(idx: Int, isSystem: Boolean): List<String> = when {
        isSystem -> listOf("arm64-v8a", "armeabi-v7a")
        idx % 5 == 0 -> listOf("arm64-v8a")
        else -> listOf("arm64-v8a", "armeabi-v7a")
    }

    private fun buildNativeLibsFor(pkg: String, idx: Int, isSystem: Boolean): List<String> {
        val core = mutableListOf("libc++_shared.so", "libdatastore_shared_counter.so")
        if (pkg.contains("mozilla") || pkg.contains("chrome") || pkg.contains("webview")) {
            core += listOf("libxul.so", "libVkLayer_khronos.so", "libskia_jni.so")
        } else if (pkg.contains("vlc") || pkg.contains("spotify") || pkg.contains("youtube") || pkg.contains("krita")) {
            core += listOf("libavcodec.so", "libavformat.so", "libswresample.so", "libvulkan_renderer.so")
        } else if (!isSystem && idx % 2 == 0) {
            core += listOf("libsqlite3_jni.so", "libconscrypt_jni.so")
        } else {
            core += listOf("libgraphics_env.so")
        }
        return core
    }

    private fun buildPermissionsFor(idx: Int, isSystem: Boolean): List<AppPermissionEntry> {
        val base = mutableListOf(
            AppPermissionEntry(
                id = "perm_net_$idx",
                group = "Storage & Network",
                name = "Full network access",
                risk = AppPermissionRisk.LOW,
                granted = true
            ),
            AppPermissionEntry(
                id = "perm_notif_$idx",
                group = "Storage & Network",
                name = "Post notifications",
                risk = AppPermissionRisk.LOW,
                granted = idx % 4 != 3
            ),
            AppPermissionEntry(
                id = "perm_photos_$idx",
                group = "Storage & Network",
                name = "Read photos and media",
                risk = AppPermissionRisk.MEDIUM,
                granted = idx % 3 != 2
            ),
            AppPermissionEntry(
                id = "perm_loc_$idx",
                group = "Location",
                name = "Precise location in foreground",
                risk = AppPermissionRisk.HIGH,
                granted = isSystem || idx % 2 == 0
            ),
            AppPermissionEntry(
                id = "perm_cam_$idx",
                group = "Camera & Mic",
                name = "Take pictures and video",
                risk = AppPermissionRisk.HIGH,
                granted = idx % 3 == 0
            ),
            AppPermissionEntry(
                id = "perm_mic_$idx",
                group = "Camera & Mic",
                name = "Record audio",
                risk = AppPermissionRisk.MEDIUM,
                granted = idx % 2 == 1
            )
        )
        if (isSystem || idx % 5 == 0) {
            base += AppPermissionEntry(
                id = "perm_contacts_$idx",
                group = "Contacts & Calls",
                name = "Read contacts directory",
                risk = AppPermissionRisk.HIGH,
                granted = true
            )
        }
        return base
    }
}
