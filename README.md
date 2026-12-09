# Certis Android

Native Android client for Certis, built with Kotlin, Jetpack Compose, and Material 3.

## Run locally

1. Open the repository root in an Android Studio version that supports Android Gradle Plugin 8.13.
2. Select JDK 17 or newer for Gradle and install Android SDK Platform 36 and Build Tools 35.0.0.
3. Run the `app` configuration on a device or emulator with Android 7.0 (API 24) or newer.

To check the project from the command line, point `ANDROID_HOME` to your Android SDK and run:

```sh
./gradlew :app:assembleDebug :app:lintDebug
```

On Windows, run `gradlew.bat :app:assembleDebug :app:lintDebug`.

## Project structure

The single `app` module contains the Compose theme, navigation and starter screens. Analytics, Transactions, Budget and Profile are available from the bottom navigation. Transactions links to Categories and Planned transactions. Profile links to Sign in.

The starter screens are placeholders for the Certis API integration. The app follows the device language (English or Russian) and light or dark theme.
