import express from "express";
import { createServer } from "node:http";
import os from "node:os";
import { randomUUID } from "node:crypto";
import { fileURLToPath } from "node:url";
import { WebSocketServer, WebSocket } from "ws";

const app = express();
app.use(express.json({ limit: "64kb" }));
app.use(express.static(fileURLToPath(new URL("./public/", import.meta.url))));

const server = createServer(app);
const wss = new WebSocketServer({ server, path: "/ws" });

const users = new Map();
const messages = [];
const MAX_MESSAGES = 500;

function publicUser(client) {
  return { id: client.id, name: client.name };
}

function onlineUsers() {
  return [...users.values()].map(publicUser);
}

function broadcast(payload) {
  const text = JSON.stringify(payload);
  for (const client of users.values()) {
    if (client.socket.readyState === WebSocket.OPEN) {
      client.socket.send(text);
    }
  }
}

app.get("/api/status", (_request, response) => {
  response.json({
    name: "MeshTalk",
    mode: "local-network",
    users: onlineUsers(),
    messageCount: messages.length
  });
});

app.get("/api/messages", (_request, response) => {
  response.json(messages);
});

wss.on("connection", (socket) => {
  const client = { id: randomUUID(), name: "Guest", socket };
  users.set(client.id, client);

  socket.send(JSON.stringify({
    type: "welcome",
    clientId: client.id,
    users: onlineUsers(),
    messages
  }));
  broadcast({ type: "users", users: onlineUsers() });

  socket.on("message", (raw) => {
    let packet;
    try {
      packet = JSON.parse(raw.toString());
    } catch {
      socket.send(JSON.stringify({ type: "error", message: "Invalid message format." }));
      return;
    }

    if (packet.type === "identify") {
      const name = String(packet.name || "").trim().slice(0, 30);
      if (!name) {
        socket.send(JSON.stringify({ type: "error", message: "Display name is required." }));
        return;
      }
      client.name = name;
      broadcast({ type: "users", users: onlineUsers() });
      socket.send(JSON.stringify({ type: "identified", clientId: client.id, name }));
      return;
    }

    if (packet.type === "message") {
      const text = String(packet.text || "").trim().slice(0, 4000);
      if (!text) return;
      const message = {
        id: String(packet.id || randomUUID()),
        senderId: client.id,
        senderName: client.name,
        text,
        timestamp: Date.now()
      };
      const duplicate = messages.findIndex((item) => item.id === message.id);
      if (duplicate === -1) {
        messages.push(message);
        if (messages.length > MAX_MESSAGES) messages.shift();
      }
      broadcast({ type: "message", message });
      socket.send(JSON.stringify({ type: "ack", id: message.id }));
    }

    if (packet.type === "typing") {
      socket.broadcast = true;
      broadcast({
        type: "typing",
        clientId: client.id,
        name: client.name,
        typing: Boolean(packet.typing)
      });
    }
  });

  socket.on("close", () => {
    users.delete(client.id);
    broadcast({ type: "users", users: onlineUsers() });
  });

  socket.on("error", () => {
    users.delete(client.id);
  });
});

function lanAddresses() {
  return Object.values(os.networkInterfaces())
    .flat()
    .filter((entry) => entry && entry.family === "IPv4" && !entry.internal)
    .map((entry) => entry.address);
}

const host = process.env.HOST || "0.0.0.0";
const port = Number(process.env.PORT || 3000);
server.listen(port, host, () => {
  console.log(`MeshTalk Web running at http://localhost:${port}`);
  for (const address of lanAddresses()) {
    console.log(`LAN: http://${address}:${port}`);
  }
});
