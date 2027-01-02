# Ottostore

A small, private app store for your own Android apps. It reads each app's newest GitHub
release, shows what's installed and what's new, and installs or updates with one tap,
so a new version goes on top of the old one (no uninstalling) like a Play Store update.

- Installs with Android's PackageInstaller. After the first install, updates to apps
  Ottostore installed go through without a prompt on Android 12 and newer.
- Checks twice a day in the background. With "Update apps automatically" on (the default),
  it installs those quiet updates by itself (on Wi-Fi only, by default). Anything that needs
  a tap shows up as one notification.
- Every download is checked against the sha256 in `app.json`, and against the package name
  in the catalog, before it is installed.
- Release checks read `github.com/<repo>/releases/latest/download/app.json` directly, not
  GitHub's API, so they aren't limited to 60 an hour per internet address (a limit everyone
  behind the same VPN or Wi-Fi shares). If a check fails, the list keeps the last known
  versions and says the check failed, instead of quietly showing old information.

## Download

**[Download Ottostore for Android](https://github.com/Andrewfpai/Ottostore/releases/latest/download/Ottostore.apk)**: always the newest version (about 2 MB, Android 8.0 or newer).

Or open the [latest release](https://github.com/Andrewfpai/Ottostore/releases/latest) and tap the `.apk` under **Assets**.

To install it on your phone:

1. Open the link above on the phone and download the file.
2. Open the download. If Android asks, allow your browser to install apps ("Install unknown apps").
3. If Google Play Protect says it doesn't recognize the app, tap **More details**, then **Install anyway**. That's normal for apps that don't come from the Play Store.
4. Open Ottostore and allow it to install apps. From then on it installs and updates your other apps, and itself.

## Setup (once)

1. The repo is `github.com/Andrewfpai/Ottostore`.
2. Add the secret `OTTOSTORE_KEYSTORE_BASE64` (Settings > Secrets and variables > Actions)
   with the contents of `keys/ottostore.jks.base64.txt`.

After that, every push to `main` builds a signed release and publishes it, and Ottostore
updates itself from it like any other app.

The signing key `keys/ottostore.jks` is not in git. Keep a copy somewhere safe. Every
version must be signed with it, or Android won't install the update over the old one.

## Adding an app to the catalog

Add one line to `app/src/main/java/app/ottostore/Catalog.kt`:

```kotlin
CatalogApp("Name", "owner/repo", "com.example.package", "One line about the app."),
```

The repo must be public, and its releases must follow the format below. Copy
`.github/workflows/release.yml` into the app's repo and change `APP_NAME` (and the
signing-key step) to get there.

## Release format

Each release is a normal (not pre-release) GitHub release, tagged `v<versionName>`, with
two files:

- `<Name>-<versionName>.apk`
- `app.json`:

```json
{
  "packageName": "app.shiori",
  "name": "Shiori",
  "versionCode": 12,
  "versionName": "0.3.12",
  "apk": "Shiori-0.3.12.apk",
  "sha256": "<sha256 of the apk, hex>",
  "minSdk": 26,
  "notes": "- commit subject\n- commit subject"
}
```

Ottostore reads `GET https://api.github.com/repos/{owner}/{repo}/releases/latest`, downloads
`app.json`, then the asset named by `apk`. No release yet (404) shows as "Not published yet".

## Building

```
./gradlew assembleDebug assembleRelease
```

The version is the commit count: `versionCode = N`, `versionName = "0.1.N"`. Both build types
are signed with `keys/ottostore.jks`.

Fonts: Literata and Zen Kaku Gothic New, under the SIL Open Font License (see `licenses/`).

## Instant update notices (Firebase)

Each app's release workflow sends a Firebase Cloud Messaging data message to the `updates` topic after it publishes. Ottostore subscribes to that topic and checks right away, so phones with Google Play services hear about a new version within seconds. Phones without them (or where Google is blocked) still find it at the 12-hour check.

- `app/google-services.json` comes from the Firebase project (it identifies the app and is fine to commit; without it the app builds without push).
- Each app repo needs the `FCM_SERVICE_ACCOUNT` secret (the Firebase service account JSON). Without it, releases still publish; the notice step is skipped.
