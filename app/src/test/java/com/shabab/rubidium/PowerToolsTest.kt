package com.shabab.rubidium

import com.shabab.rubidium.data.real.powertools.HiddenCodeKind
import com.shabab.rubidium.data.real.powertools.HiddenCodeRisk
import com.shabab.rubidium.data.real.powertools.HiddenCodes
import com.shabab.rubidium.data.real.powertools.NetworkVerdictKind
import com.shabab.rubidium.data.real.powertools.SystemProps
import com.shabab.rubidium.data.real.powertools.computeNetworkVerdict
import com.shabab.rubidium.data.real.powertools.diffProps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemPropsTest {

    @Test fun parseBasicDump() {
        val dump = """
            [ro.product.model]: [Nothing Phone (3a)]
            [ro.build.version.sdk]: [36]
            [ro.product.brand]: [Nothing]
        """.trimIndent()
        val props = SystemProps.parseGetpropDump(dump)
        assertEquals(3, props.size)
        assertEquals("Nothing Phone (3a)", props["ro.product.model"])
        assertEquals("36", props["ro.build.version.sdk"])
    }

    @Test fun parseKeepsEmptyValues() {
        val dump = "[ro.empty]: []\n[ro.filled]: [x]"
        val props = SystemProps.parseGetpropDump(dump)
        assertEquals(2, props.size)
        assertEquals("", props["ro.empty"])
    }

    @Test fun parseMultilineValueJoined() {
        val dump = "[ro.multiline]: [first line\nsecond line\nthird line]\n[ro.next]: [y]"
        val props = SystemProps.parseGetpropDump(dump)
        assertEquals(2, props.size)
        assertEquals("first line\nsecond line\nthird line", props["ro.multiline"])
        assertEquals("y", props["ro.next"])
    }

    @Test fun parseSkipsJunkLines() {
        val dump = "not a prop line\n[ro.a]: [1]\n[malformed\n[ro.b]: [2]"
        val props = SystemProps.parseGetpropDump(dump)
        assertEquals(mapOf("ro.a" to "1", "ro.b" to "2"), props)
    }

    @Test fun parseBlankDumpIsEmpty() {
        assertTrue(SystemProps.parseGetpropDump("").isEmpty())
        assertTrue(SystemProps.parseGetpropDump("   \n").isEmpty())
    }

    @Test fun diffAddedRemovedChanged() {
        val old = mapOf("a" to "1", "b" to "2", "c" to "3")
        val new = mapOf("a" to "1", "b" to "20", "d" to "4")
        val diff = diffProps(old, new)
        assertEquals(listOf("d"), diff.added.map { it.key })
        assertEquals(listOf("c"), diff.removed.map { it.key })
        assertEquals(listOf("b"), diff.changed.map { it.key })
        assertEquals("2", diff.changed.first().oldValue)
        assertEquals("20", diff.changed.first().newValue)
        assertEquals(3, diff.totalChanges)
        assertFalse(diff.isEmpty)
    }

    @Test fun diffIdenticalIsEmpty() {
        val props = mapOf("a" to "1", "b" to "2")
        assertTrue(diffProps(props, props).isEmpty)
    }

    @Test fun diffAsTextListsSections() {
        val diff = diffProps(mapOf("a" to "1"), mapOf("a" to "2", "b" to "3"))
        val text = diff.asText()
        assertTrue(text.contains("Changed (1)"))
        assertTrue(text.contains("Added (1)"))
        assertTrue(text.contains("a: 1 → 2"))
    }

    @Test fun redactionRegex() {
        assertTrue(SystemProps.isSensitiveKey("ro.serialno"))
        assertTrue(SystemProps.isSensitiveKey("ro.boot.serialno"))
        assertTrue(SystemProps.isSensitiveKey("persist.sys.imei"))
        assertTrue(SystemProps.isSensitiveKey("ro.ril.meid"))
        assertTrue(SystemProps.isSensitiveKey("wifi.interface.mac"))
        assertTrue(SystemProps.isSensitiveKey("net.bt_addr"))
        assertTrue(SystemProps.isSensitiveKey("persist.sys.wifi_mac_addr"))
        assertFalse(SystemProps.isSensitiveKey("ro.product.model"))
        assertFalse(SystemProps.isSensitiveKey("persist.sys.usb.config"))
        assertEquals("•••", SystemProps.displayValue("ro.serialno", "ABC123", showSensitive = false))
        assertEquals("ABC123", SystemProps.displayValue("ro.serialno", "ABC123", showSensitive = true))
        assertEquals("36", SystemProps.displayValue("ro.build.version.sdk", "36", showSensitive = false))
    }

    @Test fun searchMatchesKeyOrValue() {
        val props = mapOf("ro.product.model" to "Nothing Phone (3a)", "ro.build.version.sdk" to "36")
        assertEquals(1, SystemProps.searchProps(props, "model").size)
        assertEquals(1, SystemProps.searchProps(props, "nothing phone").size)
        assertEquals(1, SystemProps.searchProps(props, "36").size)
        assertEquals(2, SystemProps.searchProps(props, "").size)
        assertEquals(0, SystemProps.searchProps(props, "zzz").size)
    }
}

