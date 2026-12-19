# Courier acceptance record

The checks below describe source coverage. Device and live backend acceptance remain open.

## Web parity

| Courier web capability | Android implementation | Difference or open check |
| --- | --- | --- |
| Login, forced password change, account and sign-out | Customer password forms, role gate, profile and encrypted session | No registration or non-courier workspace |
| Profile, availability and location status | Map control, foreground service, GPS and accuracy permission rationale | Requires precise permission. Offline blocked during assignment. GPS/provider and notification denial recovery need device QA |
| Open offer, distance, cash, server seconds, accept and decline | Full-screen in-app offer, monotonic countdown, background query flag, high-importance notification | System can suppress alerts. No push. Real screen wake unconfirmed |
| Available orders and first-claim conflict | Online list, pickup, destination, payment and manual claim | Live race untested |
| Assigned orders, kitchen state, items, notes, customer phone and address | Deliveries list, dedicated page, dial and long-press copy, external navigation | Map focuses first assignment. No draggable sheet. Customer name and restaurant phone absent from order contract |
| READY pickup and pre-pickup return | Confirmation dialogs. Optional free text limited to 300 characters | No swipe or hold gesture |
| Photo review, upload, pending, rejected and verified | System camera, preview, presigned PUT, status refresh, server-only completion | JPEG camera only. No gallery picker. Refresh normally six seconds versus web pending poll of 1.5 seconds |
| Payment | PAY_ON_DELIVERY uses order total. Offers use cashToCollectMinor | No earnings data |
| Delivery history | Encrypted redacted history, refresh and stable keys | Active assignments require an online fetch after process death |

The contract review used docs/api.md, docs/architecture.md, Spring DTOs, web types, endpoints and courier components. Live springdoc connections failed on 8102 and 8103. The gateway on 8080 was also unreachable. No backend or customer changes.

## Evidence

- Direct Kotlin 2.1 JVM compilation with cached Android SDK 35, local dependency jars, Compose and serialization compiler plugins. Temporary stand-ins supplied generated R and BuildConfig symbols. This bypasses Gradle dependency resolution, KAPT, Hilt generation, packaging and R8.
- JUnit 4 standalone runner passed eight tests covering dispatch state and policies. The fake API uses the real Dispatch object exposed by CourierModel. No Android Keystore integration test.
- SDK AAPT2 compiled main resources. All 89 referenced string IDs exist in Russian, English and Kazakh. A source scan found no prohibited raster host, customer package reference or seed password.
- Debug and release wrapper commands failed at the read-only distribution lock. Installed Gradle with a writable temporary home failed to determine a usable wildcard IP. ADB could not install its listener. Docker socket access was denied.
- No APK, instrumentation result, baseline profile, release frame timings, recomposition measurements or device battery results. No signing key created. The Compose tests cover confirmation and offer controls only.

## Remaining acceptance

Run the README release checklist. In particular validate dark style availability, attribution, contrast, positioning with scaled fonts and map gesture handling. Route refresh uses distance from the last requested origin, not cross-track error. Check process recreation and stale location behavior. The optional sound setting chooses a notification channel and cannot override user notification policy. The foreground service stops if killed and needs a visible launch to restore. Validate camera failure, network loss after acceptance, lockout, reassignments, visibility changes and proof cleanup on physical hardware.
