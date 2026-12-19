# MeshTalk Android

MeshTalk is an Android-to-Android offline text messenger. Version 1 uses Bluetooth Classic RFCOMM sockets. It does not need internet, mobile network, SIM card, registration, or a server. Bluetooth is short-range; the app does not provide kilometer-range communication.

## Requirements

- Android Studio with Android SDK Platform 35 installed
- JDK 17 (Android Studio's bundled JDK is suitable)
- Two Android phones running Android 8.0 (API 26) or newer, with Bluetooth

Gradle downloads the Android Gradle Plugin and libraries when the project is first synced. This is a build-time requirement only; messaging itself uses no internet. To build, open the repository root in Android Studio, allow Gradle sync to finish, then choose **Build > Build App Bundle(s) / APK(s) > Build APK(s)**. Install the resulting debug APK on both phones, or connect both phones over USB and press **Run**.

### Build without Android Studio

The **Build Android APK** GitHub Actions workflow builds a debug APK on GitHub. Open the repository's [Actions page](https://github.com/gowthamg172008-bit/MeshTalk/actions/workflows/android-apk.yml), open the latest successful **Build Android APK** run, and download the `meshtalk-debug-apk` artifact. Extract the downloaded ZIP to get `app-debug.apk`, then install that APK on both phones. The workflow can also be started manually with **Run workflow**.

This is a debug APK for testing, not a Play Store release. GitHub Actions needs internet to download build tools and dependencies; the installed app uses Bluetooth and does not need Wi-Fi or internet to message.

## Pair and test with two phones

1. Install and launch MeshTalk on both phones.
2. In each phone's Android Bluetooth settings, turn Bluetooth on and pair the phones. Keep the phones close together and Bluetooth enabled.
3. On either phone, tap **Connect Device** and grant the requested Bluetooth permissions. If prompted, enable Bluetooth.
4. Select the other phone from **Available devices**. The chat opens while the RFCOMM connection is being established.
5. Send a message in either direction. A sender sees **Sent** after it is queued for the Bluetooth link and **Confirmed** after the other phone has stored it and acknowledged it. Incoming messages show **Received**.
6. To test persistence, leave the chat and reopen it by reconnecting to the same phone; history is stored locally in the app's Room database.
7. If the link drops, tap **Reconnect** in the chat. The other phone must still have Bluetooth enabled and MeshTalk running.
8. Tap the photo icon in the message composer to choose and send a picture. Images are resized and compressed to JPEG (up to 1280 pixels on the longest side and 5 MB) before transfer. The receiver saves the image in the app's private storage and acknowledges it after saving.

On Android 8-11, Android requires location permission for Bluetooth discovery. MeshTalk requests fine location for that OS scan requirement; it does not collect or store location. On Android 12 and newer, it requests `BLUETOOTH_SCAN` and `BLUETOOTH_CONNECT`. Pairing can also be done in system Bluetooth settings before scanning.

## Architecture

- Compose UI and navigation in `app/src/main/java/com/meshtalk/ui/` and `MainActivity.kt`
- ViewModels in `app/src/main/java/com/meshtalk/viewmodel/`
- Room message persistence in `app/src/main/java/com/meshtalk/data/`
- `CommunicationTransport` separates the UI/database from transport details; `BluetoothManager` implements Bluetooth Classic RFCOMM
- Messages use a 4-byte length prefix followed by UTF-8 JSON, so stream reads cannot merge or truncate adjacent frames. UUID message IDs and Room's insert-ignore behavior deduplicate repeats. Delivery acknowledgements are sent after the receiving phone persists the message.
- Images are divided into ordered, size-limited frames over the same RFCOMM connection. The app reassembles and stores them locally before acknowledging delivery; no Wi-Fi or internet is used.

Messages and Bluetooth peer IDs remain local to the phones. Message contents are not written to logs. This initial version maintains one active Bluetooth peer per app instance and is designed for nearby direct phone-to-phone use; it does not relay messages as a mesh.
