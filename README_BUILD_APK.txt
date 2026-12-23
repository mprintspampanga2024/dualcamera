M-PRINTS DUAL VIEW — Android Studio project

FEATURES
- Native Android application using CameraX.
- Requests and checks concurrent front + rear camera availability.
- Side-by-side live previews.
- Starts front and rear photo captures together; saves JPEG files to Pictures/M-PRINTS Dual View.
- Starts two independent MP4 recordings; saves to Movies/M-PRINTS Dual View.
- Video quality selector: 1080p / 720p / 480p, with CameraX quality fallback if the chosen quality is unavailable.
- Uploaded M-PRINTS DUAL VIEW artwork is used as the launcher icon.

ANDROID SUPPORT
- minSdk 26 (Android 8.0) and target/compile SDK 36.
- Android 13, 14, 15 and 16 are within the supported OS range.
- Concurrent-camera functionality is hardware/driver-dependent. The app reports when the phone does not expose a simultaneous front/back camera pair. Some devices may expose concurrent cameras but reject the selected combination of preview + still capture + video; this must be tested on the target handset.
- 1080p is requested where supported by each camera. Device-specific CameraX quality fallback may select a lower resolution.

BUILD AN APK
1. Install Android Studio (with Android SDK Platform 36) and JDK 17.
2. Open this project folder in Android Studio.
3. Allow Gradle sync and SDK installation to complete.
4. Choose Build > Build Bundle(s) / APK(s) > Build APK(s).
5. Debug APK output: app/build/outputs/apk/debug/app-debug.apk

Command line (after Android SDK is installed):
  ./gradlew assembleDebug

INSTALL
Copy app/build/outputs/apk/debug/app-debug.apk to the Android phone and open it to install.
The first launch asks for camera and microphone permissions. Microphone is optional for video audio; deny it if silent videos are preferred.

TESTING NOTE
This source project was prepared from the supplied requirements and icon. It has not been compiled or tested on a physical phone in this environment. The final concurrent-camera support and maximum video quality must be verified on the specific Android device.
