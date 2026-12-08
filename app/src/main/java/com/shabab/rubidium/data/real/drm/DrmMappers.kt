package com.shabab.rubidium.data.real.drm

// W5.4 — pure DRM helpers, unit-tested. The Widevine property strings
// ("securityLevel", "systemId", "maxHdcpLevel") are the CDM's own keys;
// the values they return are mapped here so the UI never hardcodes them.

/** Widevine "maxHdcpLevel" value → display label. Unknown values pass through. */
fun hdcpLevelName(raw: String?): String = when (raw?.trim()) {
    null, "" -> "—"
    "HDCP_NONE" -> "No HDCP"
    "HDCP_V1" -> "HDCP 1.4"
    "HDCP_V2" -> "HDCP 2.0"
    "HDCP_V2_1" -> "HDCP 2.1"
    "HDCP_V2_2" -> "HDCP 2.2"
    "HDCP_V2_3" -> "HDCP 2.3"
    "HDCP_NO_DIGITAL_OUTPUT" -> "No digital output"
    else -> raw.trim()
}

/** Security level → where the keys live. L1 is the only hardware-TEE level. */
fun securityLevelDetail(level: String?): String = when (level?.trim()?.uppercase()) {
    "L1" -> "Hardware TEE"
    "L3" -> "Software"
    null, "" -> "—"
    else -> level.trim()
}

/** Security level as shown in the hero/pill; "—" when Widevine is absent. */
fun securityLevelLabel(level: String?): String =
    level?.trim().takeUnless { it.isNullOrEmpty() } ?: "—"
