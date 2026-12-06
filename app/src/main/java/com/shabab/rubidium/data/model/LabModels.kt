package com.shabab.rubidium.data.model

import com.shabab.rubidium.ui.design.shapes.RubidiumShape

enum class LabGroup(val title: String, val sortOrder: Int) {
    CORE("Core", 0),
    SYSTEM("System", 1),
    CONNECTIVITY("Connectivity", 2),
    INPUTS_AND_TESTS("Inputs & tests", 3)
}

sealed interface LabAvailability {
    data object Available : LabAvailability

    data class NeedsPermission(
        val permissionType: String,
        val reason: String,
        val worksWithoutIt: String
    ) : LabAvailability

    data class Limited(
        val reason: String,
        val explanation: String = reason
    ) : LabAvailability

    data object Unsupported : LabAvailability
}

enum class LabModuleIcon {
    OVERVIEW,
    SOC,
    GPU,
    MEMORY,
    STORAGE,
    THERMAL,
    DEVICE_ID,
    OS_BUILD,
    DRM,
    SECURITY,
    CAMERA,
    WIFI,
    CELLULAR,
    BLUETOOTH,
    NFC_UWB,
    GNSS,
    DISPLAY,
    SENSORS,
    AUDIO,
    HAPTICS_USB,
    COMPONENTS,
    INPUT,
    TESTS
}

data class LabSpecEntry(
    val id: String,
    val label: String,
    val value: String,
    val infoExplanation: String? = null,
    val isSensitive: Boolean = false,
    val isLimitedAffected: Boolean = false,
    val isUnsupportedRow: Boolean = false,
    val subTab: String? = null
)

data class LabSpecGroupData(
    val id: String,
    val title: String,
    val infoTitle: String? = null,
    val infoBody: String? = null,
    val subTab: String? = null,
    val rows: List<LabSpecEntry>
)

data class LabLiveMetric(
    val id: String,
    val label: String,
    val valueText: String,
    val unit: String = "",
    val history: List<Float>,
    val isLimitedAffected: Boolean = false
)

data class LabModuleSpec(
    val id: String,
    val name: String,
    val group: LabGroup,
    val shape: RubidiumShape,
    val icon: LabModuleIcon,
    val heroValue: String,
    val heroUnit: String? = null,
    val heroSubtitle: String,
    val shortSummary: String,
    val availability: LabAvailability = LabAvailability.Available,
    val summaryStats: List<LabLiveMetric> = emptyList(),
    val capabilityChips: List<String> = emptyList(),
    val specGroups: List<LabSpecGroupData> = emptyList(),
    val advancedSpecs: List<LabSpecEntry> = emptyList(),
    val subTabs: List<String> = emptyList(),
    val isPinned: Boolean = false
) {
    val containsSensitiveRows: Boolean
        get() = specGroups.any { g -> g.rows.any { it.isSensitive } } ||
            advancedSpecs.any { it.isSensitive }
}

data class LabSpecSearchHit(
    val module: LabModuleSpec,
    val matchedModuleName: Boolean,
    val matchingRows: List<LabSpecEntry>
)

enum class LabReportFormat(val label: String, val extension: String, val mimeType: String) {
    TEXT("Text", "txt", "text/plain"),
    HTML("HTML", "html", "text/html"),
    PDF("PDF", "pdf", "application/pdf"),
    JSON("JSON", "json", "application/json")
}
