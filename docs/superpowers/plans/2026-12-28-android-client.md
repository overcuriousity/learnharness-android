# LearnHarness Android Client Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An Android app that shows a self-hosted LearnHarness server's web interface, restyled for a 10" black-and-white e-paper tablet, released for Obtainium.

**Architecture:** One activity hosts a WebView. Small pure Kotlin units decide (address, certificate, links, layout width); thin WebView clients apply the decisions. One script and one stylesheet from the app's assets run in the page at document start, only in the top frame and only on the configured server; the script reports back through one origin-bound message channel.

**Tech Stack:** Kotlin (built into AGP 9.5.3), Gradle 9.9.4, JDK 21, compileSdk 37, targetSdk 36, minSdk 29, `androidx.webkit:webkit:1.18.0`. Tests: JUnit 4.13.2, androidx.test (runner 1.7.0, junit 1.3.0, espresso-web and -intents 3.7.0, uiautomator 2.4.1), okhttp `mockwebserver3` and `okhttp-tls` 5.5.1. Look check: Playwright. All verified to resolve and build together.

**Spec:** `docs/superpowers/specs/2026-12-28-android-client-design.md`

## Global Constraints

- No tablet brand or vendor name anywhere: files, app, commits, releases. Write "e-paper tablet".
- Application ID `io.github.overcuriousity.learnharness`, app name "LearnHarness", English texts, licence AGPL-3.0.
- Android 10 (API 29) or newer. No library in the app beyond `androidx.webkit` and what it brings.
- HTTPS only; `usesCleartextTraffic=false`; `allowBackup=false`.
- The app contacts only the configured server: WebView `MetricsOptOut` true and `EnableSafeBrowsing` false in the manifest.
- The LearnHarness server is never changed, and neither are its saved settings.
- No permission other than `INTERNET`.
- Web engine floor: Chrome 111.

## Review Focus

- Server address typed with spaces, capitals, a trailing slash or a pasted page path: spaces, case and slash are cleaned up, a path is refused with a clear message (Task 2).
- Split screen or a resized window: text keeps its size instead of shrinking to fit the full-width layout (Tasks 2 and 6).
- Certificate changes while the app is open and a page reload fails: the change screen appears, never a blank page (Task 3).
- Android kills the app in the background: it reopens on the page last open (Task 3).
- The page's markup changed after an upstream update, so the Settings entry is missing: no script error, the page still works, app settings open from the icon menu (Task 6).

## Files

Kotlin files live in `app/src/main/java/io/github/overcuriousity/learnharness/`.

| File | Responsibility |
|---|---|
| `ServerAddress.kt` | Parse and hold the server origin |
| `CertificateTrust.kt` | Fingerprint and the accept / ask / refuse decision |
| `Links.kt` | Where a navigation goes |
| `PageLayout.kt` | Layout width in CSS pixels |
| `AppSettings.kt` | Everything stored except the login |
| `CredentialStore.kt` | The login, encrypted |
| `PageScript.kt` | Builds the document-start script from the assets |
| `ServerWebViewClient.kt`, `ServerChromeClient.kt` | Apply the decisions to WebView |
| `MainActivity.kt` | WebView, full screen, lifecycle, which screen shows |
| `MessageScreen.kt` | First start, certificate, error screens |
| `SettingsActivity.kt` | App settings |
| `assets/page.js`, `assets/eink.css` | What runs in the page |
| `look/look.mjs` | Look check against a real LearnHarness |
| `scripts/version.sh` | Tag to version name and code |

---

### Task 1: Project that builds, tests and runs on an emulator

**Files:** Create `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, Gradle 9.9.4 wrapper, `.gitignore`, `LICENSE` (copy of LearnHarness's), `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, icon resources, `MainActivity.kt` (empty WebView), `.github/workflows/ci.yml`, `app/src/androidTest/.../LaunchTest.kt`.

**Produces:** debug builds use application ID suffix `.debug`; `./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest`.

- [ ] **Step 1:** Write `LaunchTest`: launching `MainActivity` shows a `WebView`; `packageInfo.requestedPermissions` is exactly `[android.permission.INTERNET]` once names starting with the app's own ID are left out.
- [ ] **Step 2:** Create the project with the versions above. Lint warnings are errors, except version-update hints. Icon: the mark from LearnHarness's `app/icon.svg` in black on white, as adaptive icon with monochrome layer.
- [ ] **Step 3:** CI on push and pull request. Job `build`: unit tests, lint, both APKs. Job `device`: `reactivecircus/android-emulator-runner@v2` with KVM enabled, `google_apis` `x86_64`, API 35 (all tests) and API 29 (only tests annotated `@OldEngine`, from Task 5; until then only `LaunchTest`). Before the API 35 tests: `adb shell wm size 1404x1872` and `adb shell wm density 227`. Print the WebView version of each image. Upload test reports on failure.
- [ ] **Step 4:** Run the four Gradle tasks locally: `BUILD SUCCESSFUL`. Commit, push the branch, both CI jobs green.

