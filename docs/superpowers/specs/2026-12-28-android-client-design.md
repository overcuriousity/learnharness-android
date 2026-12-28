# LearnHarness Android client: design

## Intent

Use a self-hosted LearnHarness server comfortably on a 10" black-and-white
e-paper tablet running Android. The app is a small shell around the server's
own web interface that makes it calm and readable on e-paper. The server
(`overcuriousity/learnharness`, a fork that follows upstream) is not changed
for it.

**Goals**
- The full web interface, restyled for e-paper.
- Safe access to a server with a self-signed certificate.
- Install and update through Obtainium.

**Non-goals:** standalone or offline use, pen features, microphone and
dictation, page-turning, notifications, any other server software.

**Would make it a failure:** making upstream merges of the server harder;
accepting an unknown certificate silently; contacting anyone but the user's
server on its own; naming a tablet brand or vendor anywhere in the repo, the
app or its history (write "e-paper tablet").

## Approaches

1. **App lays its own styling over the server's pages (chosen by the user).**
   Everything lives in this repo and the server stays untouched. An upstream
   update can make parts fall back to the normal look until the app follows.
2. E-paper mode in the server fork with a bare shell. Sturdier and testable
   there, but two repos and more merge conflicts with upstream.
3. Native interface. Ruled out: chat, questions, maths, graph and plugins
   would have to be rebuilt and kept in step.

## Behaviour

Marked **[user]** = decided by the user, **[call]** = proposed and approved
with the design summary, **[new]** = filled in while writing this document.

### First start
- One screen: server address. HTTPS only; `https://` is added when missing;
  a port is allowed, a path is not. **[call]**
- The app connects. A normally trusted certificate needs no question.
  Otherwise it shows the certificate's SHA-256 fingerprint, subject and
  expiry, and the user confirms or cancels. **[user]**
- Then the chat opens full screen. Later starts go straight there, on the
  page last open. **[call]** / last page **[new]**

### Certificate
- The confirmed certificate is remembered for that host and port. Among
  certificates Android does not trust by itself, only that exact one is
  accepted; its expiry and host name are then not judged further. **[user]** /
  last part **[new]**
