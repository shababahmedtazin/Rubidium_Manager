package com.shabab.rubidium.data.real.report

import android.os.Build
import com.shabab.rubidium.data.DeviceIdentitySnapshot
import com.shabab.rubidium.data.model.HardwareTestSuiteState
import com.shabab.rubidium.data.model.LabModuleSpec
import com.shabab.rubidium.data.model.LabSpecEntry
import com.shabab.rubidium.data.model.LabSpecGroupData
import com.shabab.rubidium.data.model.TestGroup
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/**
 * W10.1 — the report model. ONE model feeds all four writers
 * (Text / JSON / HTML / PDF), so every format reports the same rows.
 *
 * Sensitive rows are OMITTED from the model when [ReportModel.includeSensitive]
 * is false — never masked, never replaced with dots. The writers only
 * render what the model holds, so a format cannot leak a row the model
 * dropped. [ReportModel.sensitiveExcludedCount] records how many rows
 * were dropped, and every writer prints "Sensitive data excluded" in
 * the footer when it is > 0.
 *
 * Source of the rows: the latest [LabModuleSpec] snapshot per module
 * (the same snapshot the Lab hub / module screens render — see
 * docs/blockers.md, W10.1: the spec rows still come from the Lab
 * catalog, whose values are reference data, not live telemetry; the
 * real typed telemetry lives in the custom module content. The
 * writers, header, filtering, PDF, history and share/save paths are
 * fully real, and the model will pick up real rows automatically once
 * observeModule is backed by real telemetry).
 */
const val REPORT_SCHEMA_VERSION = 1

/** How a row's value was obtained. Drives the availability note in every writer. */
enum class ReportRowAvailability(val label: String) {
    Available("Available"),
    NotCollected("Not collected"),
    Limited("Limited"),
    Unsupported("Not on this device")
}

data class ReportRow(
    val label: String,
    val value: String,
    val sensitive: Boolean = false,
    val availability: ReportRowAvailability = ReportRowAvailability.Available
)

data class ReportSection(
    val moduleId: String,
    val title: String,
    val group: String,
    val summary: String,
    val rows: List<ReportRow>,
    /**
     * Shown when [rows] is empty: why there is nothing to show
     * ("All rows … are sensitive and were excluded" /
     * "Not collected — no data was available within 5 s").
     */
    val emptyNote: String? = null
)

data class ReportHeader(
    val appVersion: String,
    /** ISO-8601 local time, e.g. 2026-12-06T05:10:00+06:00. */
    val generatedAt: String,
    val deviceMarketingName: String,
    val model: String,
    val androidRelease: String,
    val apiLevel: Int,
    val securityPatch: String
) {
    companion object {
        /** Local ISO-8601 timestamp for [generatedAt]; injectable for tests. */
        fun nowIsoLocal(): String =
            OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

        /**
         * Header from the real identity snapshot (the ReportRepository
         * path). Marketing name / model / Android / patch are the
         * already-real [DeviceIdentitySnapshot] fields.
         */
        fun fromIdentity(
            snapshot: DeviceIdentitySnapshot,
            appVersion: String,
            generatedAt: String = nowIsoLocal()
        ): ReportHeader = ReportHeader(
            appVersion = appVersion,
            generatedAt = generatedAt,
            deviceMarketingName = snapshot.marketingName.ifBlank { snapshot.modelCode },
            model = snapshot.modelCode.ifBlank { "Unknown model" },
            androidRelease = snapshot.androidRelease.ifBlank { "Unknown" },
            apiLevel = snapshot.androidSdkInt,
            securityPatch = snapshot.securityPatch.ifBlank { "Unknown" }
        )

        /**
         * Header from [Build] fields directly (the legacy
         * LabRepository.generateReport path, which has no identity
         * repository at hand). Same shape, coarser marketing name.
         */
        fun fromBuild(
            appVersion: String,
            generatedAt: String = nowIsoLocal()
        ): ReportHeader = ReportHeader(
            appVersion = appVersion,
            generatedAt = generatedAt,
            deviceMarketingName = Build.MODEL.orEmpty().ifBlank { "Unknown model" },
            model = Build.MODEL.orEmpty().ifBlank { "Unknown model" },
            androidRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "Unknown" },
            apiLevel = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty().ifBlank { "Unknown" }
        )
    }
}

data class ReportModel(
    val header: ReportHeader,
    val sections: List<ReportSection>,
    val includeSensitive: Boolean,
    /** Rows dropped because they are sensitive and the switch is off. */
    val sensitiveExcludedCount: Int,
    val schemaVersion: Int = REPORT_SCHEMA_VERSION,
    /** W10.4 — the PDF title line (default keeps the W10.1 hardware report). */
    val title: String = "Rubidium Hardware Report"
) {
    val moduleCount: Int get() = sections.size
    val rowCount: Int get() = sections.sumOf { it.rows.size }
}

/**
 * W10.1 — builds a [ReportModel] from Lab module specs. Pure: no
 * Android calls except through the header already passed in, so it
 * is fully unit-testable on the JVM.
 */
object ReportModelBuilder {

