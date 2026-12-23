# Customer acceptance record

20 December 2026. Reference implementation in the sibling damdi checkout. API field and method review used the running services’ /v3/api-docs and docs/api.md. No server source or contract changes.

## Web feature checklist

The first column tracks implemented functionality. The last column describes the evidence and differences.

| Customer flow | Android | Evidence and limitations |
|---|---|---|
| Guest access, registration, sign in, sign out | ✓ | Release login, persisted session across APK replacement and sign out on Pixel. Registration form implemented. The extra smoke customer was created via the local API. |
| Account block, role restriction, forced password change, authenticated password change | ✓ | Code path review. No account was deliberately locked, blocked or reset. |
| Search, cuisine filtering, open-first results, hours, phone, prep estimate | ✓ | Device navigation tested. Filtering is local against cached name and cuisine. Opening hours show configured days. |
| Menu categories, nutrition, stars, dish detail, images and sold out | ✓ | Opened Plov Republic and Lagman. Image loading observed. Signed URL removal covered by JVM test. No incoming web dish URL handling. |
| Persistent single restaurant basket, adjust, replace, reprice and unavailable items | ✓ | Added Lagman on device. Reconciliation, quantity limits and cache serialization tested on JVM. |
| Last delivery point, manual address, pin, GPS, reverse lookup | Partial | Previous address populated on device. GPS permission denial and new-pin lookup need device QA. Map supports taps, no drag gesture. The release tile host needs provisioning. |
| Contact, courier note, cash or demo card, delivery distance, quote and final total | ✓ | Pixel cash checkout showed 2,800 ₸ + 500 ₸ = 3,300 ₸ at 6.9 km. A single local demo order was submitted. Card flow is uncharged and collects no card information. |
| Price conflict and idempotent retries | ✓ | JVM tests exercise 409, re-quote, second confirmation and same-key retry after ViewModel reconstruction. No deliberate disruption of a live purchase. |
| Active orders, history, detail, payment text, status timeline, cancel and repeat | ✓ | Watched one order progress from CREATED through DELIVERED. Repeat uses a single warning for unavailable items and replacement. Cancellation and repeat still need end-to-end tests. |
| Tracking, courier, route, ETA and delivery proof | Partial | Observed tracking and route calls, courier name, updated ETA, delivery status and verified photo on device. Used existing local kitchen, courier and mock verifier flows. Base tiles, marker smoothness and camera framing need visual verification with deployment tiles. |
| Rating prompt, dismissal, final partial ratings | ✓ | Retrofit rejected a nested wildcard request before reaching the gateway. Replaced it with RatingRequest. Installed the corrected minified build, rated the test order and verified four stars from the API. |
| Profile, name, phone, language, theme, about | ✓ | Visited profile. Form edits, per-app locale changes and theme persistence need device QA. |
| Support, history, unread indication, quick prompts, typing and operator | Partial | Read an existing operator thread and sent a quick prompt to a fresh local bot thread. CUSTOMER and BOT were verified. Unread indication updates on profile refresh. Human handoff and 429 UI remain unverified. |
| Marketing, partner recruitment, developer shortcuts, other roles | Excluded | Outside the customer app scope. |

## Release measurements

The release exercise used a Pixel 7 Pro, Android API 37, a local test signing key, adb reverse on 8443 and a temporary domain-scoped trust anchor for the development gateway certificate. That trust overlay was external to the project. No production signing credentials, cloud gateway or production tile provider were supplied.

