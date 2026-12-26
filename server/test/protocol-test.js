// Protocol test: simulates an Android guest and a web guest against the PC host.
'use strict';
const { spawn } = require('child_process');
const WebSocket = require('ws');
const assert = require('assert');

const PORT = 18788;
const server = spawn(process.execPath, ['server.js'], {
  cwd: require('path').join(__dirname, '..'),
  env: { ...process.env, PORT: String(PORT), HTTPS_PORT: '18789', SESSION_TOKEN: '', ROOM_NAME: 'Test Room' },
  stdio: ['ignore', 'pipe', 'pipe'],
});

function envelope(event, payload) {
  return JSON.stringify({ version: 1, event, requestId: 'req-' + Math.random(), payload });
}

function client() {
  const ws = new WebSocket(`ws://127.0.0.1:${PORT}/room`);
  const inbox = [];
  const waiters = [];
  ws.on('message', (raw) => {
    const message = JSON.parse(raw.toString());
    const waiter = waiters.findIndex((w) => w.event === message.event);
    if (waiter >= 0) waiters.splice(waiter, 1)[0].resolve(message);
    else inbox.push(message);
  });
  return {
    ws,
    send: (event, payload) => ws.send(envelope(event, payload)),
    waitFor(event, timeoutMs = 4000) {
      const index = inbox.findIndex((m) => m.event === event);
      if (index >= 0) return Promise.resolve(inbox.splice(index, 1)[0]);
      return new Promise((resolve, reject) => {
        const timer = setTimeout(() => reject(new Error(`timeout waiting for ${event}`)), timeoutMs);
        waiters.push({ event, resolve: (m) => { clearTimeout(timer); resolve(m); } });
      });
    },
    opened: new Promise((resolve) => ws.on('open', resolve)),
  };
}

(async () => {
  await new Promise((resolve) => server.stdout.on('data', resolve));
  try {
    // No token needed by default; a stray token field is ignored.
    // Android guest joins.
    const android = client();
    await android.opened;
    android.send('join_request', { roomId: '', displayName: 'Theo Android', sessionToken: '' });
    const androidAccepted = await android.waitFor('join_accepted');
    const androidId = androidAccepted.payload.memberId;
    assert.ok(androidId);
    assert.strictEqual(androidAccepted.payload.room.hostName, 'PC Host');
    assert.strictEqual(androidAccepted.payload.room.members.length, 1);

    // Web guest (iPhone) joins; Android sees member_joined + room_state.
    const web = client();
    await web.opened;
    web.send('join_request', { roomId: '', displayName: 'Sari iPhone', sessionToken: '' });
    const webAccepted = await web.waitFor('join_accepted');
    const webId = webAccepted.payload.memberId;
    assert.strictEqual(webAccepted.payload.room.members.length, 2);
    let joined;
    do { joined = await android.waitFor('member_joined'); }
    while (joined.payload.member.displayName !== 'Sari iPhone');

    // Signaling relay web -> android, sender identity derived by server.
    web.send('signaling', { toMemberId: androidId, signalType: 'offer', data: { sdp: 'v=0 fake' } });
    const signal = await android.waitFor('signaling');
    assert.strictEqual(signal.payload.fromMemberId, webId);
    assert.strictEqual(signal.payload.data.sdp, 'v=0 fake');

    // Channel change broadcasts room_state.
    web.send('channel_changed', { channelId: 'team_a' });
    let state;
    do { state = await android.waitFor('room_state'); }
    while (!state.payload.members.some((m) => m.id === webId && m.channelId === 'team_a'));

    // Heartbeat arrives.
    await web.waitFor('heartbeat', 3000);

    // Leave removes the member.
    web.send('leave_room', {});
    const left = await android.waitFor('member_left');
    assert.strictEqual(left.payload.memberId, webId);

    console.log('protocol-test: OK');
  } finally {
    server.kill('SIGINT');
  }
})().catch((error) => {
  console.error('protocol-test: FAIL', error);
  server.kill('SIGKILL');
  process.exit(1);
});
