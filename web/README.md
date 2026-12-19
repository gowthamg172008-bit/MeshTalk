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

Open `http://localhost:3000` on the host computer. The server prints LAN addresses; open the matching `http://<address>:3000` URL in every phone browser.

## Use a phone hotspot (no internet required)

1. Turn on Mobile Hotspot on one phone.
2. Connect the laptop running MeshTalk and the other phone to that hotspot.
3. On the laptop, start MeshTalk with `npm.cmd start` from this `web` folder. If it is already running, keep using that server.
4. On the laptop, run `ipconfig` and find its IPv4 address on the hotspot's Wi-Fi adapter. Open `http://localhost:3000` on the laptop and `http://<laptop-ip>:3000` on both phones.
5. If Windows Firewall asks, allow Node.js on the private network.

The hotspot creates the local network; it does not need an internet connection. If the phones cannot open the page, check that both are connected to the same hotspot and use the laptop's hotspot-network IP, not `localhost` or the phone's IP.

The server stores messages only in memory. Restarting the server clears chat history. Browser display names are saved locally.
