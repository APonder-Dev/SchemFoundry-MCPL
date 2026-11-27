// Multi-player load test: N offline clients preview, churn and deploy at the same time while Paper's /mspt
// reports the real server tick cost. Phases: idle, wireframe churn, ghost churn, simultaneous deployments.
//
//   node scenario-load.js <server-dir> <java-executable> <mc-version> <port> [players]
//
// Writes <server-dir>/load-results.json. Numbers are measured, not estimated.
'use strict';
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');
const mineflayer = require('mineflayer');
const { Vec3 } = require('vec3');

const [dir, java, version, port, playersArg] = process.argv.slice(2);
const N = Number(playersArg || 10);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const log = [];
const results = { version, players: N, phases: [] };

const jar = fs.readdirSync(dir).find((f) => /^paper-.*\.jar$/.test(f) || f === 'server.jar');
const server = spawn(java, ['-Xms2G', '-Xmx2G', '-Dbstats.relocatecheck=false', '-jar', jar, '--nogui'], { cwd: dir });
let buf = '';
const waiters = [];
function onLine(line) {
  log.push(line);
  for (const w of [...waiters]) {
    if (w.re.test(line)) {
      waiters.splice(waiters.indexOf(w), 1);
      w.resolve(line);
    }
  }
}
for (const st of [server.stdout, server.stderr]) {
  st.setEncoding('utf8');
  st.on('data', (c) => {
    buf += c;
    let i;
    while ((i = buf.indexOf('\n')) >= 0) {
      onLine(buf.slice(0, i).replace(/\x1b\[[0-9;]*m/g, '').replace(/\r$/, ''));
      buf = buf.slice(i + 1);
    }
  });
}
function waitFor(re, ms) {
  return new Promise((resolve, reject) => {
    const w = { re, resolve };
    waiters.push(w);
    setTimeout(() => {
      if (waiters.includes(w)) {
        waiters.splice(waiters.indexOf(w), 1);
        reject(new Error('timeout waiting for ' + re));
      }
    }, ms);
  });
}
function cmd(c) {
  log.push('>>> ' + c);
  server.stdin.write(c + '\n');
}

/** Paper /mspt: "avg/min/max" for the last 5s, 10s and 1m. Returns the 5 s window. */
async function mspt() {
  const p = waitFor(/([\d.]+)\/([\d.]+)\/([\d.]+),/, 10000);
  cmd('mspt');
  const line = await p;
  const m = line.match(/([\d.]+)\/([\d.]+)\/([\d.]+),/);
  return { avg: Number(m[1]), min: Number(m[2]), max: Number(m[3]) };
}

const bots = [];
function counters(b) {
  b.stats = { particles: 0, blockChanges: 0, actionBars: 0 };
  b._client.on('packet', (data, meta) => {
    if (/particle/.test(meta.name)) b.stats.particles++;
    if (meta.name === 'block_change' || meta.name === 'multi_block_change') b.stats.blockChanges++;
    if (meta.name === 'action_bar' || meta.name === 'set_action_bar_text') b.stats.actionBars++;
  });
}
function join(name) {
  return new Promise((resolve, reject) => {
    const b = mineflayer.createBot({ host: '127.0.0.1', port: Number(port), username: name, version, auth: 'offline' });
    b.chatLog = [];
    b.on('messagestr', (m) => b.chatLog.push(m));
    b.once('spawn', () => {
      counters(b);
      resolve(b);
    });
    b.once('error', reject);
    b.once('kicked', (r) => reject(new Error(name + ' kicked ' + JSON.stringify(r))));
  });
}
function resetStats() {
  bots.forEach((b) => { b.stats.particles = 0; b.stats.blockChanges = 0; b.stats.actionBars = 0; });
}
function statsPerBotPerSec(seconds) {
  const sum = (k) => bots.reduce((a, b) => a + b.stats[k], 0) / bots.length / seconds;
  return { particles: Math.round(sum('particles')), blockChanges: Math.round(sum('blockChanges')),
    actionBars: Number(sum('actionBars').toFixed(2)) };
}

/** Each bot keeps moving its crosshair and rotating: the worst case for re-validation. */
async function churn(seconds) {
  const end = Date.now() + seconds * 1000;
  let k = 0;
  while (Date.now() < end) {
    await Promise.all(bots.map(async (b, i) => {
      const x = i * 40 + ((k % 4) * 3);
      await b.lookAt(new Vec3(x + 0.5, -60.01, 10.5), true);
      if (k % 3 === 0) b.swingArm('right');
    }));
    k++;
    await sleep(700);
  }
}

async function perf() {
  const p = waitFor(/SchemFoundry performance: (.*)$/, 10000);
  cmd('sf admin perf reset');
  const line = await p;
  return line.match(/SchemFoundry performance: (.*)$/)[1];
}

async function phase(name, seconds, action) {
  await perf();
  resetStats();
  const t0 = Date.now();
  if (action) {
    await action(seconds);
  } else {
    await sleep(seconds * 1000);
  }
  const m = await mspt();
  const own = await perf();
  const s = statsPerBotPerSec((Date.now() - t0) / 1000);
  results.phases.push({ phase: name, mspt5s: m, schemfoundry: own, perPlayerPerSecond: s });
  console.log(`PHASE ${name}: mspt avg ${m.avg} max ${m.max}; per player/s ${JSON.stringify(s)}`);
  console.log(`  SchemFoundry: ${own}`);
}

(async () => {
  let code = 1;
  try {
    await waitFor(/Done \(.*For help/, 420000);
    cmd('gamerule doDaylightCycle false');
    cmd('difficulty peaceful'); // test environment: no mobs killing the clients
    for (let i = 0; i < N; i++) {
      bots.push(await join('SFLoad' + i));
      await sleep(300);
    }
    await sleep(3000);
    for (let i = 0; i < N; i++) {
      cmd(`tp SFLoad${i} ${i * 40} -60 0`);
      cmd(`clear SFLoad${i}`);
      cmd(`sf give SFLoad${i} example_cabin 2`);
    }
    await sleep(3000);
    await phase('idle (10 players online, no previews)', 10);
    for (const [i, b] of bots.entries()) {
      const item = b.inventory.items().find((it) => it.name === 'paper');
      if (item) await b.equip(item, 'hand');
      await b.lookAt(new Vec3(i * 40 + 0.5, -60.01, 10.5), true);
    }
    for (const b of bots) {
      b.activateItem();
      await sleep(150);
      b.deactivateItem();
    }
    await sleep(3000);
    const started = bots.filter((b) => b.chatLog.some((m) => /Previewing example_cabin/.test(m))).length;
    results.previewsStarted = started;
    console.log('previews started: ' + started + '/' + N);
    await phase('wireframe previews, crosshair moving and rotating', 20, churn);
    for (const b of bots) b.chat('/sf ghoststyle accurate');
    await sleep(3000);
    await phase('ghost previews (accurate), moving and rotating', 20, churn);
    for (const b of bots) b.chat('/sf previewmode wireframe');
    await sleep(2000);
    // Simultaneous deployments by half the players.
    const deployers = bots.slice(0, Math.ceil(N / 2));
    for (const [i, b] of deployers.entries()) {
      await b.lookAt(new Vec3(i * 40 + 0.5, -60.01, 10.5), true);
    }
    await sleep(2500);
    for (const b of deployers) {
      b.once('windowOpen', () => b.clickWindow(11, 0, 0).catch(() => {}));
      b.activateItem();
      await sleep(150);
      b.deactivateItem();
    }
    await sleep(12000);
    const done = deployers.filter((b) => b.chatLog.some((m) => /completed/.test(m))).length;
    const refused = deployers.filter((b) => b.chatLog.some((m) => /Deployment refused/.test(m))).length;
    const queued = deployers.filter((b) => b.chatLog.some((m) => /is queued/.test(m))).length;
    results.deployments = { attempted: deployers.length, completed: done, queued, refused,
      lastMessages: deployers.map((b) => b.chatLog.slice(-3)) };
    console.log(`deployments: ${done}/${deployers.length} completed, ${queued} were queued first, ${refused} refused`);
    await phase('after simultaneous deployments', 5);
    code = started === N ? 0 : 1;
  } catch (e) {
    console.log('ERROR ' + e.stack);
    results.error = String(e);
  } finally {
    for (const b of bots) {
      try { b.quit(); } catch (e) { /* ignore */ }
    }
    await sleep(1500);
    cmd('stop');
    await Promise.race([new Promise((r) => server.once('exit', r)), sleep(90000)]);
    server.kill();
    fs.writeFileSync(path.join(dir, 'load-results.json'), JSON.stringify(results, null, 2));
    fs.writeFileSync(path.join(dir, 'load-server.log'), log.join('\n'));
    console.log('RESULT ' + JSON.stringify(results.deployments || {}));
    process.exit(code);
  }
})();
