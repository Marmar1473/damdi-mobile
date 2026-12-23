# Dämdi Courier for Android

Android 9+, JDK 17 or 21, SDK 35. Set ANDROID_HOME or sdk.dir in local.properties. The courier package is kz.damdi.courier. The customer wrapper, variant settings, Material components, motion, encrypted DataStore, HTTP client, password forms and locale handling were copied into this independent checkout. A cross-repository library would require coordinating publication and customer builds. Keep future security fixes synchronized.

## Switching environments

Start the development stack in the sibling damdi repository with `docker compose -f deploy/compose/docker-compose.yml up -d --build`. Check /api/restaurants on the gateway. Run these Android commands from this directory.

```sh
# Emulator, default gateway http://10.0.2.2:8080
./gradlew installDebug
# Physical device on the same LAN, substitute the host address
DAMDI_DEBUG_API=http://192.168.1.72:8080 ./gradlew installDebug
# USB alternative
adb reverse tcp:8080 tcp:8080
DAMDI_DEBUG_API=http://127.0.0.1:8080 ./gradlew installDebug
```

Use environment variables or ignored local.properties. Prefix API, DARK, LIGHT and CREDIT with DAMDI_DEBUG_, DAMDI_STAGING_ or DAMDI_RELEASE_. The API setting is the gateway origin. Debug alone permits HTTP. Staging and release default to a deliberately invalid HTTPS gateway. Use a device-trusted TLS endpoint for release testing, including uploads. Debug and staging have separate application IDs.

## Simulating offers

Use an isolated seeded stack. Find the current demo password and login helper in ../damdi/scripts/smoke-test.sh. Sign in as courier@damdi.kz. Enable precise location and notifications. In emulator Extended Controls set a fresh position near the restaurant in Astana, for example 51.1670, 71.4240. Go online with no active assignment. Avoid running the courier simulator on the same account.

In separate browser sessions place a nearby order as customer@damdi.kz and advance it as staff@damdi.kz through ACCEPTED and PREPARING, then READY. The default trigger is PREPARING. Keep other couriers offline to control proximity. Check an offer in foreground, then repeat with a new order in background. Default expiry is 45 seconds. A declined order requires another courier for subsequent offers. Use a fresh order to test give-back before pickup. For manual claim use Deliveries while online. The smoke script exercises its own assignments and should run separately.

## Map provider

The [OpenFreeMap FAQ](https://openfreemap.org/) permits commercial use and provides no public SLA. Keep the credit visible and retain native attribution links. Default styles are configured in app/build.gradle.kts. The always-dark switch overrides theme selection. For production, publish licensed Protomaps PMTiles in object storage with range requests and a CDN. Expose the archive through a PMTiles-compatible vector tile server. Host matching Protomaps black and light MapLibre style JSON, glyphs and sprites over HTTPS, pointing each vector source at the server TileJSON. Set DARK, LIGHT and CREDIT for the variant and verify data attribution. A raw archive URL cannot replace a style URL.

## Dispatch and privacy

A location foreground service polls every two seconds while online with slower retries after errors. The location foreground service keeps the shift active while fresh GPS fixes arrive. Without recent fixes, hidden clients poll with background=true. The active assignment list is checked every ten seconds in the background. The server can expire idle availability after roughly 20 minutes. Android GPS, network and fused providers supply fresh fixes. Uploads target four seconds while moving and twenty seconds while stationary. Fixes older than thirty seconds are dropped. Off shift, My location only centers the local map. Keep location enabled, permit notifications and check battery restrictions in Android settings. Process termination, Doze, OEM limits, missing GPS, denied alerts and network loss can delay or lose offers. Reopen to restore from the gateway. No push or boot restart exists.

Offers ignore Back. Actions arm after the entrance. Remaining seconds use the server count and monotonic elapsed time. Android channels control sound and vibration, including silent mode, DND and user overrides. New assignments and pickup readiness also trigger notices. Tapping a high-importance notification returns to the app. Profile opens Android notification settings, the vehicle selector and a direct chat with administrators. No full-screen intent permission is requested. [Android 14 and Play](https://source.android.com/docs/core/permissions/fsi-limits) reserve default access for calling and alarm apps. Screen wake and heads-up presentation are best effort.

Tap or drag the collapsed delivery strip to expand it edge to edge. Back, the chevron or a downward swipe at the start of the timeline returns to the map. Android saved state restores the same assignment. Panning suspends automatic framing until My location is tapped. For a READY order within ARRIVAL_METERS (150 m) of pickup, the collapsed strip also offers the pickup slider. The server still validates the transition.

Before pickup elapsed time starts at creation. After pickup it starts at the PICKED_UP history entry, falling back to creation. LATE_MINUTES in Dispatch.kt is a proposed 30-minute post-pickup threshold. There is no promised deadline. Route ETA excludes kitchen wait. The order DTO omits the customer name, so the timeline uses a localized customer label. Restaurant phone comes from the public restaurant detail request when available. The progress ring uses prepMinutes before pickup and LATE_MINUTES afterwards. Only the active list holds contact details in memory. Encrypted history excludes structured address, phone and comment. The system camera grants access through a private FileProvider URI. An independent unauthenticated PUT client resolves relative targets against the gateway and applies returned headers. Verification alone completes delivery.

## Release checklist

- Configure DAMDI_STORE with an absolute external keystore path, DAMDI_STORE_PASSWORD, DAMDI_ALIAS and DAMDI_KEY_PASSWORD outside source control. Back up the key separately and verify recovery. Without these properties builds are unsigned.
- Set DAMDI_STAGING_API and DAMDI_RELEASE_API to trusted HTTPS origins. Run the following with a connected test device.

```sh
./gradlew assembleDebug testDebugUnitTest connectedDebugAndroidTest
./gradlew assembleStaging assembleRelease bundleRelease
```

- Verify signing with apksigner. Install the minified release against dev TLS. Test login, forced password, role rejection, GPS, foreground and locked-screen offers, accept, decline, expiration, manual claim, pickup, rejected and accepted proof, history, give-back, settings and logout. Inspect R8 mapping and logs for leaks.
- Check both vector styles, attribution, route coordinate order and approximate routes. Exercise rotation, large fonts, TalkBack, system animation scale zero, Russian, English and Kazakh. Check 401, 403, 404, 409, 429 and reconnect.
- Collect release Compose compiler reports in app/build/compose. Generate a baseline profile on a representative device and measure actual frame times, recomposition and battery use during navigation, camera movement and background polling. See VERIFICATION.md for outstanding checks.
