const displayNameInput = document.querySelector("#displayName");
const saveNameButton = document.querySelector("#saveName");
const userList = document.querySelector("#userList");
const onlineCount = document.querySelector("#onlineCount");
const messageList = document.querySelector("#messageList");
const messageForm = document.querySelector("#messageForm");
const messageInput = document.querySelector("#messageInput");
const sendButton = document.querySelector("#sendButton");
const connectionStatus = document.querySelector("#connectionStatus");
const typingIndicator = document.querySelector("#typingIndicator");
const sidebar = document.querySelector(".sidebar");
const menuButton = document.querySelector("#menuButton");
const toast = document.querySelector("#toast");

let socket;
let clientId = null;
let reconnectTimer = null;
let typingTimer = null;
let reconnectDelay = 700;
const typingUsers = new Map();
const messages = [];

const savedName = localStorage.getItem("meshtalk-name");
displayNameInput.value = savedName || `Guest-${Math.floor(1000 + Math.random() * 9000)}`;

function createMessageId() {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  if (typeof crypto !== "undefined" && typeof crypto.getRandomValues === "function") {
    const bytes = crypto.getRandomValues(new Uint8Array(16));
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    const hex = [...bytes].map((byte) => byte.toString(16).padStart(2, "0")).join("");
    return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
  }
  return "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx".replace(/[xy]/g, (char) => {
    const value = Math.floor(Math.random() * 16);
    return (char === "x" ? value : (value & 0x3) | 0x8).toString(16);
  });
}

function escapeHtml(value) {
  const element = document.createElement("span");
  element.textContent = value;
  return element.innerHTML;
}

function showToast(message) {
  toast.textContent = message;
  toast.classList.add("show");
  window.setTimeout(() => toast.classList.remove("show"), 2600);
}

function setConnected(connected) {
  connectionStatus.innerHTML = `<span class="status-dot${connected ? "" : " offline"}"></span>${connected ? "Connected" : "Disconnected"}`;
  sendButton.disabled = !connected;
}

function renderUsers(users) {
  onlineCount.textContent = String(users.length);
  userList.innerHTML = users.map((user) => `
    <div class="user-row">
      <div class="avatar">${escapeHtml(user.name.slice(0, 1).toUpperCase())}</div>
      <div>
        <strong>${escapeHtml(user.name)}</strong>
        <div class="online-label">${user.id === clientId ? "You" : "Online"}</div>
      </div>
    </div>
  `).join("");
}

function formatTime(timestamp) {
  return new Intl.DateTimeFormat(undefined, {
    hour: "2-digit",
    minute: "2-digit"
  }).format(new Date(timestamp));
}

function renderMessages() {
  if (!messages.length) {
    messageList.innerHTML = `<div class="empty-state"><div><strong>No messages yet</strong><br>Be the first to say hello.</div></div>`;
    return;
  }

  messageList.innerHTML = messages.map((message) => {
    const outgoing = message.senderId === clientId;
    return `
      <article class="message ${outgoing ? "outgoing" : "incoming"}">
        <div class="bubble-wrap">
          <div class="message-meta">${outgoing ? "You" : escapeHtml(message.senderName)} · ${formatTime(message.timestamp)}</div>
          <div class="bubble">${escapeHtml(message.text)}</div>
        </div>
      </article>
    `;
  }).join("");
  messageList.scrollTop = messageList.scrollHeight;
}

function addMessage(message) {
  if (!messages.some((item) => item.id === message.id)) {
    messages.push(message);
  }
  renderMessages();
}

function identify() {
  const name = displayNameInput.value.trim();
  if (!name) {
    showToast("Enter a display name.");
    return;
  }
  localStorage.setItem("meshtalk-name", name);
  socket?.send(JSON.stringify({ type: "identify", name }));
  displayNameInput.blur();
}

function connect() {
  clearTimeout(reconnectTimer);
  const protocol = location.protocol === "https:" ? "wss:" : "ws:";
  socket = new WebSocket(`${protocol}//${location.host}/ws`);

  socket.addEventListener("open", () => {
    reconnectDelay = 700;
    setConnected(true);
    identify();
  });

  socket.addEventListener("message", (event) => {
    let packet;
    try {
      packet = JSON.parse(event.data);
    } catch {
      return;
    }

    if (packet.type === "welcome") {
      clientId = packet.clientId;
      packet.messages.forEach(addMessage);
      renderUsers(packet.users);
    } else if (packet.type === "identified") {
      clientId = packet.clientId;
      displayNameInput.value = packet.name;
    } else if (packet.type === "users") {
      renderUsers(packet.users);
    } else if (packet.type === "message") {
      addMessage(packet.message);
    } else if (packet.type === "typing") {
      if (packet.typing) {
        typingUsers.set(packet.clientId, packet.name);
      } else {
        typingUsers.delete(packet.clientId);
      }
      const names = [...typingUsers.values()].filter((name) => name);
      typingIndicator.textContent = names.length
        ? `${names.slice(0, 3).join(", ")} ${names.length === 1 ? "is" : "are"} typing…`
        : "";
    } else if (packet.type === "error") {
      showToast(packet.message);
    }
  });

  socket.addEventListener("close", () => {
    setConnected(false);
    reconnectTimer = window.setTimeout(connect, reconnectDelay);
    reconnectDelay = Math.min(reconnectDelay * 2, 10000);
  });

  socket.addEventListener("error", () => {
    setConnected(false);
  });
}

saveNameButton.addEventListener("click", identify);
displayNameInput.addEventListener("keydown", (event) => {
  if (event.key === "Enter") identify();
});

messageForm.addEventListener("submit", (event) => {
  event.preventDefault();
  const text = messageInput.value.trim();
  if (!text) return;
  if (socket?.readyState !== WebSocket.OPEN) {
    showToast("Not connected. Check that both devices are on the same Wi-Fi and try again.");
    return;
  }
  try {
    socket.send(JSON.stringify({
      type: "message",
      id: createMessageId(),
      text
    }));
    messageInput.value = "";
    socket.send(JSON.stringify({ type: "typing", typing: false }));
  } catch {
    showToast("Message could not be sent. Please reconnect and try again.");
  }
});

messageInput.addEventListener("input", () => {
  if (socket?.readyState !== WebSocket.OPEN) return;
  socket.send(JSON.stringify({ type: "typing", typing: true }));
  clearTimeout(typingTimer);
  typingTimer = window.setTimeout(() => {
    socket.send(JSON.stringify({ type: "typing", typing: false }));
  }, 1200);
});

menuButton.addEventListener("click", () => sidebar.classList.toggle("open"));
sidebar.addEventListener("click", (event) => {
  if (event.target === sidebar) sidebar.classList.remove("open");
});

renderMessages();
setConnected(false);
connect();
