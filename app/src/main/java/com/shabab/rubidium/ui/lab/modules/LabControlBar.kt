package com.shabab.rubidium.ui.lab.modules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.shabab.rubidium.data.model.LabSamplingRate
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.Segmented

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveSamplingBar(
    isPaused: Boolean,
    onTogglePaused: () -> Unit,
    samplingRate: LabSamplingRate,
    onSelectSamplingRate: (LabSamplingRate) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
    unitToggleContent: (@Composable () -> Unit)? = null,
    extraAction: (@Composable () -> Unit)? = null
) {
    val spacing = RubidiumTheme.spacing

    Panel(
        modifier = modifier,
        contentPadding = spacing.gap,
        testTag = "${testTagPrefix}_controls_panel"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Segmented(
                options = LabSamplingRate.entries.map { it to it.label },
                selected = samplingRate,
                onSelect = onSelectSamplingRate,
                testTagPrefix = "${testTagPrefix}_rate"
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                InkButton(
                    text = if (isPaused) "Play" else "Pause",
                    testTag = "${testTagPrefix}_pause_btn",
                    variant = InkButtonVariant.INK,
                    icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    onClick = onTogglePaused
                )
                if (extraAction != null) {
                    extraAction()
                }
            }
            if (unitToggleContent != null) {
                unitToggleContent()
            }
        }
    }
}
