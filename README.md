# Co-Driver (Ride Profit Co-Pilot)

An Android Jetpack Compose co-pilot app for Indian gig-economy ride and delivery partners. It inspects incoming ride/delivery offer cards across supported driver apps, calculates the true `₹/km` rate including pickup distance, filters out dead zones, shows a non-blocking floating pill overlay, announces decisions in spoken Telugu (`te-IN`), and optionally performs humanized auto-accept taps.

---

## Download Mobile App (`.apk`)

This repository is configured with a **GitHub Actions** workflow ([`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml)) that automatically compiles the Android application into a downloadable **`co-driver-debug.apk`** and publishes it to [**GitHub Releases**](https://github.com/kalyanreddy777/co-driver/releases) on every push to `main`/`master` (or when triggered manually).

### Option 1: Direct Download from GitHub Releases (Recommended)
- **Direct Latest APK Download:** [`co-driver-debug.apk`](https://github.com/kalyanreddy777/co-driver/releases/latest/download/co-driver-debug.apk)
- **All Releases:** [github.com/kalyanreddy777/co-driver/releases](https://github.com/kalyanreddy777/co-driver/releases)

Download **`co-driver-debug.apk`** directly on your Android phone (Android 7.0 / API 24+) and install it (enable **Install unknown apps** if prompted).

### Option 2: Download pre-built APK from GitHub Actions
1. Open the [**Actions** tab](https://github.com/kalyanreddy777/co-driver/actions/workflows/build-apk.yml) in this repository.
2. Click the latest successful **Build Debug APK** workflow run.
3. Scroll down to **Artifacts** and download **`driver-copilot-debug-apk`**.
4. Extract the zip file to obtain **`app-debug.apk`**, transfer it to your Android phone (Android 7.0 / API 24+), and install it (enable **Install unknown apps** if prompted).

> **Note:** You can also trigger a fresh cloud build anytime via **Actions → Build Debug APK → Run workflow**.

### Option 3: Build the APK locally
```bash
chmod +x gradlew
./gradlew assembleDebug
```
The compiled APK is output to:
```text
app/build/outputs/apk/debug/app-debug.apk
```
*(If `debug.keystore` does not exist in the project root yet, generate a local debug keystore first — see [Build & Signing Notes](#build--signing-notes) below.)*

---

## Key Features

- **Real-Time Ride Card Parser (`RideCardParser`)**
  - Reads visible screen text off the main thread after a fast `hasAcceptCandidate` check.
  - Extracts fare (`₹`, `Rs.`, `INR`), pickup distance, drop distance (converting metres such as `400 m` to `0.4 km`), and drop location text.
  - Computes `trueRatePerKm = fareRupees / (pickupKm + dropKm)` (coerced to at least `0.5 km`).
  - Assigns read confidence (`FULL`, `GUESSED`, `UNREADABLE`) and only auto-taps when both pickup and drop distances are explicitly parsed (`FULL`) and the action is a tap button rather than swipe-to-accept.
- **Two Execution Modes (`EngineMode`)**
  - **Smart Auto-Accept (`TURBO_AUTO_ACCEPT`)**: Applies a `180–240 ms` reaction delay before tapping, with `ACTION_CLICK` or a humanized gesture fallback (`±16 px` inner-bounds jitter, `4–9 px` micro-slide, `45–95 ms` stroke), enforcing a configurable daily auto-accept cap (`5–100` rides/day, reset daily).
  - **Alert-Only Mode (`SAFE_COPILOT`)**: Displays the floating pill and speaks the Telugu voice alert with zero programmatic taps.
- **Non-Blocking Accessibility Overlay Pill (`AccessibilityPill`)**
  - Uses `WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY` with `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE` so it never blocks touches on the driver app's Accept button.
  - Color-coded status: **Green** (good/accepting), **Red** (skipped), **Amber** (unverified/unreadable).
- **Multi-App Binding & Auto-Pause (`RideAccessibilityService`)**
  - System-filtered via [`accessibility_service_config.xml`](app/src/main/res/xml/accessibility_service_config.xml) to the 8 supported gig driver packages.
  - Optionally pauses monitoring other selected apps once a ride is accepted on one platform (with a 60-minute safety timeout).
- **Profit Rules & Dead-Zone Filtering (`ProfitRulesScreen` & Room DB)**
  - Configurable minimum fare (`₹20–₹500`), minimum true `₹/km` (`₹5–₹30/km`), max pickup distance (`0.5–5.0 km`), and daily auto-accept limit.
  - Room-persisted **Preferred** and **Blocked Dead-Zone** tags evaluated directly by `RideAccessibilityService`.
- **Natural Telugu Voice Alerts (`VoiceAnnouncer`)**
  - Configured with `Locale("te", "IN")`, speech rate `0.92f`, and pitch `1.02f` (with phonetic fallback when a native Telugu voice is unavailable) for ride decisions, UPI payment verification tests, vehicle preset changes, and screen help.
- **Today's Hisaab & Pass/Refer (`HisaabScreen`, `PlanReferScreen`)**
  - Displays accepted rides, estimated earnings, fuel saved on skipped rides, and the latest 300 ride evaluations from Room (`ride_logs`).
  - Includes pass status, UPI test flows, and WhatsApp referral code sharing.

---

## Supported Gig Platforms

| Platform | Category | Android Package Name |
| :--- | :--- | :--- |
| Uber | Ride | `com.ubercab.driver` |
| Ola | Ride | `com.olacabs.oladriver` |
| Rapido | Ride | `com.rapido.rider` |
| Porter | Ride | `com.theporter.android.driverpartner` |
| Swiggy | Delivery | `in.swiggy.deliveryapp` |
| Zomato | Delivery | `com.application.zomato.partner` |
| Blinkit | Delivery | `com.grofers.partner` |
| Zepto | Delivery | `com.zeptoconsumer.rider` |

---

## Project Structure

```text
.
├── .github/workflows/
│   └── build-apk.yml                          # GitHub Actions CI workflow building app-debug.apk
├── app/
│   ├── build.gradle.kts                       # App module build config (Compose, Room, KSP, signing)
│   └── src/main/
│       ├── AndroidManifest.xml                # Permissions & RideAccessibilityService declaration
│       ├── java/com/example/
│       │   ├── MainActivity.kt                # Single-activity Compose host & 4-tab navigation
│       │   ├── data/
│       │   │   ├── AppDatabase.kt             # Room database & CoPilotDao (zone_tags, ride_logs)
│       │   │   ├── CoPilotRepository.kt       # SharedPreferences + Room repository
│       │   │   └── Models.kt                  # Enums, entities, vehicle presets, UI models
│       │   ├── service/
│       │   │   ├── RideAccessibilityService.kt# Off-main-thread popup scanner & gesture tapper
│       │   │   ├── RideCardParser.kt          # Fare, pickup/drop distance, and label parser
│       │   │   ├── AccessibilityPill.kt       # Untouchable TYPE_ACCESSIBILITY_OVERLAY pill
│       │   │   ├── FloatingOverlayService.kt  # Fallback overlay service
│       │   │   └── VoiceAnnouncer.kt          # Telugu (te-IN) TextToSpeech announcer
│       │   └── ui/
│       │       ├── CoPilotViewModel.kt        # StateFlow orchestration & permission checks
│       │       ├── i18n/BilingualStrings.kt   # English & Telugu string tables
│       │       ├── screens/
│       │       │   ├── HomeScreen.kt          # Platform chips, Start/Stop engine, mode & permissions
│       │       │   ├── ProfitRulesScreen.kt   # Fare/rate/pickup sliders, zones, voice toggles
│       │       │   ├── HisaabScreen.kt        # Daily earnings & ride log cards
│       │       │   ├── PlanReferScreen.kt     # Subscription pass & referral sharing
│       │       │   └── ScreenPreviews.kt      # Jetpack Compose @Preview definitions
│       │       └── theme/                     # Minimalist dark cockpit theme & typography
│       └── res/
│           ├── values/strings.xml             # App name & accessibility service description
│           └── xml/accessibility_service_config.xml
├── gradle/
│   ├── libs.versions.toml                     # Version catalog (AGP 9.1.1, Kotlin 2.4.21, Room 2.7.0)
│   └── wrapper/                               # Gradle 9.3.1 wrapper JAR & properties
├── gradlew                                    # Gradle wrapper script (Linux/macOS/CI)
└── settings.gradle.kts
```

---

## Tech Stack & Requirements

- **Language:** Kotlin (`2.4.21`)
- **UI:** Jetpack Compose + Material 3 (`composeBom 2024.09.00`)
- **Persistence:** Room (`2.7.0` with KSP) + `SharedPreferences`
- **Build System:** Gradle `9.3.1` / Android Gradle Plugin `9.1.1`
- **SDK Levels:** `minSdk = 24`, `targetSdk = 36`, `compileSdk = 36.1`
- **Java Toolchain:** JDK 17 (Temurin)

---

## Build & Signing Notes

1. **Android Studio Setup:** Open the project root in Android Studio (Meerkat / Narwhal or newer with AGP 9.1.1 support) and let Gradle sync.
2. **Debug Keystore (`debugConfig`):** [`app/build.gradle.kts`](app/build.gradle.kts) points the `debug` build type to `${rootDir}/debug.keystore` (`storePassword` / `keyPassword`: `android`, `keyAlias`: `androiddebugkey`).
   - GitHub Actions automatically generates `debug.keystore` during CI runs if it is absent.
   - If building locally from a fresh clone, generate it once in the project root:
     ```bash
     keytool -genkeypair -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
     ```
3. **Environment Secrets (`.env`):** See [`.env.example`](.env.example) if configuring optional API keys locally (`.env` is gitignored).
4. **Device Permissions:** After installing `app-debug.apk`, open the **Home** tab and grant:
   - **Accessibility Service** (required to read ride cards and show the overlay pill)
   - **Floating Pill Overlay** (optional fallback overlay permission)
   - **Battery Optimization Bypass** (keeps the service active in the background)
