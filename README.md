# VitaSense

VitaSense is an Android app for tracking sleep, heart rate and mood. Use it as a guest to keep a journal, explore trends, practice paced breathing and compare daily habits. Accounts add cloud sync and family check-ins. AI features use a separately configured provider.

## Find a feature

| Screen | What you can do |
| --- | --- |
| Home → Activity | Start step counting, choose an inactivity reminder or record a walk or run. Open a saved route to replay it. Mood map combines activity endpoints with journal locations. |
| Home → Focus | Time a task, pause, take a break and rate a completed session. Practice visual attention with a shuffled number grid. |
| Home → Screen | Grant usage access in Android settings to view screen time, foreground apps and a comparison with logged sleep. |
| Home → Journal | Add photos, a voice memo or a location to a new or existing entry. |
| Home → Health data | Record heart rate, import CSV or JSON, review coverage and open an assessment. Android 14+ devices with Health Connect can import seven days of heart rate and sleep on demand. |
| Home → Calm space | Choose a breathing timer or a five-senses exercise, then record tension before and after. |
| Mood → Journal | Browse dates, edit entries and compare the factors associated with positive and negative moods. |
| Trends | Compare 7 or 30 days, log sleep, run a personal experiment or open health insights. |
| Profile | Manage privacy, appearance, family, reports, reminders, widgets and account settings. |
| AI | Start a chat. Choose which health and journal details accompany messages under Profile → Privacy. |

See [daily health and file formats](docs/daily-health.md) and [activity, focus and media](docs/mobile.md) for permissions, storage and field checks.

## Build and run

Use JDK 21, Android SDK 36.1 and the included Gradle wrapper. The minimum Android version is 9 (API 28). Set the SDK path in local.properties or ANDROID_HOME.

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:installDebug
```

Use `-PdailyPreview=true` to install a separate debug build alongside the regular app. On a new profile, open **Profile → Settings & Import → Sample data** for a demonstration. Sample imports are blocked when personal readings exist.

The Kotlin client uses a single activity, XML layouts, Fragments, ViewBinding and Room. [AppContainer](app/src/main/java/org/wit/vitasense/AppContainer.kt) wires repositories and recomputation. The [navigation graph](app/src/main/res/navigation/main_nav_graph.xml) lists screens. WorkManager schedules reminders. Delivery may be delayed by quiet hours or Android battery policies.

The [FastAPI service](python_auth_api/README.md) handles accounts, sync, families, AI advice and streaming chat. The app uses the backend URL defined in [app/build.gradle.kts](app/build.gradle.kts). Building the Android app does not deploy the backend.

## Reading the results

- HRV is estimated from pulse samples. Assessment requires sleep, overnight heart rate and personal baseline data. Incomplete days retain the available measurements.
- Local insights use Spearman rank correlation and require at least ten paired days. Mood correlations use category valence averaged by date, independently of journal intensity. The assessment already incorporates physiological measurements, which can affect correlations with its inputs.
- Weekly reports compare the latest seven calendar days with the previous seven. Metric comparisons require at least three recorded days per period. Today may be incomplete. Export and sharing use the Android document picker and FileProvider.
- These summaries describe observations and cannot establish cause or diagnose a condition.

## Privacy and storage

Room schema 8 includes explicit migrations from versions 3 through 7. There is no destructive migration fallback. Signed-in sync covers theme preferences, moods, heart rate and sleep. Journal note uploads and AI chat context are separately controlled in Privacy. Chat history, trusted contacts, experiments, activity, focus, screen summaries, journal attachments and practice logs are stored locally. Family sharing excludes journal text. Widget health details are off by default.

AI explanations for reports and insights require consent for each request. AI requests pass through the backend with the configured provider credentials. Review the selected chat context before sending sensitive information.

## Tests

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat -PdailyPreview=true :app:connectedDebugAndroidTest
```

Use a test device or emulator for instrumentation. The [backend guide](python_auth_api/README.md) covers API checks.
