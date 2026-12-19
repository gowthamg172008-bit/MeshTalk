# MeshTalk

MeshTalk contains two separate messaging projects:

- **Android app:** Multiple phones exchange text and compressed photos over one phone hotspot. One phone hosts the group; other phones join by entering the same keyword. No IP typing, laptop, Bluetooth, or internet is needed.
- **Web app:** Browser-based messaging over a shared local Wi-Fi/LAN connection through a Node.js server. It needs a laptop/computer to host the server; see `web/README.md`. Internet access is not required when devices share a local network.

## Android app

The Android Studio project is in `app/`. It uses Kotlin, Jetpack Compose, MVVM, Room, coroutines, and a modular `CommunicationTransport` interface. See [README-ANDROID.md](README-ANDROID.md) for installing the APK and joining a hotspot group without a laptop.

Requirements for source builds: Android Studio, Android SDK Platform 35, JDK 17, and Android phones running Android 8.0 (API 26) or newer. The GitHub Actions workflow can build a debug APK without Android Studio.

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
