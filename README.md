# Pocket IDE

Pocket IDE is a native Android code editor built with Kotlin and Jetpack
Compose. It includes a syntax-highlighted editor, workspace file browser,
Python execution support, and configurable AI-provider integration.

## Build from source

### Requirements

- JDK 17
- Python 3.11
- Android SDK with Android 16 (API 36) and Android SDK Build-Tools 36.0.0
- Internet access for Gradle and dependency downloads

Android Studio is optional. The Gradle wrapper downloads Gradle 8.13 when
needed. Set `ANDROID_HOME` or `ANDROID_SDK_ROOT` to your Android SDK location.
Do not commit `local.properties`; create it locally only if your Gradle setup
needs an explicit SDK path.

### Build a debug APK

On Windows, from PowerShell:

```powershell
.\gradlew.bat assembleDebug
```

On macOS or Linux:

```sh
./gradlew assembleDebug
```

The APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

To install it on a connected Android device with ADB:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Project notes

- The app targets Android 16 (API 36) and supports Android 8.0 (API 26) and
  newer.
- AI features use provider settings configured by the user in the app. A
  provider account or API key may be required.
- Third-party libraries and bundled TextMate grammars retain their respective
  licenses; the project license below applies to Pocket IDE's original work.

## License

Pocket IDE's original project files are released under the MIT License. See
[LICENSE](LICENSE). Third-party components remain under their own licenses.
