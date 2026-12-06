# Speed-test providers (W6.6)

Researched 2026-12-05 before any provider code was written, per the W6.6
prompt. Sources: measurementlab.net/develop, measurementlab.net/aup,
developers.cloudflare.com/network-quality (get-started + measurement
endpoints), Cloudflare community threads on third-party use of
speed.cloudflare.com.

## NDT7 (Measurement Lab) — ENABLED (default)

- **What it is:** the M-Lab Network Diagnostic Tool v7. Server discovery
  via the Locate API v2 (`https://locate.measurementlab.net/v2/nearest/ndt/ndt7`),
  then a WebSocket (`wss://…/ndt/v7/download` and `…/ndt/v7/upload`) test,
  10 s each way.
- **Allowed use:** M-Lab explicitly welcomes third-party clients —
  "You are welcome to utilize the M-Lab platform by integrating an M-Lab
  measurement client into any application you want"
  (measurementlab.net/develop). No API key, no account.
- **Conditions (AUP, measurementlab.net/aup, last updated 2025-07-15):**
  tests must be actively initiated by the user with informed consent
  given before the test; the consent notice must link to the applicable
  privacy policies (M-Lab's included); no personally identifiable
  information may be stored on the platform; clients must not overload
  the platform (schedule tests reasonably — this app only tests when the
  user taps Start, never in the background).
- **Data collected:** the test traffic itself (throughput samples) and
  the client's IP address as seen by the M-Lab server. M-Lab publishes
  measurement data publicly (anonymised, no PII). The app's disclosure
  before the first test says exactly that.
- **Rate limits:** none published as a hard number; the platform is
  best-effort and asks clients to avoid unintentional overload. One
  user-initiated test at a time, 10 s per direction, is well inside
  normal use.
- **Implementation:** hand-written minimal RFC 6455 WebSocket client
  over `SSLSocket` (no OkHttp in this project — it is commented out in
  `app/build.gradle.kts`). Framing is pure Kotlin and unit-tested;
  the socket layer is a thin wrapper. Locate v2 responses and NDT7
  measurement messages are parsed with `org.json` (Android's built-in
  JSON library — no new dependency; the VM unit tests run it against
  the real `org.json:json:20240303` jar from Maven Central, kept at
  `~/workspace/rb-w6-check/lib/`, because `android.jar`'s org.json is
  a stub).

## Cloudflare speed.cloudflare.com — IMPLEMENTED BUT DISABLED

- **What it is:** `GET https://speed.cloudflare.com/__down?bytes=N` and
  `POST https://speed.cloudflare.com/__up?bytes=N` (the endpoints behind
  Cloudflare's own speed-test page; also `t0–t3.speed.cloudflare.com`
  for parallel connections).
- **Why disabled by default:** Cloudflare's documented path for these
  endpoints is the Network Quality product, which is in private beta and
  requires a Cloudflare account, the Network Quality toggle, and a
  per-test authorization token issued by the developer's own backend
  service (`POST /accounts/{id}/networkquality/token`). This app has no
  backend service and no Cloudflare account, so it cannot use the
  authorized flow. Unauthenticated direct use from a native app is not
  officially confirmed: community reports show repeated unauthenticated
  tests returning **429 Too Many Requests (Retry-After ~3500 s)** for
  non-browser traffic, and Cloudflare staff have not answered the
  third-party native-app question (community threads, Nov 2026).
  Shipping it as a selectable provider would give the user a flaky
  feature that can be rate-limited without warning.
- **Data collected if it were used:** the client's IP address as seen
  by Cloudflare's edge, plus test traffic volume. No account or key is
  involved in the unauthenticated path.
- **To enable later:** either Shabab creates a Cloudflare account and
  wires a token-issuing service (then the provider can send the Bearer
  token the endpoints expect), or he accepts the 429 risk and flips
  the chooser. The `CloudflareProvider` code is complete and stays
  behind the provider chooser until then; the chooser labels it
  "Unavailable — needs a Cloudflare account token".
- **Default provider:** NDT7. The chooser (Settings → Speed test
  provider) offers NDT7 and Cloudflare, with Cloudflare greyed out
  and the reason shown.