### Task 2: Decisions without Android

**Files:** Create `ServerAddress.kt`, `CertificateTrust.kt`, `Links.kt`, `PageLayout.kt`; tests of the same names in `app/src/test/...`.

**Produces:**
```kotlin
data class ServerAddress(val host: String, val port: Int) { val origin: String }   // no ":443"
sealed interface AddressResult { data class Ok(val address: ServerAddress); data class Invalid(val message: String) }
fun parseServerAddress(input: String): AddressResult

fun fingerprint(certificateDer: ByteArray): String                                 // "AB:CD:…", SHA-256
sealed interface CertificateDecision { object Accept; object Refuse; object AskFirst; data class AskChanged(val old: String) }
fun decideCertificate(server: ServerAddress, host: String, port: Int, seen: String, pinned: String?): CertificateDecision

enum class LinkTarget { STAY, BROWSER, SIGN_IN, BLOCK }
fun linkTarget(server: ServerAddress, url: String): LinkTarget

fun layoutWidth(viewWidthPx: Int, displayShortSidePx: Int, percent: Int): Int
```

- [ ] **Step 1: Address tests.** `learn.example.org`, ` HTTPS://Learn.Example.org/ ` → origin `https://learn.example.org`; `192.168.1.5:8443` → `https://192.168.1.5:8443`; `[fd00::1]` accepted. Invalid with these messages: `http://a.example` "Only https:// addresses work."; `a.example/chat/1` "Enter only the address, without a path."; empty, `a b`, `user@a.example`, port 0 or 70000 "This is not a valid address."
- [ ] **Step 2: Certificate tests.** Same host and port: no pin → `AskFirst`; equal pin → `Accept`; other pin → `AskChanged(old)`. Other host, or same host on another port → `Refuse`, also with an equal fingerprint. `fingerprint` of a fixed DER matches a value computed with `openssl x509 -fingerprint -sha256`.
- [ ] **Step 3: Link tests.** Same origin → `STAY`; same origin with path `/api/subscriptions/browser` → `SIGN_IN`; other `https`/`http` host or port, `mailto:` → `BROWSER`; `about:blank` → `STAY`; `javascript:`, `file:`, `content:`, `intent:`, other schemes → `BLOCK`.
- [ ] **Step 4: Width tests.** `layoutWidth(v, s, p) = round(v * 930 * 100 / (s * p))`: (1404, 1404, 100) → 930; (1872, 1404, 100) → 1240; (1404, 1404, 125) → 744; split screen (702, 1404, 100) → 465.
- [ ] **Step 5:** Run `./gradlew testDebugUnitTest`: fails to compile. Implement. Run again: passes. Commit.

### Task 3: Connect, trust, remember

**Files:** Create `AppSettings.kt`, `MessageScreen.kt`, `ServerWebViewClient.kt`; modify `MainActivity.kt`; test `ConnectTest.kt`, `TestServer.kt` (MockWebServer with `HeldCertificate`s) in `androidTest`.

**Consumes:** Task 2. **Produces:**
```kotlin
class AppSettings(context: Context) { var server: ServerAddress?; var pinnedFingerprint: String?; var lastPath: String; var textPercent: Int /*100*/; var ePaperLook: Boolean /*true*/ }
```
Setting a different `server` clears `pinnedFingerprint` and `lastPath` and deletes the login (Task 4).

- [ ] **Step 1: Tests** (each against the local test server):
  1. First start shows the address field; a bad address shows its message and stays.
  2. A self-signed server shows fingerprint, subject and expiry. Before "Trust this certificate" the server has recorded 0 requests; after it the page loads. "Cancel" returns to the address field.
  3. Restart: page loads without a question, on the path last open.
  4. Server restarted with another certificate: title "The server's certificate has changed", old and new fingerprint, 0 requests, buttons "Trust new certificate" and "Cancel". The same when the change happens before a reload in the running app.
  5. A page that loads an image from a second self-signed host: 0 requests recorded there, no dialog.
  6. Server stopped: "The server can't be reached", buttons "Try again" and "App settings"; after a restart "Try again" loads the page.
  7. Rotation keeps the page: the server records no second page request.
- [ ] **Step 2:** Run on CI: new tests fail.
- [ ] **Step 3:** Implement. `onReceivedSslError` keeps the handler and answers it only after the decision; the fingerprint comes from `error.certificate.x509Certificate`. Only main-frame errors show a screen. Full screen by hiding the system bars; the keyboard must resize the page. `configChanges` cover rotation and resizing.
- [ ] **Step 4:** All tests pass on CI. Commit.

