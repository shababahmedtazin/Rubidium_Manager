# Wi-Fi permission notes (W6.1)

## The question (from the W6.1 prompt, step 1)

On Android 13+, which of `NEARBY_WIFI_DEVICES` or `ACCESS_FINE_LOCATION`
makes `WifiInfo.ssid` and `getScanResults()` SSIDs non-`"<unknown ssid>"`?
PermissionManager must request the one that works (primary) with the other
as fallback, and the manifest must declare `NEARBY_WIFI_DEVICES` with
`android:usesPermissionFlags="neverForLocation"` ONLY if the probe shows
scan results still contain SSIDs with the flag.

## What was decided without a device

This VM has no phone, so the probe could **not** be run here. The decision
below follows the Android documentation and is marked for on-device
confirmation (see "Probe to run on the phone").

- **Manifest (unchanged):** `NEARBY_WIFI_DEVICES` is declared WITHOUT the
  `neverForLocation` flag (it was already declared that way). With the
  flag, Android treats the permission as location-free, and scan-result
  SSIDs are redacted unless the app also holds a location permission —
  so the flag only helps if the app never needs SSIDs at all, which this
  app does (nearby list, channel graph, Best channel).
- **PermissionManager requests BOTH, location first:** `ACCESS_FINE_LOCATION`
  is the primary (it is the permission that un-redacts SSIDs and BSSIDs
  in scan results on Android 13+), `NEARBY_WIFI_DEVICES` is the companion
  (required for `getScanResults()` on API 33+). The explainer text says
  "Android needs this to show Wi-Fi names".
- **Graceful degradation (already in the models):** without either
  permission, `WifiTelemetry.hasNearbyPermission` is false: SSID/BSSID show
  "Masked until permission", nearby networks show "Hidden network",
  while link speed, standard, channel width and capabilities still show
  (they do not need location). The Wi-Fi analyzer shows its
  NeedsPermission banner instead of fake APs.

## Probe to run on the phone (acceptance for W6.1)

1. Grant only `NEARBY_WIFI_DEVICES` (deny location): open the Wi-Fi
   module — if SSIDs read `"<unknown ssid>"`, location is confirmed
   required; if they show, the flag decision can be revisited.
2. Grant location as well: SSIDs, BSSIDs and the nearby list must match
   Settings → Wi-Fi → network details.
3. Deny both: the NeedsPermission banner must appear with what still
   works; no crash, no fake networks.
4. If step 1 ever shows real SSIDs with the flag declared, switch the
   manifest to `neverForLocation` and re-run this probe.
