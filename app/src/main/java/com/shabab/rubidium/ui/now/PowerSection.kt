package com.shabab.rubidium.ui.now

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SectionHeader
import com.shabab.rubidium.ui.design.components.ShapeTile
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.shapes.RubidiumShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import java.io.IOException

private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

private val Context.powerModeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_power_mode_prefs"
)

class PowerModePrefs private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val powerUserKey = booleanPreferencesKey("power_user_mode_enabled")

    val powerUserModeEnabled: StateFlow<Boolean> = appContext.powerModeDataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs -> prefs[powerUserKey] ?: false }
        .stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = false
        )

    suspend fun setPowerUserModeEnabled(enabled: Boolean) {
        appContext.powerModeDataStore.edit { prefs ->
            prefs[powerUserKey] = enabled
        }
    }

    companion object {
        @Volatile
        private var instance: PowerModePrefs? = null

        fun get(context: Context): PowerModePrefs {
            return instance ?: synchronized(this) {
                instance ?: PowerModePrefs(context.applicationContext).also { instance = it }
            }
        }
    }
}

enum class ShizukuStatus(val label: String) {
    NOT_INSTALLED("Not installed"),
    NOT_RUNNING("Not running"),
    RUNNING("Running")
}

data class PowerEnvironmentStatus(
    val shizuku: ShizukuStatus = ShizukuStatus.NOT_INSTALLED,
    val wirelessDebuggingOn: Boolean = false,
    val developerOptionsOn: Boolean = false,
    val rootGranted: Boolean = false,
    val rootLabel: String = "Unavailable"
)

private data class LockedPowerToolSpec(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val shape: RubidiumShape
)

private val LOCKED_POWER_TOOLS = listOf(
    LockedPowerToolSpec(
        id = "freezer",
        title = "Freezer",
        icon = Icons.Rounded.AcUnit,
        shape = RubidiumShape.COOKIE_9
    ),
    LockedPowerToolSpec(
        id = "debloater",
        title = "Debloater",
        icon = Icons.Rounded.DeleteSweep,
        shape = RubidiumShape.PILL
    ),
    LockedPowerToolSpec(
        id = "permission_manager",
        title = "Permission manager",
        icon = Icons.Rounded.AdminPanelSettings,
        shape = RubidiumShape.GEM
    ),
    LockedPowerToolSpec(
        id = "logcat",
        title = "Logcat",
        icon = Icons.Rounded.Description,
        shape = RubidiumShape.PENTAGON
    )
)

@Composable
fun rememberPowerSectionActive(): Boolean {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember(appContext) { PowerModePrefs.get(appContext) }

    val powerUserEnabled by prefs.powerUserModeEnabled.collectAsStateWithLifecycle(
        initialValue = false,
        minActiveState = Lifecycle.State.STARTED
    )

    var devOptionsOn by remember { mutableStateOf(isDeveloperOptionsEnabled(appContext)) }
    LaunchedEffect(lifecycleOwner, appContext) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                devOptionsOn = isDeveloperOptionsEnabled(appContext)
                delay(1_500L)
            }
        }
    }

    return devOptionsOn || powerUserEnabled
}

