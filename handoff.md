# goals
LinkTogether: Android app for full remote control between the owner's two phones over the internet.
Asked for: (1) screen wakes + notification on connect request, (2) all tap/gesture forms,
(3) design from the Dribbble "Ai Business Insights" reference, (4) secure pairing via a matching code.

## current state
- v1.0.2 (12.6 MB: arm64-only + R8, WebRTC kept via proguard-rules.pro) built green, signed APK published:
  https://github.com/aldbbagh-Extintion/LinkTogether/releases (private repo).
- Not tested on a device. Design is a dark dashboard style approximated from memory of the
  Dribbble shot (Dribbble blocks bots) — not compared against the shot.

## files in flight
none

## changed
- D:\PhoneLink — whole project (Kotlin + Compose, WebRTC io.getstream 1.3.8, OkHttp, ntfy.sh relay).
- D:\PhoneLink\keystore\lt.p12 + password.txt — release key (gitignored; also in repo secrets
  LT_KEYSTORE_B64 / LT_KS_PASS). Losing it means future APKs can't update installed ones.

## failed attempts
- keytool not on PATH (Java 8 JRE only) → key made with Git Bash OpenSSL (needs MSYS_NO_PATHCONV=1 for -subj).

- v1.0.5: screens moved to stateless ui/Screens.kt; Paparazzi (.github/workflows/screenshots.yml) renders
  11 screens and commits them to docs/screenshots; README is an illustrated Arabic guide.
  Codes render LTR (RTL was reversing digit groups — found from the screenshots).

## next step
Owner installs APK on both phones, grants the 4 permissions, pairs, tests "تحكّم الآن".
Likely follow-ups: TURN server if the two mobile networks can't connect directly; compare UI to Dribbble screenshots.
