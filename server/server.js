// MGOnAir PC local host.
//
// Runs the room signaling server on a PC on the church LAN so that:
//   - Android MGOnAir apps join as guests (ws://, discovery via mDNS or manual IP),
//   - iPhone/iPad Safari and other browsers join as web guests (https:// + wss://,
//     microphone access in Safari requires a secure context).
//
// The wire protocol is identical to the Android host (docs/NETWORK_PROTOCOL.md):
// versioned JSON envelopes over WebSocket at /room, WebRTC audio stays peer-to-peer.
// The PC is the coordinator only; it is not an audio participant and does not
// appear in the roster, so if the PC goes away the Android guests can still run
// their normal host election among themselves.

'use strict';

const http = require('http');
const https = require('https');
const fs = require('fs');
const path = require('path');
const os = require('os');
const crypto = require('crypto');
const { WebSocketServer } = require('ws');
const QRCode = require('qrcode');

const PROTOCOL_VERSION = 1;
const MAX_MEMBERS = 10;
const MAX_MESSAGE_BYTES = 8192;
const HEARTBEAT_MS = 2000;
const JOIN_TIMEOUT_MS = 10000;
const CHANNELS = ['general', 'team_a', 'team_b', 'security', 'emergency'];

const HTTP_PORT = Number(process.env.PORT || 8788);
const HTTPS_PORT = Number(process.env.HTTPS_PORT || 8789);
const ROOM_NAME = (process.env.ROOM_NAME || 'MGOnAir').trim().slice(0, 32) || 'MGOnAir';
const HOST_NAME = (process.env.HOST_NAME || 'PC Host').trim().slice(0, 24) || 'PC Host';
const CERT_FILE = process.env.CERT_FILE || path.join(__dirname, 'certs', 'cert.pem');
const KEY_FILE = process.env.KEY_FILE || path.join(__dirname, 'certs', 'key.pem');

const roomId = crypto.randomUUID();
// No token by default: anyone on the local network with the app or the
// web-guest QR may join, and the host controls the room manually.
// Set SESSION_TOKEN only if a deployment really wants the old behaviour.
const sessionToken = process.env.SESSION_TOKEN || '';

/** memberId -> { id, displayName, isHost, channelId, socket } */
const members = new Map();

function envelope(event, payload, requestId) {
  return JSON.stringify({
    version: PROTOCOL_VERSION,
    event,
    requestId: requestId || crypto.randomUUID(),
    payload: payload || {},
  });
}

function publicMember(member) {
  return {
    id: member.id,
    displayName: member.displayName,
    isHost: false,
    channelId: member.channelId,
  };
}

function roomStatePayload() {
  const list = [...members.values()].map(publicMember);
  return {
    roomId,
    roomName: ROOM_NAME,
    hostName: HOST_NAME,
    members: list,
    status: list.length >= MAX_MEMBERS ? 'full' : 'open',
  };
}

function send(socket, event, payload, requestId) {
  if (socket.readyState === socket.OPEN) {
    socket.send(envelope(event, payload, requestId));
  }
}

function broadcast(event, payload) {
  const message = envelope(event, payload);
  for (const member of members.values()) {
    if (member.socket.readyState === member.socket.OPEN) member.socket.send(message);
  }
}

function broadcastRoomState() {
  broadcast('room_state', roomStatePayload());
  updateDiscovery();
}

function tokenValid(supplied) {
  if (!sessionToken) return true;
  if (typeof supplied !== 'string' || supplied.length !== sessionToken.length) return false;
  return crypto.timingSafeEqual(Buffer.from(supplied), Buffer.from(sessionToken));
}

function normalizeDisplayName(raw) {
  if (typeof raw !== 'string') return null;
  const name = raw.trim().replace(/\s+/g, ' ');
  return name.length >= 2 && name.length <= 24 ? name : null;
}

function reject(socket, reason, message, requestId) {
  send(socket, 'join_rejected', { reason, message }, requestId);
  socket.close(1008, message.slice(0, 120));
}

