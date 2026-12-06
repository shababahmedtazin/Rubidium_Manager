package com.shabab.rubidium.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import android.content.Intent
import com.shabab.rubidium.data.PermissionGrantAction
import com.shabab.rubidium.data.PermissionRowState
import com.shabab.rubidium.data.model.AppearanceMode
import com.shabab.rubidium.data.model.InstrumentPreferences
import com.shabab.rubidium.domain.normalizeUserName
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Plate
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    preferences: InstrumentPreferences,
    onSelectPack: (String) -> Unit,
    onSelectAppearanceMode: (AppearanceMode) -> Unit,
    modifier: Modifier = Modifier,
    onSaveUserName: (String) -> Unit = {},
    onRequestPermissionRationale: ((String) -> Unit)? = null,
    // W10.6 — the primer shows the same live permission rows as the
    // Settings center and never requests anything on its own at app
    // start: every grant happens only on the user's tap of a row.
    permissionRows: List<PermissionRowState> = emptyList(),
    onRefreshPermissions: () -> Unit = {},
    grantIntent: (PermissionGrantAction) -> Intent? = { null },
    onFinish: () -> Unit = {}
) {
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val motion = RubidiumTheme.motion

    val pageCount = 4
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var nameDraft by rememberSaveable(preferences.userName) { mutableStateOf(preferences.userName) }
    val normalizedName = normalizeUserName(nameDraft)

    // W10.6 — refresh the live rows when the primer opens; nothing is
    // requested here — grants happen only from a row tap below.
    LaunchedEffect(Unit) { onRefreshPermissions() }

    val runtimeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { onRefreshPermissions() }

    val handleGrantRow: (PermissionRowState) -> Unit = { row ->
        when (val action = row.grantAction) {
            is PermissionGrantAction.RuntimeRequest ->
                runtimeLauncher.launch(action.permissions.toTypedArray())
            is PermissionGrantAction.SpecialSettings -> {
                if (onRequestPermissionRationale != null) {
                    onRequestPermissionRationale(action.kind.name)
                } else {
                    grantIntent(action)?.let { context.startActivity(it) }
                }
            }
            else -> grantIntent(action)?.let { context.startActivity(it) }
        }
    }
    val handleGrantAll: () -> Unit = {
        val runtime = permissionRows
            .filter { !it.granted }
            .mapNotNull { (it.grantAction as? PermissionGrantAction.RuntimeRequest)?.permissions }
            .flatten()
        if (runtime.isNotEmpty()) runtimeLauncher.launch(runtime.toTypedArray())
        onRefreshPermissions()
    }

    BackHandler(enabled = pagerState.currentPage > 0) {
        scope.launch {
            pagerState.animateScrollToPage(pagerState.currentPage - 1)
        }
    }

    val targetPlateHue = when (pagerState.currentPage) {
        0 -> null
        1 -> colors.signal
        2 -> colors.appsHue
        else -> colors.cleanHue
    }
    val plateHeadline = when (pagerState.currentPage) {
        0 -> "Rubidium"
        1 -> "Personalize"
        2 -> "Permissions"
        else -> "Your Palette"
    }
    val plateBigLine = when (pagerState.currentPage) {
        0 -> "Calm system clarity."
        1 -> "Make it yours."
        2 -> "Only what you allow."
        else -> "Pick your ink."
    }

    val stepDotColor by animateColorAsState(
        targetValue = when (pagerState.currentPage) {
            0 -> colors.signal
            1 -> colors.signal
            2 -> colors.appsHue
            else -> colors.cleanHue
        },
        animationSpec = tween(motion.colorCrossfadeMs),
        label = "onboarding_step_color"
    )

    val advanceFromName: (Boolean) -> Unit = { saveName ->
        val finalName = if (saveName) normalizedName else ""
        if (!saveName) nameDraft = ""
        onSaveUserName(finalName)
        scope.launch {
            pagerState.animateScrollToPage(2)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.screenBackdrop)
            .testTag("onboarding_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = sizes.maxContentWidth)
        ) {
            Plate(
                title = plateHeadline,
                overline = "Step ${pagerState.currentPage + 1} of $pageCount",
                hue = targetPlateHue,
                titleTestTag = "onboarding_plate_title",
                trailing = {
                    Chip(
                        label = "Skip",
                        selected = false,
                        testTag = "onboarding_skip_btn",
                        onClick = onFinish
                    )
                },
                content = {
                    val fg = LocalContentColor.current
                    Text(
                        text = plateBigLine,
                        style = typography.title,
                        color = fg
                    )
                }
            )

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = spacing.pagePadding)
            ) { page ->
                when (page) {
                    0 -> WelcomeOnboardingPage(modifier = Modifier.fillMaxSize())
                    1 -> NameOnboardingPage(
                        nameDraft = nameDraft,
                        isActivePage = pagerState.currentPage == 1,
                        onNameDraftChange = { nameDraft = it },
                        onSubmitDone = { advanceFromName(true) },
                        modifier = Modifier.fillMaxSize()
                    )
                    2 -> PermissionsOnboardingPage(
                        preferences = preferences,
                        rows = permissionRows,
                        onGrantRow = handleGrantRow,
                        onGrantAll = handleGrantAll,
                        modifier = Modifier.fillMaxSize()
                    )
                    else -> PaletteOnboardingPage(
                        preferences = preferences,
                        onSelectPack = onSelectPack,
                        onSelectAppearanceMode = onSelectAppearanceMode,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Bottom thumb-zone controls directly on paper (no Panel wrapper, no CircleShape)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = spacing.pagePadding, vertical = spacing.gap),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(pageCount) { index ->
                        val active = pagerState.currentPage == index
                        val barWidth by animateDpAsState(
                            targetValue = if (active) sizes.onboardingActiveDotWidth else sizes.signalDot,
                            animationSpec = motion.expressiveSpring(),
                            label = "onboarding_dot_$index"
                        )
                        Box(
                            modifier = Modifier
                                .padding(horizontal = spacing.xs)
                                .height(sizes.signalDot)
                                .width(barWidth)
                                .clip(RoundedCornerShape(radii.badge))
                                .background(
                                    if (active) stepDotColor else colors.well
                                )
                        )
                    }
                }

                Spacer(Modifier.height(spacing.xs))

                val isNamePage = pagerState.currentPage == 1
                val isLast = pagerState.currentPage == pageCount - 1
                InkButton(
                    text = when {
                        isLast -> "Start Rubidium"
                        else -> "Continue"
                    },
                    testTag = "onboarding_primary_cta",
                    variant = InkButtonVariant.SIGNAL,
                    icon = if (isLast) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.ArrowForward,
                    enabled = if (isNamePage) normalizedName.isNotEmpty() else true,
                    onClick = {
                        when {
                            isLast -> onFinish()
                            isNamePage -> advanceFromName(true)
                            else -> {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (isNamePage) {
                    InkButton(
                        text = "Skip for now",
                        testTag = "onboarding_name_skip_btn",
                        variant = InkButtonVariant.TEXT,
                        onClick = { advanceFromName(false) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
