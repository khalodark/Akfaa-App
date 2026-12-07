# AkfaaApp

A home maintenance booking platform for Jordan: customers book technicians who visit their homes.
Built with Kotlin Multiplatform, Compose Multiplatform, Ktor and PostgreSQL + PostGIS.

| App | Platforms | Module |
|---|---|---|
| Customer | Android, iOS | `apps/customer` (Android shell `apps/customer/androidApp`, Xcode project `apps/customer/iosApp`) |
| Provider | Android, iOS | `apps/provider` (Android shell `apps/provider/androidApp`, Xcode project `apps/provider/iosApp`) |
| Management | Windows, macOS, Linux | `apps/admin-desktop` |
| Backend | JVM (Ktor) | `backend/app` |


## Prerequisites

- JDK 21 (the Gradle daemon is pinned to Java 21 in `gradle/gradle-daemon-jvm.properties`)
- Android SDK with platform `android-37.2` (Android Studio installs it); point `local.properties` at it with `sdk.dir=…`
- Xcode (macOS only, for iOS), selected with `sudo xcode-select -s /Applications/Xcode.app/Contents/Developer`
- Docker, for the local database

## Build and test

```
./gradlew check                                   # all tests available on this OS + module dependency rules
./gradlew checkModuleDependencies                 # only the module dependency rules
./gradlew iosSimulatorArm64Test                   # iOS simulator tests (macOS only)
```

## Run

```
docker compose -f docker/docker-compose.yml up -d       # Postgres 18 + PostGIS 3.6 on localhost:5432
./gradlew :backend:app:run                               # backend on :8080 (/health/live, /health/ready)
./gradlew :apps:customer:androidApp:installDebug         # Customer app on a device or emulator
./gradlew :apps:provider:androidApp:installDebug         # Provider app
./gradlew :apps:admin-desktop:run                        # Management desktop app
open apps/customer/iosApp/iosApp.xcodeproj               # Customer iOS app (run from Xcode)
open apps/provider/iosApp/iosApp.xcodeproj               # Provider iOS app
```

## Package

```
./gradlew :apps:customer:androidApp:assembleDebug :apps:provider:androidApp:assembleDebug
./gradlew :apps:admin-desktop:packageDmg                 # macOS (packageMsi on Windows, packageDeb on Linux)
```

## Contributing

