# Dämdi for Android

Customer application for Android 9 and newer. Start the sibling Damdi development stack first. Verify that the gateway returns a list from `/api/restaurants`. Use JDK 17 or 21, Android SDK 35 and the included Gradle wrapper. Set ANDROID_HOME or sdk.dir in local.properties.

## Switching environments

```sh
./gradlew installDebug
DAMDI_DEBUG_API=http://192.168.1.72:8080 ./gradlew installDebug
adb reverse tcp:8080 tcp:8080
DAMDI_DEBUG_API=http://127.0.0.1:8080 ./gradlew installDebug
./gradlew assembleStaging
./gradlew assembleRelease
./gradlew bundleRelease
```

The default debug host is http://10.0.2.2:8080 for the emulator. Replace the LAN example with the development machine address. The reverse port command provides a USB alternative. Only debug opts into cleartext. Use test accounts on trusted development networks.

Set each value in ignored local.properties or an environment variable. Environment variables win. Replace ENV with DEBUG, STAGING or RELEASE.

| Setting | Value |
|---|---|
| DAMDI_ENV_API | Gateway origin, HTTPS for staging and release |
| DAMDI_ENV_TILES | HTTPS raster XYZ template with {z}, {x}, {y} |
| DAMDI_ENV_CREDIT | Plain text provider attribution including © OpenStreetMap contributors for OSM data |
| DAMDI_STORE | Absolute path to an external keystore |
| DAMDI_STORE_PASSWORD, DAMDI_ALIAS, DAMDI_KEY_PASSWORD | Local signing credentials or masked CI secrets |

Staging and release are R8 builds. Staging needs a separate test deployment. Without configuration these builds use reserved .invalid hosts and are unsigned. Supply **all** endpoint values before distribution. Never put private provider credentials in a client. BuildConfig is readable by anyone with the APK. Restrict public tile tokens at the provider.

MapLibre uses the web app's 256 px raster format. Debug uses the standard OpenStreetMap tiles with visible credit. The [OSMF tile policy](https://operations.osmfoundation.org/policies/tiles/) offers best-effort access, no guaranteed free quota, no bulk downloads or prefetch. Staging and release require a deployment-owned tile endpoint matching web configuration. For self-hosted OSM raster tiles the hosting budget sets capacity and there is no third-party free tier. Show © OpenStreetMap contributors and provide the [copyright and licence notice](https://www.openstreetmap.org/copyright). For a commercial provider configure its required credit and verify mobile usage rights and quotas first. Public OSM tile URLs are rejected in both cloud builds. All pin labels and route legs come from the gateway.

Back up the signing keystore and credentials securely outside this repository. Losing the only copy of a self-managed app signing key can make updates to the published application impossible. Keep test keys separate. The default crash reporter is a no-op behind CrashReporter. Only the exception class reaches that hook. Do not forward raw exceptions, tokens, addresses, chat or signed links.

## Project guide

The single activity hosts three saved tab stacks. Navigation entries own saveable list state. CustomerModel exposes StateFlow and coordinates writes, menu reconciliation and visible-screen refresh. Store encrypts a DataStore snapshot using an Android Keystore key. Menu links are stripped before persistence. Coil resolves hostless paths against the selected gateway and keys pictures by ID. An outstanding purchase and UUID are saved before the POST. Retrying uses that same payload. Clear local app data only after checking unresolved orders.

Design.kt contains the white and dark schemes, Onest typography, flat rows split by hairlines, form fields, loading placeholders and Motion. Use the shared press, fade and travel tokens when adding controls. Violet is the accent: `brand` fills actions, `palette.primary` is the same accent as text, active states and ratings. Lime (`primaryContainer`) marks the customer's own messages. Selection is shown in ink. Add translations under res/values-xx, register the tag in res/xml/locales.xml and add it to the profile picker. Russian is the fallback. Please have a fluent Kazakh reviewer check the kk copy, particularly payment and location language. Catalog content and chat messages use the server's language.

## Release checklist

- Configure both cloud origins, tile templates and attribution. Check HTTPS with `curl --fail --show-error "$DAMDI_RELEASE_API/api/restaurants"` and verify the hostname, certificate chain, expiry and device trust on Android. Inspect the merged manifest for disabled cleartext. Never disable certificate validation.
- Run `./gradlew testDebugUnitTest connectedDebugAndroidTest lintDebug assembleStaging assembleRelease`. Check the signed artifact with apksigner verify. Archive the R8 mapping with the release.
- For smoke testing use an isolated dev tenant, a test signing key and an HTTPS dev gateway trusted by the test device. Point DAMDI_RELEASE_API at that gateway. Never ship test trust roots. Install the minified APK with adb install. Verify guest search, scroll/back, login, profile, dish quantities, basket after restart, pin and manual address, quote, review and place. Confirm a retry creates one order. Use kitchen and courier test actors to advance it, check both live route legs and ETA, then verified photo and one final rating. Exercise the bot, handoff, password change, logout, role rejection and expiry.
- Repeat after network loss and recovery. Test TalkBack, large fonts, reduced motion, dark mode, all languages, denied GPS and predictive back. Collect release frame timing on a mid-range phone with a warm cache and a cold start. Check the merged baseline profile in assets/dexopt and compiler reports in app/build/compose. Do not infer frame timing from compiler counts.

See [the feature checklist and release measurements](VERIFICATION.md) for tested flows and remaining acceptance work.