function handleConnection(socket) {
  let memberId = null;
  const joinTimer = setTimeout(() => {
    if (!memberId) reject(socket, 'join_timeout', 'Send join_request before other room events.');
  }, JOIN_TIMEOUT_MS);

  socket.on('message', (raw) => {
    let message;
    try {
      message = JSON.parse(raw.toString('utf8'));
    } catch {
      if (!memberId) reject(socket, 'invalid_protocol', 'Invalid room protocol.');
      return;
    }
    if (message.version !== PROTOCOL_VERSION || typeof message.event !== 'string' ||
        typeof message.payload !== 'object' || message.payload === null) {
      if (!memberId) reject(socket, 'invalid_protocol', 'Invalid room protocol.');
      return;
    }
    const payload = message.payload;

    if (!memberId) {
      if (message.event !== 'join_request') {
        reject(socket, 'join_required', 'Send join_request before other room events.', message.requestId);
        return;
      }
      clearTimeout(joinTimer);
      if (payload.roomId && payload.roomId !== roomId) {
        reject(socket, 'room_not_found', 'This room ID does not match the selected room.', message.requestId);
        return;
      }
      if (!tokenValid(payload.sessionToken)) {
        reject(socket, 'invalid_token', 'The room session token is invalid.', message.requestId);
        return;
      }
      const displayName = normalizeDisplayName(payload.displayName);
      if (!displayName) {
        reject(socket, 'invalid_name', 'Display name must be 2-24 characters.', message.requestId);
        return;
      }

      const requestedId = typeof payload.memberId === 'string' ? payload.memberId : '';
      if (requestedId) {
        // Rejoin after a dropped connection, restoring the roster identity.
        const existing = members.get(requestedId);
        if (!existing) {
          reject(socket, 'unknown_member', 'This participant is not part of the restored room.', message.requestId);
          return;
        }
        if (existing.displayName !== displayName) {
          reject(socket, 'member_identity_mismatch', 'The participant name does not match the restored room.', message.requestId);
          return;
        }
        if (existing.socket && existing.socket.readyState === existing.socket.OPEN) {
          reject(socket, 'member_already_connected', 'This participant is already connected.', message.requestId);
          return;
        }
        existing.socket = socket;
        memberId = existing.id;
        send(socket, 'join_accepted', { memberId, room: roomStatePayload() }, message.requestId);
        broadcast('member_rejoined', { memberId });
        broadcastRoomState();
        return;
      }

      if (members.size >= MAX_MEMBERS) {
        reject(socket, 'room_full', `This room is full (${MAX_MEMBERS}/${MAX_MEMBERS}).`, message.requestId);
        return;
      }
      const member = {
        id: crypto.randomUUID(),
        displayName,
        channelId: 'general',
        socket,
      };
      members.set(member.id, member);
      memberId = member.id;
      send(socket, 'join_accepted', { memberId, room: roomStatePayload() }, message.requestId);
      broadcast('member_joined', { member: publicMember(member) });
      broadcastRoomState();
      console.log(`+ ${displayName} joined (${members.size}/${MAX_MEMBERS})`);
      return;
    }

    const member = members.get(memberId);
    if (!member) return;

    switch (message.event) {
      case 'leave_room':
        socket.close(1000, 'Left the room.');
        break;
      case 'heartbeat':
        break;
      case 'channel_changed':
        if (CHANNELS.includes(payload.channelId) && member.channelId !== payload.channelId) {
          member.channelId = payload.channelId;
          broadcastRoomState();
        }
        break;
      case 'signaling': {
        const target = members.get(payload.toMemberId);
        if (!target || target.id === memberId) return;
        if (!['offer', 'answer', 'ice_candidate'].includes(payload.signalType)) return;
        if (typeof payload.data !== 'object' || payload.data === null) return;
        send(target.socket, 'signaling', {
          fromMemberId: memberId,
          signalType: payload.signalType,
          data: payload.data,
        });
        break;
      }
      default:
        break;
    }
  });

  socket.on('close', () => {
    clearTimeout(joinTimer);
    if (!memberId) return;
    const member = members.get(memberId);
    // Only remove if this socket is still the member's live connection; a
    // rejoined member may already have replaced it.
    if (member && member.socket === socket) {
      members.delete(memberId);
      console.log(`- ${member.displayName} left (${members.size}/${MAX_MEMBERS})`);
      broadcast('member_left', { memberId });
      broadcastRoomState();
    }
  });
  socket.on('error', () => {});
}