* One cold start from am start -W took 469 ms. The initial gfxinfo sample had 20 janky frames out of 913 (2.19%).
* After a gfxinfo reset, scrolling, opening a restaurant and navigating back produced 4 janky frames out of 272 (1.47%). Frame times were 5 ms median, 7 ms p90, 8 ms p95 and 23 ms p99. These are small samples. The zero-jank goal remains open.
* UI Automator placed the Plov Republic name at (468, 873) before opening it, after Back and after switching to Orders and returning.
* The smoke APK contained the merged library baseline profile (6,153 bytes plus 711 bytes metadata on the initial build). The corrected release compiler report counted 120 skippable and 142 restartable composables out of 145. Those are static counts. No journey-specific baseline profile was recorded.
* Color contrast calculations using sRGB relative luminance gave 15.07 for ink on paper, 5.07 for muted on paper, 4.67 for white on action, 5.17 for pressed green on action tint, 4.62 for danger on paper, 9.01 for dark muted on dark surface and 9.78 for dark action on ink.

## Remaining release work

- Verify production-equivalent HTTPS and tile configuration, signed builds, real certificates and provider attribution. The crash hook is deliberately unconnected.
- Repeat on a mid-range device with frame traces, touch latency, TalkBack, font scaling, predictive back and reduced motion. Current glass styling uses translucent or solid surfaces without backdrop blur. Checkout uses inline fields. The dish detail is a bottom-aligned navigation destination.
- Validate offline startup, process death, timeouts, 401 recovery, password changes, role gates, and network disruption at order submission. Lockout messages use Retry-After, lockedUntil or the server minute hint. Some field validation text comes directly from the server.
- Review Kazakh language resources with a fluent speaker. Backend catalog and chat copy are displayed as received.
- The release smoke test spanned two minified builds due to the rating fix. Later changes to navigation reset, unread indication, error presentation, formatting, icon and distance calculation require a fresh full acceptance run before distribution.

## Test and build evidence

- Six JVM checks passed. They cover cache redaction, basket limits and reconciliation, stable row identity, lost-response retries, price conflicts and eager Retrofit validation.
- Three Compose instrumentation tests passed on the connected Pixel. Login, add-to-basket and checkout navigation, and saved-list restoration used controlled data. The purchase itself was exercised against the local dev gateway in the minified app. The instrumentation APK uses Espresso 3.8.0-alpha04 because the earlier Espresso runtime failed on this device while reflecting on InputManager.
- All three resource sets contain 132 matching string or plural entries. The formatting placeholders agree. This is not a linguistic review.
- The merged staging and release manifests disable cleartext and contain no test network security configuration. Unconfigured cloud builds deliberately point at .invalid hosts.
- The host kernel recorded out-of-memory process kills while Gradle and temporary SDK setup were running. A separate compiler daemon was stopped, the temporary emulator download removed and builds restricted to one worker with in-process Kotlin compilation. No matching Android crash entry was observed.
- The final Gradle run completed all 194 tasks successfully with testDebugUnitTest, assembleDebug, assembleDebugAndroidTest, lintDebug, assembleRelease and assembleStaging. Lint reported 0 errors and 16 warnings including version suggestions, API compatibility, navigation keep annotation, backup and the debug-only HTTP configuration. R8 rules retain the navigation enum names.
- The final unsigned release contains a 6,145-byte baseline.prof and 705-byte baseline.profm. Its Compose compiler report lists 121 skippable and 145 restartable composables out of 148. The three device UI tests preceded the last error-state, icon and formatting refinements. The final test APK was compiled again.

## 2026-12-21 · Catalogue localization

Debug build and Android test APK assembled. All 8 unit tests passed.
Pixel 7 Pro, local API, guest. Checked menu descriptions, categories and items while switching RU, KK and EN with the menu open. Rechecked the Japanese cuisine filter across language changes on the final APK.
No instrumentation run or order placed in this pass.

## 2026-12-24 · Restrained design

Colors, Onest font, shapes and layout of every screen follow the web redesign. No change to networking, checkout logic, storage or strings.
Not built: the editing environment had no Android SDK. Kotlin parsed cleanly, Compose calls were not type-checked. Run `./gradlew assembleDebug testDebugUnitTest connectedDebugAndroidTest`, then check light and dark themes, Kazakh with a large font, the basket stepper and checkout on a device.
