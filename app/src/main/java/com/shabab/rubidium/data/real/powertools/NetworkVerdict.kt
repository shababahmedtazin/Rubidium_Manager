package com.shabab.rubidium.data.real.powertools

/**
 * W7.6 — network verdict for the Certificates & network screen.
 *
 * Pure: unit-tested in NetworkVerdictTest.
 *
 * "Looks normal" when there is no user CA and no proxy. "Review" when a
 * user CA is present, a proxy is set, or a VPN is active. Any active
 * VPN counts as "unknown" because Android does not expose which app
 * owns the VPN through the public APIs — so an active VPN is always a
 * reason to review, with the reason spelled out.
 */
enum class NetworkVerdictKind(val label: String) {
    NORMAL("Looks normal"),
    REVIEW("Review")
}

data class NetworkVerdict(
    val kind: NetworkVerdictKind,
    val reasons: List<String>
)

fun computeNetworkVerdict(
    userCaCount: Int,
    proxySet: Boolean,
    vpnActive: Boolean
): NetworkVerdict {
    val reasons = mutableListOf<String>()
    if (userCaCount > 0) {
        reasons += if (userCaCount == 1) {
            "1 user-installed certificate can read your HTTPS traffic"
        } else {
            "$userCaCount user-installed certificates can read your HTTPS traffic"
        }
    }
    if (proxySet) reasons += "An HTTP proxy is set — traffic may pass through it"
    if (vpnActive) {
        reasons += "A VPN is active (Android doesn't say which app runs it)"
    }
    return if (reasons.isEmpty()) {
        NetworkVerdict(NetworkVerdictKind.NORMAL, listOf("No user certificates, no proxy, no VPN."))
    } else {
        NetworkVerdict(NetworkVerdictKind.REVIEW, reasons)
    }
}