### Task 4: Login

**Files:** Create `CredentialStore.kt`; modify `ServerWebViewClient.kt`, `MainActivity.kt`; test `LoginTest.kt`.

**Produces:** `class CredentialStore(context: Context) { fun load(): Login?; fun save(login: Login); fun delete() }`, `data class Login(val user: String, val password: String)`

- [ ] **Step 1: Tests.** Basic-auth server: dialog once, page loads, restart asks nothing. Wrong password asks again and stores nothing. The preferences file contains neither user nor password in plain text. A page image from another host that asks for a login gets none and shows no dialog. After `delete()` and a process restart the dialog appears again.
- [ ] **Step 2:** Fails on CI. **Step 3:** Implement with an AES-GCM key in the Android Keystore; a stored login that can no longer be decrypted counts as none. Only host and port of the server are answered. **Step 4:** Passes. Commit.

### Task 5: Links, windows, files, and what is not supported

**Files:** Create `ServerChromeClient.kt`; modify `ServerWebViewClient.kt`, `MainActivity.kt`; test `NavigationTest.kt`, `OldEngineTest.kt` (`@OldEngine`).

- [ ] **Step 1: Tests** (outgoing intents are caught, no browser opens):
  1. External link, with and without `target="_blank"`: one `ACTION_VIEW` with that address; the page stays.
  2. Same-server link with `target="_blank"` opens in the app; Back returns; Back on the first page leaves the app.
  3. Sign-in: `window.open("about:blank")`, then its address becomes `/api/subscriptions/browser?id=…`, answered with 303 to `https://provider.example/login`: exactly that provider address goes to the browser, the request carried `Sec-Fetch-Site: same-origin`, the page stays.
  4. A link to `intent:…` or `file:…` does nothing.
  5. A file input opens the picker (`ACTION_GET_CONTENT` or `ACTION_OPEN_DOCUMENT`); a chosen file reaches the page; after cancelling, the input works again.
  6. A download link and a `blob:` download show "Downloads aren't supported in the app yet."
  7. `getUserMedia` in the page is rejected; no permission dialog.
  8. API 29 image: "The web engine on this tablet is too old", with the installed version and "Android System WebView 111 or newer is needed. Update it, then try again."; no request is sent.
- [ ] **Step 2:** Fails on CI. **Step 3:** Implement. New windows load in a hidden WebView with the same clients, destroyed once their target is known. Popup and main view use `linkTarget`; only main-frame navigations are judged, embedded frames load freely. **Step 4:** Passes. Commit.

### Task 6: The e-paper look

**Files:** Create `assets/page.js`, `assets/eink.css`, `PageScript.kt`, `look/look.mjs`, `look/package.json`; modify `MainActivity.kt`; test `PageScriptTest.kt` (unit), `LookTest.kt` (device).

**Consumes:** `layoutWidth`, `AppSettings`. **Produces:**
```kotlin
fun buildPageScript(js: String, css: String, layoutWidth: Int, look: Boolean): String
```
In the page: `window.__lhApp.setWidth(n)`; messages to `lhApp.postMessage(JSON)` with `{type:"settings"}` or `{type:"refused"}`.

- [ ] **Step 1: Look check.** `node look/look.mjs <LearnHarness folder>` starts that folder's production build on a copy of `tests/fixtures/golden-data` plus a chat ending in an unanswered question, and opens it in Chromium as a 702×936 mobile page with the script injected at document start. It writes grey-scale screenshots of chat, question, home, settings and an answered question, both orientations, to `look/out/`, and fails unless:
  - the layout is 930×1240 and 1240×930, with the sidebar docked;
  - the very first painted frame has a white background;
  - `html` has class `light` after the page set `dark` again;
  - no visible element has a shadow, a filter, a running animation, a transition or a gradient background;
  - every visible text has contrast of at least 7:1 against white or its own fill;
  - the "working" spinner shows exactly one frame;
  - an answered question marks right and wrong with different icons or line styles, not colour alone;
  - the graph's topic labels are drawn in black (recorded `fillText` calls);
  - "Folder" in the import menu and `[data-testid="dictation-toggle"]` are not visible;
  - with the look off, colours equal the server's theme and the width still applies;
  - with the Settings entry removed from the page, there is no page error;
  - no page error in any run.
