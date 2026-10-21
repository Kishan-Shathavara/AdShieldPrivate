# AdShield Private (Android 10+ Material 3 Ad-Blocker)

A 100% private, zero-telemetry Android system-wide ad & tracker blocker with Material You (Material 3) UI, live per-app DNS logging, and an integrated YouTube Ad Auto-Skipper.

## Features
1. **System-Wide DNS Ad-Blocker (`AdBlockVpnService`)**:
   - Uses a local loopback VPN route (`10.111.222.2/32`) that **only** intercepts port 53 DNS traffic, keeping battery usage near zero and full network speeds intact.
   - Identifies the exact app making each request on Android 10+ via `ConnectivityManager.getConnectionOwnerUid`.
   - Blocks ad & tracker domains with instant synthetic `NXDOMAIN` responses and forwards allowed queries to `1.1.1.1`.
2. **YouTube Ad Auto-Skipper (`YouTubeAdSkipService`)**:
   - Lightweight Accessibility Service that monitors the official YouTube app for "Skip Ad" buttons and clicks them in milliseconds, logging every skipped ad to the dashboard.
3. **Material 3 (Material You) Dashboard & Live Logs**:
   - Supports Android 12+ Dynamic Wallpaper Colors, Dark/Light mode, live search & filtering, one-tap domain whitelisting/blacklisting, and one-tap syncing with StevenBlack's Unified Hosts list.

---

## How to Get Your `.apk` File (2 Easy Ways)

### Option A: 1-Click Cloud Build on GitHub (No Android Studio Needed)
This project includes a pre-configured GitHub Actions workflow (`.github/workflows/build_apk.yml`) that compiles the `.apk` for you automatically in the cloud:
1. Create a new private repository on your **GitHub** account.
2. Upload/push the contents of this folder to the repository.
3. Click the **Actions** tab in your GitHub repository -> select **Build AdShield APK**.
4. Once the build finishes (~2 minutes), scroll down to **Artifacts** and download **`AdShield-Private-APK.zip`** containing your ready-to-install `app-debug.apk`.

### Option B: Build Locally in Android Studio
1. Open **Android Studio** -> **Open** -> Select the `AdShieldPrivate` folder.
2. Wait for Gradle sync to finish.
3. In the top menu, click **Build -> Build Bundle(s) / APK(s) -> Build APK(s)**.
4. Transfer `app/build/outputs/apk/debug/app-debug.apk` to your Android 10+ phone and install it.