setInterval(() => {
  broadcast('heartbeat', { timestamp: Date.now() });
}, HEARTBEAT_MS).unref();

// --- HTTP(S) static + operator page ---------------------------------------

const publicDir = path.join(__dirname, 'public');
const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.png': 'image/png',
  '.svg': 'image/svg+xml',
  '.ico': 'image/x-icon',
};

function lanAddresses() {
  const addresses = [];
  for (const entries of Object.values(os.networkInterfaces())) {
    for (const entry of entries || []) {
      if (entry.family === 'IPv4' && !entry.internal) addresses.push(entry.address);
    }
  }
  return addresses;
}

function joinUrls(host) {
  return {
    web: `https://${host}:${HTTPS_PORT}/${sessionToken ? `?token=${sessionToken}` : ''}`,
    android: `localintercom://join?host=${host}&port=${HTTP_PORT}${sessionToken ? `&token=${sessionToken}` : ''}`,
  };
}

async function operatorPage(host) {
  const urls = joinUrls(host);
  const [webQr, androidQr] = await Promise.all([
    QRCode.toDataURL(urls.web, { width: 320, margin: 1 }),
    QRCode.toDataURL(urls.android, { width: 320, margin: 1 }),
  ]);
  return `<!doctype html>
<html lang="id"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>MGOnAir PC Host</title>
<style>
  body{font-family:system-ui,sans-serif;background:#0a2a54;color:#fff;margin:0;padding:24px;text-align:center}
  .cards{display:flex;gap:20px;justify-content:center;flex-wrap:wrap;margin-top:20px}
  .card{background:#fff;color:#123;border-radius:16px;padding:18px;width:340px}
  .card img{width:300px;height:300px}
  code{word-break:break-all;font-size:12px;color:#456}
  .members{margin-top:22px;color:#cfe4ff}
</style></head><body>
<h1>MGOnAir — ${ROOM_NAME}</h1>
<p>Host PC di <b>${host}</b> · peserta saat ini: <b>${members.size}/${MAX_MEMBERS}</b></p>
<div class="cards">
  <div class="card"><h2>iPhone / iPad (Safari)</h2><img src="${webQr}" alt="QR web guest">
    <p>Scan, isi nama, lalu Join.</p><code>${urls.web}</code></div>
  <div class="card"><h2>Android (aplikasi MGOnAir)</h2><img src="${androidQr}" alt="QR Android">
    <p>Scan dari kamera HP, atau cari room-nya di aplikasi.</p><code>${urls.android}</code></div>
</div>
<p class="members">Manual Android: IP <b>${host}</b> · port <b>${HTTP_PORT}</b>, tanpa token.<br>
Siapa pun di jaringan lokal yang punya aplikasi atau scan QR ini bisa join, jadi bagikan hanya ke tim.</p>
<script>setTimeout(()=>location.reload(),15000)</script>
</body></html>`;
}

function handleHttp(req, res) {
  const url = new URL(req.url, 'http://localhost');
  const host = (req.headers.host || '').split(':')[0] || lanAddresses()[0] || 'localhost';

  if (url.pathname === '/host') {
    operatorPage(host).then((html) => {
      res.writeHead(200, { 'Content-Type': MIME['.html'], 'Cache-Control': 'no-store' });
      res.end(html);
    }).catch(() => { res.writeHead(500); res.end('error'); });
    return;
  }

  const fileName = url.pathname === '/' ? 'index.html' : url.pathname.slice(1);
  const filePath = path.join(publicDir, fileName);
  if (!filePath.startsWith(publicDir) || !fs.existsSync(filePath) || !fs.statSync(filePath).isFile()) {
    res.writeHead(404, { 'Content-Type': 'text/plain' });
    res.end('Not found');
    return;
  }
  res.writeHead(200, {
    'Content-Type': MIME[path.extname(filePath)] || 'application/octet-stream',
    'Cache-Control': 'no-store',
  });
  fs.createReadStream(filePath).pipe(res);
}