- A certificate Android trusts by itself loads without a question, also later
  at the same address (for example after a move to Let's Encrypt), as in any
  browser. WebView does not report those to the app. **[new]**
- A different untrusted certificate stops loading and shows old and new
  fingerprint with "Trust new certificate" and "Cancel". Nothing is sent to
  the server before the user confirms. **[user]**
- Certificate errors from any other host are always refused. **[new]**
- Changing the server address asks again.

### Login
- If the server asks for HTTP basic authentication, the app shows a user and
  password dialog once and stores the answer encrypted with a key held in the
  Android Keystore. A rejected login asks again. Only the configured server
  gets it. **[call]**

### Navigation
- Finger scrolling as in the web interface; no paging, no extra controls.
  **[user]**
- Answers appear word by word, as the server sends them. **[user]**
- Links to other sites open in the tablet's browser. Same-server links stay
  in the app. **[call]**
- Subscription sign-in opens an `about:blank` window, sends it to the one-use
  address `/api/subscriptions/browser?id=…` on the server, and that redirects
  to the provider. The app follows this in a hidden window and hands only the
  provider's address to the browser; the chat page stays where it is. **[new]**
- Embedded frames (agent-written demos) keep working and are not restyled.
  **[new]**
- Back goes back in page history, then leaves the app. Turning the tablet
  does not reload the page. **[new]**
- File inputs open Android's file picker. **[call]** Notes import's "Folder"
  option is hidden, because WebView has no dependable folder picker; "Files"
  works. **[new]**
- Downloads (session, theme and artifact exports) are not supported in the
  first version; a short message says so. **[new]**
- The microphone and all other web permissions are refused, and the dictation
  button is hidden. **[user]**

### App settings
A native screen with: server address, text size, e-paper look on/off, forget
login, forget certificate, app version. **[call]** / "forget" entries **[new]**

Both "forget" entries take effect at once, including what WebView itself still
holds in memory, even if that needs a restart of the app.

It opens from an "App settings" entry the app adds below the web interface's
own Settings entry in the sidebar, from the app icon's long-press menu, and
from the error screen. The last two work even if the page changes. **[new]**

### Errors
Native, plain screens with "Try again" and "App settings":
- server not reachable; **[call]**
- server refuses the address. The page itself still loads in that case and
  only `/api` answers 403: reads when the host name is unknown to the server,
  writes when `LH_PUBLIC_ORIGIN` is not exactly the address in the app. The app
  checks both with harmless requests after connecting and says: set
  `LH_PUBLIC_ORIGIN` to exactly this address. Other 403 answers are left to
  the page; **[new]**
- web engine older than Chrome 111, which the web interface needs: names the
  installed version and asks to update it. **[call]**

## E-paper look

Settled with the user from pictures of the real interface with trial styling,
kept in [2026-12-28-look](2026-12-28-look/) (normal size: left in picture 1,
and pictures 2 and 3). The rules below win where a picture differs: grey code
chips, pale graph labels and the outer frame in the settings picture are
leftovers of the trial. Reference values:

- Page, cards, menus, fields and buttons white; text, icons, accents and
  status colours black; secondary text `#333`; placeholders `#555`; borders
  `#555`; selection and hover fill `#e4e4e4`; quiet fill `#f2f2f2`. The web
  interface takes its colours from CSS variables set inline on `<html>`
  (`themeVars` in the server's `src/core/themes.ts`), so overrides need
  `!important`.
- `<html>` is held on the `light` class instead of `dark`, also after the
  page sets it again. This removed most leftover grey fills in the trial and
  raised no page errors.
- No animations, transitions, shadows, blur, half-transparent fills or fades,
  including the fade above the input box.
- Dialogs: no veil over the page; a solid black border around the dialog
  itself (not around its full-screen container).
- Icons at full opacity with slightly thicker lines. Per-message actions that
  the web interface shows on hover are always visible.
- Correct and wrong answers must stay distinguishable without colour. **[new]**
- Knowledge graph: topic labels are painted on a canvas in pale colour, so
  CSS cannot reach them. A small script must make them black.
- Text size **Normal** reproduces the approved screenshots: the page is laid
  out 930 CSS pixels wide on the tablet's short side and 1240 on the long
  side, whatever screen density Android reports. At this size the sidebar is
  docked in portrait (it needs 928). Further steps: 110 %, 125 %, 150 %. They
  enlarge the whole page, as in picture 1, so the sidebar moves behind its
  button and from 125 % the web interface's narrow layout applies in portrait.
  **[user]** default / steps **[new]**

The look applies before the first paint, so the dark page never flashes up.
Switching it off shows the server's own theme and needs only a reload.

The visual theme saved on the server is never changed.

## Constraints

- Kotlin, Android's own WebView, plain views, as few libraries as possible.
  Android 10 (API 29) or newer. No tablet vendor SDK. **[call]** version /
  rest **[new]**
- The app itself contacts only the configured server: no analytics, WebView
  metrics off, Safe Browsing off (it queries Google), no update check. **[new]**
- No unencrypted traffic; app data excluded from Android backup. **[new]**
- App name "LearnHarness", application ID
  `io.github.overcuriousity.learnharness` (cannot change later), English
  texts, the LearnHarness mark in black on white as icon. **[new]**
- Licence AGPL-3.0, the same as LearnHarness, whose icon it uses. **[new]**

## Releases and Obtainium

- Pushing a tag `vX.Y.Z` builds, tests and publishes one normal GitHub release
  (never draft or pre-release) with exactly one APK,
  `learnharness-android-X.Y.Z.apk`, for all processor types. **[user]**
- `versionName` is the tag without `v`; `versionCode` is
  `X*10000 + Y*100 + Z`. Both come from the tag alone. The release fails if Y
  or Z is above 99, or if the number is not higher than the last release's.
- Every release is signed with the same key, kept by the user and stored as
  GitHub Actions secrets. A missing key fails the release; an unsigned or
  debug-signed APK is never published.
- In Obtainium the user adds this repo's address; no filters are needed.
- README: what it is, how to add it to Obtainium, how to set the signing
  secrets. Nothing longer.

## Checks

- Unit tests: address parsing, certificate decision, version numbers, which
  links leave the app.
- On an Android emulator against a local HTTPS test server with a self-signed
  certificate: first start, changed certificate, foreign host with a bad
  certificate, login and forgetting it, external link, sign-in window, file
  picker, refused address (reads and writes), server down, rotation.
- Look: screenshots of the real LearnHarness with the sample data from its
  repo (`tests/fixtures/golden-data`) in grey scale: chat, open question, settings, graph, both orientations.
- Only the user can judge ghosting and refresh, on the tablet.

## To prove first

1. Before anything else: the tablet's web engine is Chrome 111 or newer (the
   user looks it up). If it is not and cannot be updated, stop and ask:
   shipping an own engine makes the app far larger.
2. Fixed layout width inside WebView. Rewriting the page's viewport tag from
   a script did not work in a desktop Chromium trial.
3. Styling before first paint through a document-start script.

## Left to the builder

Code structure, libraries within the constraints, how the layout width is
fixed, selectors for the styling, and the wording of short messages.