class HiddenCodesTest {

    private val sampleJson = """
        {
          "codes": [
            {"code": "*#06#", "title": "Show IMEI", "description": "d", "kind": "dialer", "risk": "Low", "manufacturers": []},
            {"code": "*#0*#", "title": "Samsung test", "description": "d", "kind": "dialer", "risk": "Low", "manufacturers": ["samsung"]},
            {"code": "com.android.settings/.RadioInfo", "title": "Radio info", "description": "d", "kind": "activity", "component": "com.android.settings/.RadioInfo", "risk": "Low"},
            {"code": "", "title": "No code", "description": "d", "kind": "dialer", "risk": "Low"},
            {"code": "*#999#", "title": "Bad kind", "description": "d", "kind": "explode", "risk": "Low"},
            {"code": "*#888#", "title": "Bad risk", "description": "d", "kind": "dialer", "risk": "Extreme"},
            {"code": "com.android.settings/.NoComponent", "title": "Activity w/o component", "description": "d", "kind": "activity", "risk": "Low"}
          ]
        }
    """.trimIndent()

    @Test fun loaderAcceptsValidRejectsMalformed() {
        val result = HiddenCodes.parseHiddenCodes(sampleJson)
        assertEquals(3, result.entries.size)
        assertEquals(4, result.rejectedCount)
        assertEquals("*#06#", result.entries[0].code)
        assertEquals(HiddenCodeKind.DIALER, result.entries[0].kind)
        assertEquals(HiddenCodeRisk.LOW, result.entries[0].risk)
        assertEquals(HiddenCodeKind.ACTIVITY, result.entries[2].kind)
        assertEquals("com.android.settings/.RadioInfo", result.entries[2].component)
    }

    @Test fun loaderHandlesMalformedFile() {
        val result = HiddenCodes.parseHiddenCodes("{not json")
        assertTrue(result.entries.isEmpty())
        assertEquals(0, result.rejectedCount)
    }

    @Test fun manufacturerFilter() {
        val generic = HiddenCodes.parseHiddenCodes(
            """{"codes":[{"code":"*#06#","title":"t","kind":"dialer","risk":"Low","manufacturers":[]}]}"""
        ).entries.first()
        val samsung = HiddenCodes.parseHiddenCodes(
            """{"codes":[{"code":"*#0*#","title":"t","kind":"dialer","risk":"Low","manufacturers":["samsung"]}]}"""
        ).entries.first()
        assertTrue(HiddenCodes.isForManufacturer(generic, "Nothing", "Nothing"))
        assertFalse(HiddenCodes.isForManufacturer(samsung, "Nothing", "Nothing"))
        assertTrue(HiddenCodes.isForManufacturer(samsung, "Samsung", "samsung"))
        assertTrue(HiddenCodes.isForManufacturer(samsung, "SAMSUNG", "Galaxy"))
    }

    @Test fun parseComponent() {
        assertEquals(
            "com.android.settings" to "com.android.settings.RadioInfo",
            HiddenCodes.parseComponent("com.android.settings/.RadioInfo")
        )
        assertEquals(
            "com.example" to "com.example.Full",
            HiddenCodes.parseComponent("com.example/com.example.Full")
        )
        assertEquals(null, HiddenCodes.parseComponent("no-slash"))
        assertEquals(null, HiddenCodes.parseComponent("pkg/"))
    }
}

class NetworkVerdictTest {

    @Test fun normalWhenClean() {
        val verdict = computeNetworkVerdict(userCaCount = 0, proxySet = false, vpnActive = false)
        assertEquals(NetworkVerdictKind.NORMAL, verdict.kind)
        assertEquals(1, verdict.reasons.size)
    }

    @Test fun reviewOnUserCa() {
        val verdict = computeNetworkVerdict(userCaCount = 2, proxySet = false, vpnActive = false)
        assertEquals(NetworkVerdictKind.REVIEW, verdict.kind)
        assertTrue(verdict.reasons.any { it.contains("2 user-installed certificates") })
    }

    @Test fun reviewOnProxy() {
        val verdict = computeNetworkVerdict(userCaCount = 0, proxySet = true, vpnActive = false)
        assertEquals(NetworkVerdictKind.REVIEW, verdict.kind)
        assertTrue(verdict.reasons.any { it.contains("proxy") })
    }

    @Test fun reviewOnVpn() {
        val verdict = computeNetworkVerdict(userCaCount = 0, proxySet = false, vpnActive = true)
        assertEquals(NetworkVerdictKind.REVIEW, verdict.kind)
        assertTrue(verdict.reasons.any { it.contains("VPN") })
    }

    @Test fun reviewListsAllReasons() {
        val verdict = computeNetworkVerdict(userCaCount = 1, proxySet = true, vpnActive = true)
        assertEquals(3, verdict.reasons.size)
    }
}
