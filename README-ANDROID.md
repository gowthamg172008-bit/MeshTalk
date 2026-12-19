# MeshTalk Android

The Android app lets two phones send text and compressed photos directly over a phone hotspot. One phone hosts a local chat socket; the other joins that phone's hotspot and connects using the host phone's IP address. No laptop, Bluetooth, mobile data, internet connection, account, or cloud server is needed.

## Get the app without Android Studio

Download the latest hotspot test APK directly: [app-debug.apk](https://github.com/gowthamg172008-bit/MeshTalk/releases/download/v1.1.0-hotspot/app-debug.apk). Install this same APK on both phones. If you previously installed an older MeshTalk test APK, uninstall it first.

GitHub Actions also builds a debug APK after Android source changes. To get a newer build, open the repository's [Actions page](https://github.com/gowthamg172008-bit/MeshTalk/actions/workflows/android-apk.yml), choose the latest successful **Build Android APK** run, and download the `meshtalk-debug-apk` artifact. Extract the ZIP to get `app-debug.apk`.

If Android asks, allow the browser or file manager to install unknown apps. This is a debug APK for testing, not a Play Store release.

## Connect two phones without a laptop

1. Install and open MeshTalk on both phones.
2. On Phone 1, tap **Open hotspot settings** and turn on Mobile Hotspot in Android Settings. Keep MeshTalk open.
3. On Phone 1, tap **Refresh address**. Note the host IP address shown in MeshTalk.
4. On Phone 2, join Phone 1's hotspot in Android Wi-Fi settings, then open MeshTalk.
5. On Phone 2, enter Phone 1's IP address under **Join another phone**, then tap **Connect**.
6. When the phones connect, open the chat and send text or photos. The host phone's hotspot and MeshTalk must stay on while chatting.

Mobile data/internet can be off. The hotspot supplies a local Wi-Fi network; chat traffic stays on that network. If connecting fails, verify both phones are on the same hotspot, refresh the host address, and check that the host MeshTalk app remains open.

## Photos and local storage

The image button in chat selects a picture and compresses it to JPEG (up to 1280 pixels on the longest side and 5 MB) before transfer. Received images and chat history are stored in the app's private local storage. Delivery is acknowledged after the receiving phone saves the message.

## Build from source

Requirements: Android Studio, Android SDK Platform 35, JDK 17, and Android 8.0 (API 26) or newer. Open the repository root in Android Studio and choose **Build > Build App Bundle(s) / APK(s) > Build APK(s)**. The generated APK is at `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions needs internet to download Android build tools and dependencies. Installed phones do not need internet for local hotspot chat.