- [ ] **Step 2: Unit test.** `buildPageScript` output parses, contains the width, survives quotes, backslashes and `</script>` in the CSS, and leaves the CSS out when `look` is false.
- [ ] **Step 3:** Both fail. Implement `page.js`:
  - return at once unless `window.top === window`;
  - set **every** `meta[name=viewport]` to `width=N` (the page has two, and the later one counts), on insertion and change;
  - watch only `<html>`'s class and `<head>`'s children, never the whole page, because answers stream word by word;
  - answer `matchMedia("(prefers-reduced-motion: reduce)")` with a match;
  - wrap canvas `fillText` so text is black;
  - add "App settings" after `[data-testid="settings-entry"]` in that entry's own style, and again when the sidebar is rebuilt.
- [ ] **Step 4:** `eink.css` with the spec's values. The look check passes. Compare the screenshots by eye with `docs/superpowers/specs/2026-12-28-look/`.
- [ ] **Step 5: Device test.** With a page that has two viewport tags: `innerWidth` is 930 in portrait and 1240 in landscape without a reload; 125 % gives 744; Android's font size setting changes nothing; an embedded `srcdoc` frame is not restyled; `lhApp` does not exist on another origin. Implement with `WebViewCompat.addDocumentStartJavaScript` and `addWebMessageListener`, both limited to the server's origin, wide viewport and overview mode on, zoom off, text zoom 100. Passes on CI. Commit.

### Task 7: App settings and the address check

**Files:** Create `SettingsActivity.kt`, `res/xml/shortcuts.xml`; modify `MainActivity.kt`, `MessageScreen.kt`, `assets/page.js`; test `SettingsTest.kt`.

- [ ] **Step 1: Tests.**
  1. The page's "App settings" entry, the icon's shortcut and the error screen's button open the settings.
  2. Text size 100, 110, 125, 150 % and the look switch apply on return and survive a restart.
  3. "Forget login": the next page load asks again, without closing the app by hand. "Forget certificate": the next load shows the certificate question.
  4. A changed address clears certificate, login and last page.
  5. The version shown equals `versionName`.
  6. Reads refused (`GET /api/chats` answers 403) or writes refused (`POST /api/app-address-check` answers 403, while 404 is fine): "The server refuses this address" with "Set LH_PUBLIC_ORIGIN on the server to exactly https://…", "Try again", "App settings". A 403 from any other request shows nothing.
- [ ] **Step 2:** Fails on CI. **Step 3:** Implement. The page script sends the two requests once per page load; the POST has an empty body and names a route the server does not have, so it changes nothing. Forgetting the login restarts the app's process, because WebView keeps accepted logins in memory; forgetting the certificate also calls `clearSslPreferences()`. **Step 4:** Passes. Also run the address check once against a real LearnHarness with a right and a wrong `LH_PUBLIC_ORIGIN`. Commit.

### Task 8: Releases for Obtainium

**Files:** Create `scripts/version.sh`, `scripts/version-test.sh`, `.github/workflows/release.yml`, `README.md`; modify `app/build.gradle.kts`, `ci.yml`.

**Produces:** `scripts/version.sh TAG [LAST_CODE]` prints `NAME CODE`; Gradle reads `-PappVersionName`, `-PappVersionCode` (defaults `0.0.0`, `1`) and the signing values from `LH_KEYSTORE_FILE`, `LH_KEYSTORE_PASSWORD`, `LH_KEY_ALIAS`, `LH_KEY_PASSWORD`.

- [ ] **Step 1: Script test.** `v1.2.3` → `1.2.3 10203`; `v0.1.0` → `0.1.0 100`; exit 1 for `1.2.3`, `v1.2`, `v1.2.3-beta`, `v1.100.0`, `v1.0.100`, `v01.2.3`, and for `v1.2.3 10203` (not higher than the last). Runs in CI.
- [ ] **Step 2:** Fails, implement, passes.
- [ ] **Step 3: Workflow** on tags `v*`: fail if a signing secret is missing; version from the tag, last code from the latest release's tag; the unit tests, lint and API 35 device tests; `assembleRelease`; check with `apksigner verify --print-certs` that the signer is not the debug key, and with `aapt2 dump badging` that ID, name and code are right; then publish one normal release with the single file `learnharness-android-X.Y.Z.apk`. Only this last job has `contents: write`.
- [ ] **Step 4:** Locally build a release with a throwaway key kept outside the repo; both checks pass; installing the next version over it works on the CI emulator.
- [ ] **Step 5:** README: what it is, adding the repo's address in Obtainium, `LH_PUBLIC_ORIGIN`, creating the key and the four secrets. At most one screen.
- [ ] **Step 6:** `git grep -iE` for the brand names finds nothing, in files and in `git log`. Commit.

## After the tasks

The user creates the signing key and secrets, then a `v0.1.0` tag makes the first release. On the tablet: web engine version, Obtainium install and one update, ghosting and scrolling, sign-in with the real server certificate.
