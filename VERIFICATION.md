# Courier acceptance record

The checks below describe source coverage. Device and live backend acceptance remain open.

## Web parity

| Courier web capability | Android implementation | Difference or open check |
| --- | --- | --- |
| Login, forced password change, account and sign-out | Customer password forms, role gate, profile and encrypted session | No registration or non-courier workspace |
| Profile, availability and location status | Map control, foreground service, GPS and accuracy permission rationale | Requires precise permission. Offline blocked during assignment. GPS/provider and notification denial recovery need device QA |
| Open offer, distance, cash, server seconds, accept and decline | Full-screen in-app offer, monotonic countdown, background query flag, high-importance notification | System can suppress alerts. No push. Real screen wake unconfirmed |
| Available orders and first-claim conflict | Online list, pickup, destination, payment and manual claim | Live race untested |
| Assigned orders, kitchen state, items, notes, customer phone and address | Deliveries list, draggable map sheet, dial and long-press copy, external navigation | Map follows the selected assignment. Customer name absent from order contract. Public restaurant details supply the optional restaurant number |
| READY pickup and pre-pickup return | Confirmation dialogs. Optional free text limited to 300 characters | No swipe or hold gesture |
| Photo review, upload, pending, rejected and verified | System camera, preview, presigned PUT, status refresh, server-only completion | JPEG camera only. No gallery picker. Refresh normally six seconds versus web pending poll of 1.5 seconds |
| Payment | PAY_ON_DELIVERY uses order total. Offers use cashToCollectMinor | Earnings are separate from cash collected. See courier analytics below. |
| Delivery history | Encrypted redacted history, refresh and stable keys | Active assignments require an online fetch after process death |

The contract review used docs/api.md, docs/architecture.md, Spring DTOs, web types, endpoints and courier components. The gateway responded during the sheet revision. The public restaurant list contains the phone field. No backend changes.

## Build checks

- Courier Gradle assembleDebug, assembleRelease, lintVitalRelease and testDebugUnitTest passed offline with one worker and a 1450 MiB heap. The minified APK is unsigned. Release lint passed separately on retry.
- All 11 JVM tests passed, including restoration by assignment, slide threshold and the READY-only 150 m shortcut. The dispatch suite uses a fake API. All 98 referenced resource IDs exist in Russian, English and Kazakh.
- The customer map changes passed assembleDebug and all six customer JVM tests. Its interactive map still needs checkout and tracking tests on a device.

## Pixel 7 Pro

The device check uses a temporary, separately installed, debug-key-signed R8 release build. Its data source supplies a sample assignment, simulated pickup, position and route. It uses the real sheet, navigation, theme and MapLibre UI. The fixture and test signing are outside the project. No live assignment was changed.

The Pixel 7 Pro displayed the scooter, both route pins and attribution on the dark vector style. Tap and upward drag opened details. Downward drag and Back restored the map and navigation. The sticky slide changed the sample READY order to PICKED_UP, exposed the photo action and displayed the late treatment. Russian at standard scale and Kazakh at 150% were inspected. The Kazakh deliveries tab label wraps at 150%.

After a gfxinfo reset, one tap, downward swipe, upward swipe and Back sample recorded 534 frames, 4 janky (0.75%), median 5 ms, p95 11 ms and p99 19 ms. This includes map rendering and is a short sample on one device. It does not establish zero jank or performance with live GPS. The temporary package was removed.

## Remaining acceptance

Test live dispatch, GPS movement, photo verification, server reassignment, camera failure, notification denial, process restoration, accessibility services and battery impact. Sign with the production key and profile real routes at 60 and 120 Hz. Route refresh currently uses distance from the previous origin. The service requires a visible launch after process termination.

## 2026-12-21 · Courier analytics and localization

Debug build and Android test APK assembled. All 13 unit tests passed.
Pixel 7 Pro, local API, offline demo courier. Checked RU, KK and EN, 7/30/90 days, scrolling and selecting daily bars. Rechecked metric retention across periods and zero-delivery day selection on the final APK.
GET /api/analytics/courier reports delivery fees for completed orders. Offers retain the supplied restaurant label because they lack a restaurant ID.
No instrumentation run, live GPS or delivery flow tested in this pass.

## 2026-12-23 · Shift notifications, support and vehicle

Debug APK (AWS gateway) and debug Android test APK assembled. All 15 JVM tests passed, including fresh GPS background presence and assignment notification transitions. The Android instrumentation suite was not run.
After updating both backend services, verify profile vehicle persistence and direct support replies. Test offers, manual assignment and READY with screen locked, plus a blocked notification channel. Live device delivery and timing remain unverified.

## 2026-12-23 · Restrained design

Colors, Onest font, shapes and layout of every screen follow the web redesign. No change to networking, dispatch, tracking or strings.
Not built: the editing environment had no Android SDK. Kotlin parsed cleanly, Compose calls were not type-checked. Run `./gradlew assembleDebug testDebugUnitTest`, then check light and dark themes, Kazakh at 150% and the pickup slider on a device.