@Composable
fun PowerSection(
    onShowSnackbar: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember(appContext) { PowerModePrefs.get(appContext) }

    val powerUserEnabled by prefs.powerUserModeEnabled.collectAsStateWithLifecycle(
        initialValue = false,
        minActiveState = Lifecycle.State.STARTED
    )

    var status by remember { mutableStateOf(probePowerEnvironment(appContext)) }
    LaunchedEffect(lifecycleOwner, appContext) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                status = probePowerEnvironment(appContext)
                delay(1_000L)
            }
        }
    }

    val shouldAppear = status.developerOptionsOn || powerUserEnabled
    if (!shouldAppear) return

    var showSetupSheet by rememberSaveable { mutableStateOf(false) }

    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pagePadding)
            .testTag("power_section"),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        SectionHeader(
            title = "Power",
            actionLabel = if (status.shizuku == ShizukuStatus.RUNNING) "Ready" else "Setup needed",
            onActionClick = { showSetupSheet = true },
            actionColor = colors.appsHue
        )

        Panel(
            contentPadding = spacing.cardPadding,
            testTag = "power_status_card"
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                ) {
                    PowerLedItem(
                        label = "Shizuku",
                        value = status.shizuku.label,
                        dotColor = when (status.shizuku) {
                            ShizukuStatus.RUNNING -> colors.cleanHue
                            ShizukuStatus.NOT_RUNNING -> colors.warn
                            ShizukuStatus.NOT_INSTALLED -> colors.muted
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PowerLedItem(
                        label = "Wireless debug",
                        value = if (status.wirelessDebuggingOn) "On" else "Off",
                        dotColor = if (status.wirelessDebuggingOn) colors.cleanHue else colors.muted,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                ) {
                    PowerLedItem(
                        label = "Root",
                        value = status.rootLabel,
                        dotColor = if (status.rootGranted) colors.cleanHue else colors.muted,
                        modifier = Modifier.weight(1f)
                    )
                    PowerLedItem(
                        label = "Developer opts",
                        value = if (status.developerOptionsOn) "On" else "Off",
                        dotColor = if (status.developerOptionsOn) colors.cleanHue else colors.muted,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(spacing.xs))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ADB & root checks simulated until helper active",
                        style = typography.label,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    InkButton(
                        text = "Set up power mode",
                        icon = Icons.Rounded.Build,
                        testTag = "power_setup_button",
                        variant = InkButtonVariant.INK,
                        compact = true,
                        onClick = { showSetupSheet = true }
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.gap)
        ) {
            LOCKED_POWER_TOOLS.chunked(2).forEach { rowTools ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap)
                ) {
                    rowTools.forEach { tool ->
                        val hue = when (tool.id) {
                            "freezer" -> colors.appsHue
                            "debloater" -> colors.hardwareHue
                            "permission_manager" -> colors.cleanHue
                            else -> colors.filesHue
                        }
                        LockedPowerToolTile(
                            spec = tool,
                            hue = hue,
                            onClick = { showSetupSheet = true },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }
    }

    if (showSetupSheet) {
        PowerModeSheet(
            status = status,
            onDismiss = { showSetupSheet = false },
            onFeedback = onShowSnackbar
        )
    }
}

@Composable
private fun PowerLedItem(
    label: String,
    value: String,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val typography = RubidiumTheme.typography

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        SignalDot(color = dotColor)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = typography.label,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = typography.panelTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LockedPowerToolTile(
    spec: LockedPowerToolSpec,
    hue: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val typography = RubidiumTheme.typography

    Panel(
        modifier = modifier,
        contentPadding = spacing.md,
        onClick = onClick,
        testTag = "power_locked_tile_${spec.id}"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            ShapeTile(
                icon = spec.icon,
                shape = spec.shape,
                hue = hue,
                contentDescription = spec.title,
                size = sizes.shapeTileSmall
            )
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = "Locked · Needs Shizuku",
                tint = colors.muted,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(Modifier.height(spacing.sm))

        Text(
            text = spec.title,
            style = typography.panelTitle,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.weight(1f, fill = true))
        Spacer(Modifier.height(spacing.xs))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = "Needs Shizuku",
                style = typography.label,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

fun isDeveloperOptionsEnabled(context: Context): Boolean {
    return runCatching {
        Settings.Global.getInt(
            context.contentResolver,
            Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
            0
        ) != 0
    }.getOrDefault(false)
}

fun probePowerEnvironment(context: Context): PowerEnvironmentStatus {
    val cr = context.contentResolver
    val devOn = isDeveloperOptionsEnabled(context)
    val wirelessDebugOn = runCatching {
        Settings.Global.getInt(cr, "adb_wifi_enabled", 0) != 0
    }.getOrDefault(false)

    val shizukuInstalled = isPackageInstalled(context, SHIZUKU_PACKAGE)
    val shizukuStatus = if (shizukuInstalled) {
        ShizukuStatus.NOT_RUNNING
    } else {
        ShizukuStatus.NOT_INSTALLED
    }

    return PowerEnvironmentStatus(
        shizuku = shizukuStatus,
        wirelessDebuggingOn = wirelessDebugOn,
        developerOptionsOn = devOn,
        rootGranted = false,
        rootLabel = "Not detected"
    )
}

private fun isPackageInstalled(context: Context, packageName: String): Boolean {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, 0)
        }
        true
    }.getOrDefault(false)
}