function attachWebSocket(server) {
  const wss = new WebSocketServer({ server, path: '/room', maxPayload: MAX_MESSAGE_BYTES });
  wss.on('connection', handleConnection);
  return wss;
}

const httpServer = http.createServer(handleHttp);
attachWebSocket(httpServer);

let httpsServer = null;
const hasCert = fs.existsSync(CERT_FILE) && fs.existsSync(KEY_FILE);
if (hasCert) {
  httpsServer = https.createServer(
    { cert: fs.readFileSync(CERT_FILE), key: fs.readFileSync(KEY_FILE) },
    handleHttp
  );
  attachWebSocket(httpsServer);
}

// --- mDNS discovery for the Android app ------------------------------------

let bonjour = null;
let publishedService = null;
function publishDiscovery() {
  try {
    const { Bonjour } = require('bonjour-service');
    bonjour = new Bonjour();
    publishedService = bonjour.publish({
      name: `MGOnAir-${roomId.slice(0, 8)}`,
      type: 'localintercom',
      port: HTTP_PORT,
      txt: {
        id: roomId,
        name: ROOM_NAME,
        host: HOST_NAME,
        count: String(members.size),
        max: String(MAX_MEMBERS),
        status: members.size >= MAX_MEMBERS ? 'full' : 'open',
      },
    });
    publishedService.on('error', (error) => {
      console.warn('mDNS advertisement failed (manual join still works):', error.message);
    });
  } catch (error) {
    console.warn('mDNS unavailable (manual join still works):', error.message);
  }
}

let discoveryTimer = null;
function updateDiscovery() {
  if (!bonjour || discoveryTimer) return;
  // TXT updates need a republish; debounce so join/leave bursts stay cheap.
  discoveryTimer = setTimeout(() => {
    discoveryTimer = null;
    try {
      if (publishedService) publishedService.stop(() => publishDiscovery());
      else publishDiscovery();
    } catch { /* manual join still works */ }
  }, 1000);
  discoveryTimer.unref();
}

// --- start ------------------------------------------------------------------

httpServer.listen(HTTP_PORT, '0.0.0.0', async () => {
  publishDiscovery();
  const addresses = lanAddresses();
  console.log(`MGOnAir PC host — room "${ROOM_NAME}"`);
  console.log(`Android signaling : ws://<pc-ip>:${HTTP_PORT}/room`);
  if (httpsServer) {
    httpsServer.listen(HTTPS_PORT, '0.0.0.0', () => {
      console.log(`Web guest (iOS)   : https://<pc-ip>:${HTTPS_PORT}/`);
    });
  } else {
    console.log('Web guest (iOS)   : HTTPS certificate not found, see server/README.md');
    console.log(`                    (expected ${CERT_FILE} and ${KEY_FILE})`);
  }
  for (const address of addresses) {
    const urls = joinUrls(address);
    console.log(`\nOperator page     : http://${address}:${HTTP_PORT}/host`);
    console.log(`iOS web guest     : ${urls.web}`);
    console.log(`Android invite    : ${urls.android}`);
    try {
      console.log(await QRCode.toString(urls.web, { type: 'terminal', small: true }));
      console.log('QR di atas untuk iPhone/iPad. QR Android ada di halaman operator.');
    } catch { /* QR is a convenience only */ }
  }
  if (addresses.length === 0) {
    console.log('\nTidak ada alamat LAN terdeteksi. Sambungkan PC ke Wi-Fi/LAN gereja dulu.');
  }
});

process.on('SIGINT', () => {
  broadcast('room_state', { ...roomStatePayload(), status: 'closed' });
  if (publishedService) publishedService.stop(() => process.exit(0));
  else process.exit(0);
  setTimeout(() => process.exit(0), 500).unref();
});
