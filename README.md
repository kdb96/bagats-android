# Bagats (בג״ץ) — Android WebView App

Minimal Android 14+ (API 34, `arm64-v8a`) Kotlin WebView wrapper for [https://bagats.org.il](https://bagats.org.il).

## Specifications

- **App Name:** Bagats (בג״ץ)
- **Package Name:** `il.org.bagats.app`
- **Minimum / Target SDK:** Android 14 (API 34)
- **ABI:** `arm64-v8a`
- **Architecture:** Single-Activity XML layout (`SwipeRefreshLayout` + horizontal `ProgressBar` + `WebView` + error retry overlay)

## Features

- Loads `https://bagats.org.il` on launch with JavaScript, DOM storage, wide viewport, and HTTPS-only (`usesCleartextTraffic="false"`).
- Keeps `bagats.org.il` and all subdomains in-app; opens external links in the default browser via `Intent.ACTION_VIEW`.
- Delegates file downloads (PDFs/documents) to Android's system `DownloadManager`, with fallback to `Intent.ACTION_VIEW`.
- Overrides back navigation via `OnBackPressedCallback` (with Android 14 predictive back support) to walk WebView history before closing.
- Supports pull-to-refresh (`SwipeRefreshLayout`), top load progress indicator (`ProgressBar`), RTL layouts (`supportsRtl="true"`), and a friendly error screen with retry on `onReceivedError`.

## Building Locally

```bash
./gradlew assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## CI/CD

GitHub Actions workflow [`.github/workflows/build.yml`](.github/workflows/build.yml) runs on pushes to `main` and manual `workflow_dispatch`, installs the Android 34 SDK components via `sdkmanager`, builds `./gradlew assembleDebug`, uploads the Actions artifact named `bagats-debug-apk`, and publishes `app-debug.apk` directly to the `latest-debug` GitHub Release.
