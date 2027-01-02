# Centium VPN

Routes all device traffic through Tor. Two independent apps live here:

- **Android app (`android/`)**: native Kotlin, the main focus. A `VpnService` TUN is bridged to Tor's SOCKS port.
- **Linux desktop (repo root)**: a React/Vite UI plus a Node daemon (`server.ts`, `server/`) driving system Tor, nftables and `linux/centium-network.sh`. `src-tauri/` is an unused stub.

## Android architecture

Connect flow (`vpn/CentiumVpnService.kt`):
1. `tor/TorManager` binds tor-android's in-process `TorService`.
   - Tor picks its SOCKS port (`SocksPort auto`).
   - Control goes over TorService's Unix socket via jtorctl; there are no fixed ports.
   - Tor starts with `DisableNetwork 1`. Every route is applied live over the control connection (Tor can't safely be restarted in-process).
2. `connectThroughFirstWorkingRoute` tries the routes `tor/ConnectStrategy` picks until one bootstraps to 100%:
   - **Automatic** (default): direct → Snowflake → obfs4, starting with the route that last worked on this network (`ConnectStrategy.networkKey`). An explicit Settings choice is the only route tried.
   - **Applying a route** (`TorManager.applyRoute`): start the transports it needs, `SETCONF DisableNetwork=1`, `RESETCONF` the route keys, then `SETCONF` the new bridges with `DisableNetwork 0` last.
   - **Blocked vs slow** (`tor/BootstrapWatch`): a route that hasn't reached 15% (talked to a relay) within 30 s direct, 40 s obfs4 or 75 s Snowflake is blocked, so the next is tried. Past 15% it gets the full timeout. The last route is never cut short.
3. `vpn/TunConfiguration` builds the TUN.
   - It captures all IPv4 and IPv6.
   - The app's own package is excluded, so Tor's relay traffic doesn't loop back into the tunnel.
4. `bridge/HevTunnelBridge` starts hev-socks5-tunnel on the TUN fd, pointed at Tor's SOCKS port.
   - DNS goes to hev's mapdns (198.18.0.2), which returns fake 100.64/10 IPs, so hostnames resolve at the Tor exit.
   - There is no Tor DNSPort.
5. `diagnostics/VerificationMatrix` checks the exit through Tor's SOCKS port (the app itself bypasses the VPN).
6. A watchdog polls traffic stats, refreshes the circuit and enforces the kill switch.

Other notes:
- **UI state:** state flows live in the service's companion object, so the UI can observe them whether or not the service is running.
- **Native bridge:** hev-socks5-tunnel is a git submodule pinned to 2.18.0. Its JNI registers natives on `hev.htproxy.TProxyService` (`java/hev/htproxy/TProxyService.kt`), so don't rename or move that class. After cloning, run `git submodule update --init --recursive`.
  - **Patches:** the Gradle task `prepareHev` copies the submodule to `app/build/hev-socks5-tunnel/` and applies `src/main/jni/patches/*.patch`; ndk-build compiles that copy, so the submodule stays upstream. When bumping hev, check the patches still apply.
  - **UDP:** `hev-udp-reject.patch` adds `udp: 'reject'`: non-DNS UDP gets ICMP port unreachable, because Tor can't carry UDP. Without it, apps using QUIC (e.g. TikTok) hang until a timeout before falling back to TCP.
  - **Ad/tracker blocking:** `hev-zz-dns-blocklist.patch` adds a `mapdns.blocklist` config key: a file of plain lowercase domains, one per line. In `hev_mapped_dns_handle`, a queried name that equals or is a subdomain of a listed domain gets NXDOMAIN instead of a fake IP (suffix match via bsearch, loaded once at tunnel start). The patch sorts after `hev-udp-reject.patch` and is authored on top of it.

- **Ad/tracker blocking (`blocklist/`):** off by default, opt-in in Settings. `BlocklistManager` composes the active list (`BlocklistRules`, pure/unit-tested) from bundled assets (`assets/blocklists/{security,ads}.txt`) minus the user allowlist, and writes it for the native layer; `HevTunnelBridge` wires its path into the tunnel YAML. The security list (trackers + malware) is used on every flavor; the ads list only where `BuildConfig.ADS_BLOCKING_ALLOWED` is set (github/fdroid, **not Play**, where blocking other apps' ads risks removal — Play is framed as "malware & tracker protection" via `src/play/res`). Lists refresh over Tor from `centium.web.app/blocklists/` after connecting (takes effect next connect); the `Blocklists` workflow regenerates them from upstream, commits the assets, and deploys to Firebase. It can't block ads served from a content domain (YouTube, in-app ads).
- **Bridges:** IPtProxy (`com.netzarchitekten:IPtProxy`) runs the Snowflake, obfs4 and WebTunnel clients in-process; `tor/TransportManager` is the only code that touches it (one Controller per process).
  - `tor/BuiltinBridges` is copied from tor-browser-build `projects/tor-expert-bundle/pt_config.json`. Refresh it before each release. There are no built-in WebTunnel bridges: users paste those as custom bridges.
  - `tor/BridgeLines` validates custom lines (obfs4, snowflake, webtunnel or plain `IP:port`); meek isn't offered.
  - **jtorctl gotcha:** `setConf` crashes on an entry without a value (missing `continue`), so clear settings with `resetConf`.

## Building (Android)

- **Toolchain:** AGP 9.4.1, Gradle 9.7.1 and compileSdk 37.1. The build needs JDK 21; the system Java 27 is too new.
- **Why so new:** tor-android 0.4.9.x requires compileSdk 37.
- **Command:**
  ```
  cd android && JAVA_HOME=~/Android/jdk-21 ./gradlew assembleDebug --max-workers=2
  ```
  - Keep `--max-workers=2`. A full parallel build, which includes NDK builds for 4 ABIs, has OOM-killed this machine.
  - The SDK is at `~/Android/Sdk`, set in `android/local.properties` (gitignored).
  - If ndk-build reports a stale path, delete `android/app/.cxx` and `android/app/build/.cxx` and `android/app/build/intermediates/cxx`.
- **ABIs:** per flavor, because flavor `abiFilters` add to defaultConfig's. `github` and `fdroid` ship one APK, so ARM only (the transports add ~24 MB per ABI); `play` keeps all four. Use a `play` build on the x86_64 emulator.
- **Flavors:** `github` (self-updater on), `fdroid` and `play` (updater off; `src/fdroid/` and `src/play/AndroidManifest.xml` strip `REQUEST_INSTALL_PACKAGES` and the update receivers, since stores deliver updates and Play forbids self-updating). Build one with e.g. `assembleGithubDebug` or `assembleFdroidRelease`; the Play upload is `bundlePlayRelease` (an `.aab`). A bare `assembleDebug` builds all three.
- **targetSdk 36** (Play's minimum). The app draws edge to edge on every Android version: `MainActivity.fitSystemBars()` pads for the system bars and hides the bottom nav while the keyboard is open.
- **Output:** `android/app/build/outputs/apk/<flavor>/<type>/`. Debug builds use the package `org.centium.vpn.debug` and release builds `org.centium.vpn`.

## Releasing and in-app updates

- **Ship a release:**
  1. Bump `centium.versionName` and `centium.versionCode` in `android/gradle.properties` (the build fails if the code isn't `major*10000 + minor*100 + patch`; F-Droid reads it from that file).
  2. Add a `## x.y.z` section to `CHANGELOG.md`, written for users.
  3. Commit and push `main`, then `git tag vx.y.z && git push origin vx.y.z`.
- **What CI does:** `.github/workflows/android-release.yml`
  1. checks the tag matches the version;
  2. builds and signs with the key in repo secrets (`CENTIUM_KEYSTORE_B64`, `CENTIUM_KEYSTORE_PASSWORD`, `CENTIUM_KEY_ALIAS`, `CENTIUM_KEY_PASSWORD`);
  3. checks the signer against the `CENTIUM_SIGNER_SHA256` repo variable;
  4. publishes `centium-x.y.z.apk` and a `.sha256`, using the changelog section as the notes.
- **versionCode** must equal `major*10000 + minor*100 + patch` and must only ever increase. Never reuse or lower a version.
- **Release key:** it was kept in `~/Android/centium-release/`, referenced from `android/local.properties` as `centium.signing`, but that folder was lost in Oct 2026. The only copy is the `CENTIUM_KEYSTORE_B64` repo secret, so release builds happen in CI. If it's lost, every GitHub user must uninstall and reinstall. Never commit it.
- **Play bundle:** run the "Play bundle" workflow (`.github/workflows/play-bundle.yml`) from the Actions tab. It builds `bundlePlayRelease`, checks the signer, and keeps `centium-x.y.z.aab` as an artifact. Upload that to Play before pushing the tag, since the tag also emails testers.
- **App side (`update/`):** `UpdateManager` checks GitHub `releases/latest` at most every 20h, after the VPN connects and only through Tor's SOCKS port. "Check now" in Settings goes direct when disconnected.
  - **Verification:** `UpdateVerifier` requires a matching SHA-256, the same package, a higher versionCode and the same signing cert before `UpdateInstaller` (PackageInstaller session) runs.
  - **After install:** `PackageReplacedReceiver` reconnects if the VPN was on, and `MainActivity` shows "What's new" once.
  - **Debug builds:** `BuildConfig.UPDATES_ENABLED` is false (different package and key).

## F-Droid

- **Licensing:** the app is GPL-3.0 (`LICENSE`).
- **Store listing:** `fastlane/metadata/android/en-US/`. For each release, add `changelogs/<versionCode>.txt` (at most 500 chars) with the same text as the CHANGELOG section.
- **Build recipe:** `docs/fdroid/org.centium.vpn.yml` is the fdroiddata recipe (fdroid flavor, `submodules: true`, ndk r26d). After the first acceptance, F-Droid picks up new `vX.Y.Z` tags automatically (`UpdateCheckMode: Tags`). Submission steps are in `docs/fdroid/SUBMITTING.md`.
- **Signing:** F-Droid signs its own builds, so GitHub and F-Droid installs can't update each other.
- **Policy:** don't add non-free dependencies or network services. The only services contacted are check.torproject.org and onionoo.torproject.org (both through Tor), plus the GitHub API in the github flavor.

## Testing on the emulator

- **Boot:** the AVD is `centium_test` (API 34). Start it with:
  ```
  ANDROID_AVD_HOME=~/.config/.android/avd ~/Android/Sdk/emulator/emulator -avd centium_test -no-window -gpu swiftshader_indirect
  ```
- **Skip the VPN consent dialog:** `adb shell appops set org.centium.vpn.debug ACTIVATE_VPN allow`.
- **Check the exit IP through the tunnel:** toybox `nc` quits as soon as its input ends, so keep stdin open:
  ```
  adb shell "(printf 'GET / HTTP/1.0\r\nHost: icanhazip.com\r\n\r\n'; sleep 25) | toybox nc -w 30 icanhazip.com 80"
  ```
  Then confirm the IP is a Tor exit at `onionoo.torproject.org/details?search=<ip>`.
- **ANR dialogs:** "System UI isn't responding" dialogs come from the slow emulator, not the app.
- **Broken network after boot:** the emulator sometimes boots with no IPv4 ("connect: Network is unreachable"), and then Tor times out at 0%. Cold boot it with `-no-snapshot-load`.
- **SELinux noise:** `avc: denied { ioctl }` lines from `tor` are harmless.

## UI design system (Android)

The concept is a transit map of the Tor route. On the Connect screen, `ui/RouteLineView` draws phone → guard → middle → exit → internet, and the line builds hop by hop during bootstrap. That's the app's single animated moment. Keep new UI consistent with it:

- **Mark:** `drawable/ic_centium_mark.xml` is three nested arcs forming a "C", with one dot per relay. Don't reintroduce a shield.
- **Colour:** tokens are in `values{,-night}/colors.xml` (mist, paper, rule, ink, slate, faint, route, danger, caution, ok). Use the tokens and never hardcode hex.
- **Type:** Overpass, bundled as static TTFs. Use the `TextAppearance.Centium.*` scale: Display 34, Heading 24, Title 18, Body 15, Small 13.
  - Never set `android:fontFamily` on the theme. A theme-level font overrides every `textAppearance`.
  - Point styles at a weight file (`@font/overpass_semibold`); `textFontWeight` matching doesn't work.
- **Lists:** use grouped rows (the `Centium.Group`, `Centium.Row` and `Centium.Divider` styles in `values/styles.xml`), not a separate card per item.
- **Copy:** sentence case, no ALL-CAPS labels, plain language from the user's point of view ("Block traffic if Tor drops", not "Fail-Closed Kill Switch"). User-facing strings go in `values/strings.xml`.

## Logo

`assets/logo/`: `centium-mark.svg` (the "C" mark in the route colour), `centium-icon.svg` and `centium-icon-512.png` (white mark on the purple tile, as on the launcher and Play listing). The README shows the icon.

## Website (`website/`)

- **What:** a static download page at https://centium.web.app, on Firebase Hosting (project `centium-app`, site `centium`, Spark plan). No build step: `website/public/` is served as is.
- **Download link:** the page reads GitHub `releases/latest` and links the `centium-*.apk` asset and its SHA-256, so releases don't need a redeploy. Without JS the button opens the releases page.
- **Counter:** each press sends one Firestore REST commit adding 1 to `stats/downloads.count`. `firestore.rules` allows only that: no reads, no other writes. The count isn't shown on the page.
  - Read it with `cd website && npm run downloads` (uses the Firebase CLI login; also prints GitHub's APK download total).
- **Commands (in `website/`):** `npm run test:rules` (rules tests on the emulator), `npm run serve` (local site + Firestore emulator on :5055/:8085; seed `stats/downloads` there with `Authorization: Bearer owner`), `npm run deploy`.
- **Privacy:** no analytics, cookies or third-party scripts; fonts are self-hosted.

## Tester emails (`mail/`)

- **What:** `mail/send.mjs` emails the Play testers as "Centium Team" through the owner's Gmail (SMTP + app password); replies land in that inbox. `invite` asks them to join at https://play.google.com/apps/testing/org.centium.vpn; `release <version> <notes.md>` announces a version. `--dry-run` prints instead of sending.
- **Automatic:** the "Email testers" step at the end of `android-release.yml` sends the release email on every tag (skipped while the secrets are unset; a failure doesn't fail the release). The invite is the manual `email-testers.yml` workflow.
- **Secrets:** `SMTP_USER`, `SMTP_PASS`, `TESTER_EMAILS` (comma separated). The repo is public, so never commit the tester list; the source is `~/Documents/Mailing List playstore/Mailing list.xlsx`.
- **Sending:** one message per tester, so nobody sees the others' addresses. Gmail allows about 500 a day.

## Conventions

- **Git:** work on a branch, then merge to `main`. The submodule is a gitlink, so commit submodule bumps deliberately.
- **Commit messages:** no `Co-Authored-By` trailers or other AI attribution; the owner doesn't want Claude listed as a contributor.
- **`package-lock.json`:** it often carries unrelated npm churn. Don't commit it with Android work.
