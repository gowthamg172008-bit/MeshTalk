# MeshTalk Android

The Android app lets multiple phones send text and compressed photos over one phone hotspot. One phone hosts a group, and other phones find it by entering the same group keyword. No IP address, laptop, Bluetooth, mobile data, internet connection, account, or cloud server is needed.

## Get the app without Android Studio

The previously published APK is [available here](https://github.com/gowthamg172008-bit/MeshTalk/releases/download/v1.1.0-hotspot/app-debug.apk), but it uses the older one-to-one IP-address flow. The group-keyword changes in this source need a new APK build before they can be used on phones.

GitHub Actions also builds a debug APK after Android source changes. To get a newer build, open the repository's [Actions page](https://github.com/gowthamg172008-bit/MeshTalk/actions/workflows/android-apk.yml), choose the latest successful **Build Android APK** run, and download the `meshtalk-debug-apk` artifact. Extract the ZIP to get `app-debug.apk`.

If Android asks, allow the browser or file manager to install unknown apps. This is a debug APK for testing, not a Play Store release.

## Connect phones without a laptop

1. Install and open MeshTalk on all phones.
2. On the host phone, tap **Open hotspot settings** and turn on Mobile Hotspot in Android Settings.
3. Return to MeshTalk, enter a group keyword (3-32 letters or numbers; spaces, hyphens, and underscores are allowed), and tap **Create group**.
4. On every other phone, join the host phone's hotspot in Android Wi-Fi settings, then open MeshTalk.
5. Enter the exact same keyword under **Join a group** and tap **Find and join**. The app searches the hotspot network and connects without anyone typing an IP address.
6. Once connected, open the group chat and send text or photos. The host phone's hotspot and MeshTalk must stay on while chatting. The host supports up to eight connected phones.

Mobile data/internet can be off. The hotspot supplies a local Wi-Fi network; chat traffic stays on that network. If the group is not found, verify every phone is connected to the same hotspot, the host created the group, the keyword matches, and the host MeshTalk app remains open.

## Photos and local storage

The image button in chat selects a picture and compresses it to JPEG (up to 1280 pixels on the longest side and 5 MB) before transfer. Received images and chat history are stored in the app's private local storage. Delivery is acknowledged after the receiving phone saves the message.

## Build from source

Requirements: Android Studio, Android SDK Platform 35, JDK 17, and Android 8.0 (API 26) or newer. Open the repository root in Android Studio and choose **Build > Build App Bundle(s) / APK(s) > Build APK(s)**. The generated APK is at `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions needs internet to download Android build tools and dependencies. Installed phones do not need internet for local hotspot chat.
