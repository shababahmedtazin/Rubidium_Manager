# IMEI lookup providers — STEP 0 research (W10.3)

Researched 2026-12-06 before any W10.3 code was written. Rule followed
throughout: **no endpoint, field, price or term is written here from
memory — only what the provider's own current documentation says.**
Where the docs were unreachable or forbade the use, the provider is
marked DISABLED and the app does not call it.

## Verdict at a glance

| Provider | Use | Status | Why |
|---|---|---|---|
| Osmocom TAC database (offline CSV) | TAC → brand/model | **ENABLED** | CC-BY-SA 3.0, free to ship, no network, only the 8-digit TAC is looked up locally |
| Verified TAC supplement (offline JSON) | TAC → brand/model for the brands Osmocom lacks | **ENABLED** | TACs verified against Grameenphone's supported-devices page; separate asset, never edits the Osmocom file |
| imeicheck.com free TAC API | TAC → brand/model | **DISABLED** | Requires the full 15-digit IMEI (no bare TAC) and its terms forbid calls from a mobile app (server-only) |
| imei.info API v5 | Blacklist / device info | **DISABLED** | API v5 exists, but its endpoint reference sits behind a dashboard login — no public endpoint/auth/response docs could be read, so nothing is implemented (do not guess) |
| IMEI.org custom API | Paid GSMA blacklist check | **ENABLED (optional, user's own key)** | Public docs with endpoints, key auth, per-service prices; disabled until the user adds their own key in Settings |

## 1. Osmocom TAC database — ENABLED (offline)

- **Source:** http://tacdb.osmocom.org/ — "How can I access this data?"
  links to CSV / JSON / SQLITE exports.
- **Download used:** http://tacdb.osmocom.org/export/tacdb.csv,
  fetched 2026-12-06. **3,186,491 bytes, 22,527 records, 22,524
  unique TACs** (plus a 1-line copyright header and a header row —
  3 records are duplicates of another TAC differing only by a
  leading space in the TAC field; the parser keeps the first).
  Verified by parsing the shipped file with the production parser
  (`TacCsvParser`): 22,524 rows, 0 skipped. Shipped whole as
  `app/src/main/assets/tac_db.csv` — the full file is only ~3 MB, so
  no brand filtering was needed; filtering would have lost coverage
  for arbitrary seller phones, which is the point of the check.
- **Licence:** CC-BY-SA v3.0 unported (stated on tacdb.osmocom.org and
  in the CSV's first line: "Osmocom TAC database under CC-BY-SA v3.0
  (c) Harald Welte 2016"). Attribution is shipped in About →
  Licenses & data sources and in `docs/blockers.md` (W10.3). Any
  redistribution of the app must keep that attribution; the data
  itself is not re-licensed.
- **Format (CSV, 8 columns):** `tac,name,name,contributor,comment,
  gsmarena,gsmarena,aka` — i.e. TAC (8 digits, kept as a string:
  leading zeros exist, e.g. `01194800`), manufacturer, model,
  contributor, comment, GSMArena model URL, GSMArena brand URL,
  also-known-as names (quoted, comma-separated, may span lines).
  The parser in `OfflineTacProvider` handles quoted fields and
  embedded newlines; malformed rows are skipped and counted, never
  trusted.
- **What data leaves the phone:** nothing. The lookup runs entirely
  on-device against the bundled file. Only the 8-digit TAC is ever
  used as a lookup key, and only in memory.
- **Limits:** community-maintained, not the official GSMA list; a
  TAC can be missing (new models) or map to an older marketing
  name. A missing TAC is reported as Unknown with the reason
  "not in offline database", never as a match. A TAC identifies the
  model a number range was allocated to; it does not prove a
  particular phone is genuine.
- **Coverage gap (measured 2026-12-06 on the shipped file):**
  the database skews heavily to old phones — Nokia 7,559,
  Motorola 2,636, Samsung 1,441, Huawei 117 — but Xiaomi 17,
  Google 7, OnePlus 9, Oppo 3, and **zero rows for Nothing,
  CMF, Vivo, Realme, Infinix, Tecno, itel, HMD**. Most phones
  sold in Bangladesh today (Xiaomi / Vivo / Oppo / Realme /
  Infinix / Nothing) will therefore come back Unknown from the
  offline lookup, including Shabab's own Nothing Phone (4a).
  No other freely downloadable, openly-licensed TAC database
  was found (checked 2026-12-06: 51Degrees needs a licence key,
  HiCellTek forbids redistribution, IMEI Check Pro / imeicheck.com
  are paid APIs). The GSMA's own Device Database is restricted
  to GSMA partners and commercial licensees. So the offline
  lookup is honest but limited: it catches mismatches on
  Samsung / Apple / Motorola / Nokia / Huawei-era phones and
  says Unknown for the rest. The UI must say "Unknown — not in
  the offline database" and never imply the phone is fake or
  genuine from that alone.
- **Partially closed 2026-12-06 (finishing pass):** the verified
  TAC supplement (§1b) now covers Nothing/CMF, Vivo, Realme,
  Infinix and Tecno. itel and HMD are still uncovered, as are
  Xiaomi (17 rows), Google (7) and OnePlus (9) beyond what
  Osmocom already has.

## 1b. Verified TAC supplement — ENABLED (offline)

- **Source:** Grameenphone's WiFi-calling supported-devices page
  (https://www.grameenphone.com/wifi-calling-supported-devices) —
  the operator's own table of Producer / Model / TAC. Read from
  the page's table via search-result snippets on 2026-12-06 (the
  page itself could not be fetched directly that day). TAC
  35025530 (Nothing Phone (4a)) is independently confirmed by
  mymobile.com.au.
- **Shipped file:** `app/src/main/assets/tac_supplement.json`
  (19 KB, version 1) — **109 TACs across 80 models**: Nothing 34
  (incl. CMF Phone 1 / Phone 2 Pro), realme 29, Infinix 14,
  Tecno 14, Vivo 18. Every TAC is 8 digits, unique in the file,
  and absent from `tac_db.csv` — verified programmatically when
  the file was written (0 overlap with the 22,524 Osmocom TACs).
  The Osmocom file itself is NEVER edited; the supplement is a
  separate asset.
- **Format (JSON):** `{"version": 1, "source": "…", "note": "…",
  "entries": [{"tac", "brand", "model", "marketing_name",
  "source"}]}`. `marketing_name` is the real marketing name
  (explicit on CMF rows: "CMF Phone 1", not "Nothing CMF Phone
  1"); when absent it defaults to `"$brand $model"`. The
  per-entry `source` records where that TAC was verified
  ("grameenphone.com", or "grameenphone.com; mymobile.com.au"
  for 35025530).
- **Wiring:** `TacLookupService(context)` builds a
  `CompositeTacProvider(SupplementTacProvider, OfflineTacProvider)`
  — the supplement is tried first, Osmocom second. Both are
  offline, so no new privacy surface: only the 8-digit TAC is
  ever used as a lookup key, in memory. The single-provider
  constructor is unchanged (tests still inject a fake provider).
- **Parser:** `SupplementTacParser` (pure, unit-tested) — same
  rules as the CSV parser: malformed rows (wrong TAC, blank
  brand/model, duplicates) are skipped and counted, first row
  wins on a duplicate TAC. The provider loads lazily, once, like
  `OfflineTacProvider`.
- **What a match means:** exactly what §1 says — a TAC
  identifies the model a range was allocated to; it never proves
  a phone is genuine. The IMEI-step UI already says this
  ("Unknown … does not mean the phone is fake"; a Different
  result "can mean" a cloned/swapped IMEI, never "is fake").
  The supplement changes only which TACs resolve, not the
  wording.
- **Known gap:** the Grameenphone page lists more Vivo rows than
  the snippets exposed (the Y-series gap between Y03 and Y21d).
  Add them only after verifying each TAC from the page — never
  invent a TAC. itel / HMD remain uncovered entirely.

## 2. imeicheck.com free TAC API — DISABLED

- **Docs read:** https://imeicheck.com/imei-tac-database-info/
  (page updated 10 November 2026, read 2026-12-06).
- **Endpoint:** `GET https://alpha.imeicheck.com/api/free_with_key/
  modelBrandName?key=YOUR_KEY&imei=<15-digit IMEI>&format=json`
- **Auth:** free key issued by hand by email (one key per website or
  app), sent as the `key` query parameter.
- **Request fields:** `key` (required), `imei` — a 15-digit IMEI
  with a valid check digit (required), `format=json`.
- **Response fields:** `status` (`"succes"` — spelled this way — on
  success, `"rejected"` + `"INVALID IMEI"` otherwise),
  `object.brand`, `object.model`, `object.name` (model name),
  `result` (same data as an HTML string), `imei` (echoed),
  `count_free_checks_today`, `readPerformance`.
- **Errors:** 400 `"Invalid TAC number."` (TAC not found),
  400 `"ERR: Invalid TAC, ..."` (same unknown IMEI re-sent within
  24 h), 403 `{"error":"Invalid key."}`, 429 `"Too many
  requests..."` + `Retry-After` (over 30/min), 429 `"Too many
  invalid TAC attempts..."` (temporary block after repeated unknown
  TACs).
- **Quota / price:** free key, 30 requests per minute per key; a
  daily limit may be set when the key is issued. Complete database
  available as a paid SQL file (price on request).
- **Terms for app use (Free TAC API Terms v2, November 2026) —
  these are why it is DISABLED:**
  1. "Call the API only from your own server, never from browser
     JavaScript or a mobile app." A key found in public code is
     replaced. Rubidium has no server, so there is nowhere legal
     to call it from.
  2. The API **does not accept a bare 8-digit TAC** — it requires
     the full 15-digit IMEI. That breaks this slice's privacy rule
     (only the TAC ever leaves the phone for a model lookup).
  3. Results may only be shown to the app's own users, with
     "Source: imeicheck.com" credit; no resale, no bulk lookups,
     no caching to build a database; every request is logged (key,
     IP, IMEI/TAC, result, time) and kept up to 2 years.
- **What would have left the phone:** the full IMEI + the user's IP
  to imeicheck.com's server, logged for up to 2 years.
- **Decision:** DISABLED. No `OnlineTacProvider` is implemented
  for it, and no key field for it exists in Settings. The offline
  Osmocom database is the model lookup. If Shabab later runs a
  server, the endpoint above is documented here for that work.

## 3. imei.info API v5 — DISABLED (docs behind login)

- **What exists:** imei.info announced "IMEI.info API Version 5"
  (https://www.IMEI.info/news/new-imeiinfo-api-version-5/): a
  dashboard at https://dash.imei.info/, self-service API key
  management, single and bulk checks (up to 10,000 IMEIs), ~450
  response parameters, a complimentary free trial for registered
  customers. Its free web TAC lookup works without login; its
  blacklist check leads to a paid order page (verified by an
  independent check 22 November 2026: the blacklist check returned
  no free status).
- **What could not be read:** no public endpoint reference — no
  base URL, no path, no auth header/parameter, no request/response
  field list, no price list — is reachable without a dashboard
  account. The v5 docs are inside the dashboard.
- **Decision:** DISABLED. An API is not implemented from a news
  post. Shabab can register at dash.imei.info, read the v5 docs,
  and then this section can be completed with real endpoints. Until
  then, no imei.info code, key field, or endpoint exists in the app.

## 4. IMEI.org custom API — ENABLED (optional paid blacklist check)

Chosen as the blacklist provider because its API documentation is
public and complete enough to implement against. It is **disabled
until the user adds their own key** in Settings → Profile → IMEI →
Lookup providers; without a key the paid check UI is hidden.

- **Docs read:** https://imei.org/index.php/api-connect and
  https://imei.org/index.php/pricing (read 2026-12-06).
- **Base URL:** `https://api-client.imei.org/api/` (the docs'
  examples use `http://`; the app uses HTTPS only — see
  `BlacklistProvider`, which refuses non-HTTPS).
- **Auth:** API key generated automatically on registration, in the
  account settings; sent as the `apikey` query parameter.
- **Endpoints:**
  - `GET /api/services?apikey={key}` — service list. Response:
    `{"status":1,"response":{"services":[{"id":171,
    "name":"Apple Advanced Check","price":0.15}, ...]}}`.
    The user picks a service ID from this list; the app stores the
    ID the user entered, it never guesses one.
  - `GET /api/submit?apikey={key}&service_id={id}&input={imei}`
    — place an order (one IMEI, charged immediately to the
    account balance). Response: `{"status":1,"response":
    {"services":[{...free-form key/value result fields...}]}}`.
    With `&dontWait=1` it returns only `{"status":1,"orderId":
    123456}`; the app does not use `dontWait` — it submits
    synchronously and parses the returned fields.
  - `GET /api/track?apikey={key}&id={orderId}` — track an order
    by ID (same `services` envelope).
  - `GET /api/balance?apikey={key}` — `{"status":1,"response":
    {"credits":9397.9}}`.
- **Request fields:** `apikey`, `service_id` (from the services
  list), `input` (the full IMEI — a blacklist check cannot be
  done from the TAC alone, so the full IMEI is sent only after
  the user confirms the cost sheet and the disclosure).
- **Response fields:** free-form per service — there is no fixed
  blacklist schema in the public docs. The example services
  return fields such as `Model`, `IMEI` (masked), `Serial
  Number`, `Warranty Status`, `FMI`, `iCloud`, `Simlock`. The
  app's parser (`BlacklistResponseParser`) scans the returned
  fields for blacklist signals (a field whose name contains
  "blacklist" whose value says clean / not blacklisted /
  blacklisted / lost / stolen / blocked) and maps to
  Clean / Blacklisted / Unknown. Anything it cannot recognise
  is Unknown with the reason "unrecognised response" — never a
  guessed Clean. **Only the parsed status + date are kept; the
  raw provider response is never cached or stored.**
- **Price:** per-service, from the services list. The docs'
  example: "Apple Carrier + GSMA Blacklist Check" (id 30)
  $0.05; the pricing page lists carrier blacklist checks at
  $0.01–$0.05 depending on package (Bronze $0.05, Silver $0.04,
  Gold $0.03 for most; NTT DOCOMO / Rakuten $0.01). The cost
  confirmation sheet therefore shows "≈ $0.01–0.06 per check,
  billed by IMEI.org" — the exact price is whatever the
  service ID the user chose costs on their account. A rejected
  order is refunded to the balance automatically (per the
  DHRU-API docs for the same family of services); the app
  makes no price promise beyond the range.
- **Terms for app use:** account registration + funded balance
  required; API key is per-account, generated in account
  settings; the service is a reseller-style API (DHRU/GSMGenie
  compatible). No published rate limit was found in the docs
  read — the app sends at most one request per user tap, with
  one retry on 5xx only.
- **What data leaves the phone:** the full 15-digit IMEI, the
  user's API key, and the chosen service ID, sent over HTTPS to
  `api-client.imei.org` — only after the user taps the check,
  confirms the cost sheet, and reads the disclosure "This sends
  your IMEI to IMEI.org". Nothing is sent in the background, and
  the key is stored encrypted (Keystore AES-GCM) on-device.
- **Caveats:** IMEI.org is a commercial reseller API, not the
  GSMA's own Device Check; its blacklist data comes from its
  upstream sources. A "Clean" here means "not reported to the
  sources this service queries", not a guarantee the phone is
  clean — the UI says so.

## 5. What the app sends, in one place

| Action | Trigger | Sent where | Data sent |
|---|---|---|---|
| TAC model lookup | "Look up model" tap | nowhere (on-device CSV) | nothing leaves the phone |
| Online TAC lookup | — | — | DISABLED, no provider |
| NEIR SMS / USSD / web | user taps a method | BTRC NEIR (16002 / *16161# / neir.btrc.gov.bd) | the IMEI the user typed (SMS body `KYD <IMEI>`, or pasted by the user on the NEIR site) |
| Paid blacklist check | user taps + confirms cost sheet | `https://api-client.imei.org` | full IMEI + user's API key + service ID, HTTPS only |

No lookup of any kind runs in the background, on a timer, or
without a tap. IMEI values are never written to logcat (see
`ImeiLogRedaction`, unit-tested) and never added to reports
unless the user opts in per export.
