# Industrial & Production Android App Standards

Production Android applications generally follow Google’s **Modern Android Development (MAD)** guidance alongside established software engineering practices for architecture, security, testing, and release automation. Applications built for **industrial hardware** (warehouses, manufacturing floors, logistics, and field service) add an extra layer of enterprise and hardware standards.

---

## 1. Standard Tech Stack (Native Android)

For new native projects, teams standardize on Kotlin and Jetpack libraries rather than legacy Java/XML setups (though older production codebases often maintain XML Views and migrate gradually). When sharing code with iOS, **Flutter**, **React Native**, or **Kotlin Multiplatform (KMP)** are common alternatives.

| Layer | Typical Industry Choice | Role |
|---|---|---|
| **Language & Async** | Kotlin, Coroutines, Flow | Null safety, structured concurrency, reactive data streams |
| **UI & Design** | Jetpack Compose, Material 3 | Declarative UI, dynamic theming, edge-to-edge & adaptive layouts |
| **Architecture & State** | MVVM or MVI, ViewModel, `StateFlow` | Clear UI state handling via Unidirectional Data Flow (UDF) |
| **Dependency Injection** | Hilt (or Koin) | Decoupled, testable object graphs |
| **Networking** | Retrofit or Ktor Client + OkHttp | HTTP clients, interceptors, auth headers, retries |
| **Serialization** | Kotlinx Serialization (or Moshi) | Type-safe JSON parsing |
| **Local Storage** | Room & DataStore | Structured SQLite caching and async key-value preferences |
| **Background Tasks** | WorkManager | Guaranteed, deferrable syncs that survive restarts |
| **Large Lists** | Paging 3 | Memory-efficient incremental loading from network or DB |
| **Testing** | JUnit, MockK, Turbine, Compose UI Test | Fast unit tests, Flow assertions, and UI/integration checks |
| **CI/CD & Monitoring** | GitHub Actions / GitLab CI / Bitrise, Crashlytics or Sentry | Automated linting, signed builds, crash & performance tracking |

---

## 2. Core Architecture & Quality Standards

* **Layered Separation:** Split code into:
  * **UI Layer:** Rendering (Compose/Views) and state holders (`ViewModel`).
  * **Domain Layer (Optional):** Reusable business logic and use cases for larger apps.
  * **Data Layer:** Repositories coordinating remote APIs and local databases.
* **Offline-First & Single Source of Truth:** Rather than wiring the UI directly to network calls, apps read from the local database (Room) while background tasks refresh that cache. This keeps apps responsive on unreliable connections.
* **Modularization:** Medium and large teams divide projects into feature modules (e.g., `:feature:auth`, `:feature:dashboard`) and shared core modules (e.g., `:core:network`, `:core:ui`, `:core:database`) to shorten build times and enforce clear boundaries.
* **Performance & Startup:**
  * Ship **Baseline Profiles** to improve cold-start speed and scroll smoothness.
  * Profile memory and jank using Android Studio Profiler.
  * Run **LeakCanary** in debug builds to catch memory leaks early.
* **Adaptive Layouts & Accessibility:** Design for phones, tablets, and foldables using window size classes. Support dynamic font scaling, sufficient color contrast, clear content descriptions (for TalkBack), and minimum `48x48 dp` touch targets.

---

## 3. Security, Testing & Release Workflow

* **Security Baselines:** Sensitive production apps align with **OWASP MASVS**:
  * Store sensitive tokens using the Android Keystore system.
  * Enforce HTTPS with strict Network Security Configs.
  * Avoid hardcoding secrets or API keys in client code.
  * Enable **R8** code shrinking, optimization, and obfuscation on release builds.
  * Use the **Play Integrity API** when tamper or device integrity detection matters.
* **Automated Quality Gates:** CI pipelines run static analysis (`Android Lint`, `ktlint`, or `detekt`), unit tests, and instrumented/emulator tests on every pull request before producing a signed **Android App Bundle (AAB)**.
* **Store Compliance & Rollouts:**
  * Meet Google Play’s annual target API level requirements and maintain accurate Data Safety disclosures.
  * Use staged rollouts (internal testing $\rightarrow$ closed beta $\rightarrow$ phased production percentage rollout) paired with real-time crash and ANR (Application Not Responding) monitoring.

---

## 4. Industrial & Enterprise Hardware App Standards

Apps built for logistics, manufacturing floors, retail handhelds, or field technicians typically add the following requirements on top of the standard stack:

* **Device Management (MDM) & Kiosk Mode:** Deployed via Android Enterprise / Managed Google Play, zero-touch enrollment, and Lock Task mode so rugged devices stay locked to the work application.
* **Rugged Hardware & Peripheral SDKs:** Integration with barcode scanners (such as Zebra or Honeywell SDKs), RFID/NFC readers, Bluetooth Low Energy (BLE) sensors, or USB/serial hardware, plus hardware physical key mapping.
* **Resilient Offline Sync Queues:** Persistent local action queues with explicit conflict resolution strategies for warehouses, basements, or rural areas with frequent network dead zones.
* **High-Visibility Field UI:** High-contrast palettes for outdoor glare, oversized touch targets for gloved hands, clear audio/haptic scan feedback, and careful handling of background/foreground service rules so battery optimizations do not kill critical telemetry.