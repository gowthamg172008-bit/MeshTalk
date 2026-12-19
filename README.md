# MeshTalk

MeshTalk contains two separate messaging projects:

- **Android app:** Android-to-Android messaging over Bluetooth Classic RFCOMM. No Wi-Fi, internet, SIM card, registration, or server is needed. Bluetooth is short-range; this is not a kilometer-range mesh.
- **Web app:** Browser-based messaging over a shared local Wi-Fi/LAN connection (including a phone hotspot) through a Node.js server. It is not Bluetooth and requires the server host and phones to be on the same local network. Internet access is not required.

## Android app

The Android Studio project is in `app/`. It uses Kotlin, Jetpack Compose, MVVM, Room, coroutines, and a modular `CommunicationTransport` interface. It supports text and compressed photo messages over Bluetooth Classic, with no Wi-Fi required.

Requirements: Android Studio, Android SDK Platform 35, JDK 17, and two Android phones running Android 8.0 (API 26) or newer. Open this repository in Android Studio, sync Gradle, then choose **Build > Build App Bundle(s) / APK(s) > Build APK(s)**. Follow the [Android pairing and test guide](README-ANDROID.md) for phone setup.

## Web app

The local-network web app is in `web/`. Install Node.js 20 or newer. From PowerShell:

```powershell
cd web
npm.cmd install
npm.cmd start
```

Open `http://localhost:3000` on the host computer, then open the LAN address printed by the server on devices connected to the same Wi-Fi. Read [web/README.md](web/README.md) for details. Web chat history is held in server memory and clears when the server restarts.

## Privacy

Neither project uses a cloud service or account. The Android app stores message history locally in Room. The web server keeps recent messages in memory and does not persist them to disk.