    /** A module whose snapshot never arrived within the timeout. */
    fun notCollectedSection(moduleId: String, title: String, group: String): ReportSection =
        ReportSection(
            moduleId = moduleId,
            title = title,
            group = group,
            summary = "No data available",
            rows = emptyList(),
            emptyNote = "Not collected — no data was available within 5 s."
        )

    fun fromModules(
        modules: List<LabModuleSpec>,
        header: ReportHeader,
        includeSensitive: Boolean,
        testsSnapshot: HardwareTestSuiteState? = null
    ): ReportModel {
        var excluded = 0
        val sections = modules.map { mod ->
            val module = if (mod.id == "tests" && testsSnapshot != null) {
                enrichTestsModule(mod, testsSnapshot)
            } else {
                mod
            }
            val rows = mutableListOf<ReportRow>()
            val allGroups = module.specGroups + LabSpecGroupData(
                id = "advanced",
                title = "Advanced",
                rows = module.advancedSpecs
            )
            allGroups.forEach { group ->
                group.rows.forEach { row ->
                    if (row.isSensitive && !includeSensitive) {
                        excluded++
                    } else {
                        rows += row.toReportRow()
                    }
                }
            }
            val emptyNote = when {
                rows.isEmpty() && module.specGroups.flatMap { it.rows }.any { it.isSensitive } ->
                    "All rows in this module are sensitive and were excluded."
                rows.isEmpty() -> "No rows in this module."
                else -> null
            }
            ReportSection(
                moduleId = module.id,
                title = module.name,
                group = module.group.title,
                summary = module.shortSummary,
                rows = rows,
                emptyNote = emptyNote
            )
        }
        return ReportModel(
            header = header,
            sections = sections,
            includeSensitive = includeSensitive,
            sensitiveExcludedCount = excluded
        )
    }

    private fun LabSpecEntry.toReportRow(): ReportRow {
        // Unsupported rows carry no real value: the writers must show
        // "Not on this device", never the catalog placeholder.
        val availability = when {
            isUnsupportedRow -> ReportRowAvailability.Unsupported
            isLimitedAffected -> ReportRowAvailability.Limited
            else -> ReportRowAvailability.Available
        }
        return ReportRow(
            label = label,
            value = if (isUnsupportedRow) "Not on this device" else value,
            sensitive = isSensitive,
            availability = availability
        )
    }

    /**
     * The "tests" module's catalog rows are generic; replace them with
     * the real suite state from the TestRepository (same enrichment the
     * old fake generateReport did — moved here so every writer shares
     * it). Pure: the snapshot is passed in, nothing is read here.
     */
    fun enrichTestsModule(
        module: LabModuleSpec,
        snapshot: HardwareTestSuiteState
    ): LabModuleSpec {
        val groups = snapshot.groupedItems.map { (group, items) ->
            LabSpecGroupData(
                id = "tst_${group.name.lowercase()}",
                title = group.title,
                rows = items.map { item ->
                    val mvLabel = item.latestResult?.measuredValues
                        ?.takeIf { it.isNotEmpty() }
                        ?.entries
                        ?.joinToString(", ") { "${it.key}: ${it.value}" }
                    LabSpecEntry(
                        id = "tst_item_${item.def.id}",
                        label = item.def.title,
                        value = if (mvLabel != null) {
                            "${item.effectiveStatus.label} · $mvLabel"
                        } else {
                            item.effectiveStatus.label
                        }
                    )
                }
            )
        }.toMutableList()

        val perfRows = mutableListOf<LabSpecEntry>()
        val perfItems = snapshot.items.filter { it.def.group == TestGroup.PERFORMANCE }
        perfItems.forEach { item ->
            val runs = snapshot.benchmarkHistory[item.def.id].orEmpty()
            val latestMetrics = item.latestResult?.measuredValues
                ?.takeIf { it.isNotEmpty() }
                ?.entries
                ?.joinToString(", ") { "${it.key}: ${it.value}" }
            if (latestMetrics != null || runs.isNotEmpty()) {
                val historyLabel = runs.take(3).joinToString(" | ") { run ->
                    val sec = run.secondaryLabel?.let { " ($it)" }.orEmpty()
                    "${run.primaryLabel}$sec"
                }
                val combined = listOfNotNull(
                    latestMetrics?.takeIf { it.isNotBlank() },
                    historyLabel.takeIf { it.isNotBlank() }?.let { "History: $it" }
                ).joinToString(" · ")
                perfRows += LabSpecEntry(
                    id = "tst_perf_${item.def.id}",
                    label = item.def.title,
                    value = combined.ifBlank { item.effectiveStatus.label }
                )
            }
        }
        if (perfRows.isNotEmpty()) {
            perfRows += LabSpecEntry(
                id = "tst_perf_scope_note",
                label = "Scope",
                value = "Scores and timings are relative to this app only"
            )
            groups += LabSpecGroupData(
                id = "tst_performance_benchmarks",
                title = "Performance benchmarks (relative to this app only)",
                rows = perfRows
            )
        }

        return module.copy(
            heroValue = "${snapshot.testedCount} / ${snapshot.totalCount}",
            heroUnit = "tested",
            shortSummary = "${snapshot.passCount} passed · ${snapshot.failCount} failed · " +
                "${snapshot.skippedCount} skipped",
            specGroups = groups
        )
    }
}
