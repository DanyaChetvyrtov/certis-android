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

The single `app` module contains the Compose theme, navigation and starter screens. Analytics, Transactions, Budget, Goals and Profile are available from the bottom navigation. Analytics shows cash flow with optional previous-period comparison, stacked monthly spending, and a category breakdown for the selected currency. From Transactions, open Categories to manage income and expense categories, archive or restore them, and see monthly totals by currency. Category insights show coverage by amount, the leading expense and income categories, and a shortcut for assigning categories to uncategorized activity. The Transactions screen also links to Planned transactions. Budget guides you from a monthly forecast through expense constraints and savings optimization to reviewing and applying category limits. Goals provides a currency-specific overview, progress and target dates, monthly plan previews, and contribution history with payments and refunds tied to accounts. Sign in or create an account to open the main app. The Profile tab lets you create or edit profile details, select a preferred currency, manage your photo, and sign out.

Release builds use the Certis API at `https://certis.digital-hustle.ru` by default. To use another deployment, build with `-PcertisApiOrigin=https://your-host`.

Debug builds use `certisDebugApiOrigin` from `gradle.properties`, currently `http://192.168.0.106:8080`. Change this property or override it with `-PcertisDebugApiOrigin=http://your-host:8080` for another local server, then rebuild the app. HTTP is enabled for debug builds when this address uses HTTP. Without this property, debug builds use `certisApiOrigin`.

Authentication uses the API’s session cookies. Planned transactions is a placeholder. The app follows the device language and theme by default. In Profile → Appearance, choose Russian or English and a light or dark theme. The choices apply across the app and persist after restart.
