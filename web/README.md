# MeshTalk Web

A complete local-network browser messenger. It uses one Node.js WebSocket server and does not require Internet or cloud services.

## Requirements

- Node.js 20 or newer
- A shared Wi-Fi/LAN network
- Android phones or desktop browsers

## Start

```powershell
cd "web"
npm.cmd install
npm.cmd start
```

Open `http://localhost:3000` on the host computer. The server prints LAN addresses; open the matching `http://<address>:3000` URL in every phone browser. Keep phones on the same Wi-Fi network and disable guest/AP isolation if devices cannot see the host.

The server stores messages only in memory. Restarting the server clears chat history. Browser display names are saved locally.
