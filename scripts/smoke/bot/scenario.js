// In-game test for SchemFoundry: starts a prepared Paper server (flat world, FAWE, WorldGuard, SchemFoundry),
// joins an offline-mode client and plays real player scenarios: preview controls, particle wireframe, ghost
// preview (client-only blocks), confirmation GUI, deployment, collision, bedrock mode and WorldGuard regions.
//
//   node scenario.js <server-dir> <java-executable> <mc-version> <port>
//
// Writes <server-dir>/bot-results.json and <server-dir>/bot-server.log. Exit code 0 only if every check passed.
'use strict';
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');
const mineflayer = require('mineflayer');
const { Vec3 } = require('vec3');

const [dir, java, version, port] = process.argv.slice(2);
const BOT = 'SFBot';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const results = [];
const log = [];

// ------------------------------------------------------------------ server
const jar = fs.readdirSync(dir).find((f) => /^paper-.*\.jar$/.test(f));
const server = spawn(java, ['-Xms1G', '-Xmx2G', '-Dbstats.relocatecheck=false', '-jar', jar, '--nogui'], { cwd: dir });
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
for (const s of [server.stdout, server.stderr]) {
  s.setEncoding('utf8');
  s.on('data', (c) => {
    buf += c;
    let i;
    while ((i = buf.indexOf('\n')) >= 0) {
      onLine(buf.slice(0, i).replace(/\x1b\[[0-9;]*m/g, ''));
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
/** Asks the server (not the client) what block is at a position. */
async function serverBlockIs(x, y, z, block) {
  const p = waitFor(/Test (passed|failed)/, 10000);
  cmd(`execute if block ${x} ${y} ${z} ${block}`);
  return /passed/.test(await p);
}

function check(name, pass, detail) {
  results.push({ name, pass: !!pass, detail });
  console.log((pass ? 'PASS ' : 'FAIL ') + name + (detail === undefined ? '' : ' - ' + JSON.stringify(detail)));
}

// ------------------------------------------------------------------ client
let bot;
const chat = [];
let particles = 0;

function join() {
  return new Promise((resolve, reject) => {
    const b = mineflayer.createBot({ host: '127.0.0.1', port: Number(port), username: BOT, version, auth: 'offline' });
    b.on('messagestr', (m, pos) => chat.push({ m, pos }));
    b._client.on('packet', (data, meta) => {
      if (/particle/.test(meta.name)) {
        particles++;
      }
    });
    b.once('spawn', () => resolve(b));
    b.once('error', reject);
    b.once('kicked', (r) => reject(new Error('kicked: ' + JSON.stringify(r))));
  });
}

function since(mark) {
  return chat.slice(mark).map((c) => c.m);
}

async function say(text, wait = 800) {
  const mark = chat.length;
  bot.chat(text);
  await sleep(wait);
  return since(mark);
}

async function holdBlueprint() {
  const item = bot.inventory.items().find((i) => i.name === 'paper' || i.name === 'map');
  if (!item) {
    return null;
  }
  await bot.equip(item, 'hand');
  return item;
}

function countBlueprints() {
  return bot.inventory.items().filter((i) => i.name === 'paper').reduce((n, i) => n + i.count, 0);
}

async function lookAtGround(x, z) {
  await bot.lookAt(new Vec3(x + 0.5, -61 + 0.99, z + 0.5), true);
  await sleep(600);
}

async function rightClick() {
  bot.activateItem();
  await sleep(150);
  bot.deactivateItem();
}

async function waitStatus(re, tries = 10) {
  let last = [];
  for (let i = 0; i < tries; i++) {
    last = await say('/sf status', 700);
    if (last.some((m) => re.test(m))) {
      return { ok: true, last };
    }
  }
  return { ok: false, last };
}

async function startPreview(blueprint, x, z) {
  cmd(`clear ${BOT}`);
  await sleep(300);
  cmd(`sf give ${BOT} ${blueprint} 1`);
  await sleep(1200);
  await holdBlueprint();
  await lookAtGround(x, z);
  const mark = chat.length;
  await rightClick();
  await sleep(1500);
  return since(mark);
}

async function confirmViaGui() {
  const win = new Promise((resolve) => bot.once('windowOpen', resolve));
  await rightClick();
  const w = await Promise.race([win, sleep(5000).then(() => null)]);
  if (!w) {
    return { opened: false };
  }
  const title = typeof w.title === 'string' ? w.title : JSON.stringify(w.title);
  const info = w.slots[13];
  const mark = chat.length;
  await bot.clickWindow(11, 0, 0);
  await sleep(4000);
  return { opened: true, title, infoItem: info && info.name, after: since(mark) };
}

// ------------------------------------------------------------------ scenarios
async function scenarios() {
  cmd(`tp ${BOT} 0 -60 0`);
  await sleep(1500);

  // 1. Preview start, wireframe particles, surface validation
  let out = await startPreview('example_cabin', 0, 8);
  check('right-click starts a preview session', out.some((m) => /Previewing example_cabin/.test(m)), out);
  const p0 = particles;
  await sleep(2000);
  check('wireframe particles are sent to the player', particles - p0 > 20, { packets: particles - p0 });
  let st = await waitStatus(/Valid:/);
  check('surface placement on flat ground validates', st.ok, st.last);
  const anchorLine = st.last.find((m) => /anchor/.test(m)) || '';
  check('surface anchor rests on the grass (Y -60)', /anchor 0 -60 8/.test(anchorLine), anchorLine);
  const bar = chat.filter((c) => c.pos === 'game_info').map((c) => c.m);
  check('action bar status reaches the client', bar.some((m) => /Placement valid|Checking excavation/.test(m)),
    bar.slice(-2));

  // 2. Left-click rotates
  bot.swingArm('right');
  await sleep(1200);
  st = await waitStatus(/rotation 90/);
  check('left-click rotates 90 degrees', st.ok, st.last.slice(-2));

  // 3. Ghost preview is client-only
  out = await say('/sf ghoststyle accurate', 2500);
  // cabin floor (cobblestone) at the anchor column, Y -60
  const ghostPos = new Vec3(0, -60, 8);
  const clientBlock = bot.blockAt(ghostPos);
  check('ghost preview shows schematic blocks to the client', clientBlock && clientBlock.name === 'cobblestone',
    clientBlock && clientBlock.name);
  check('ghost preview does not change the server world', await serverBlockIs(0, -60, 8, 'air'));
  out = await say('/sf cancel', 1500);
  const restored = bot.blockAt(ghostPos);
  check('cancelling restores the real blocks on the client', restored && restored.name === 'air',
    restored && restored.name);

  // 4. Confirmation GUI and deployment
  out = await startPreview('example_cabin', 0, 8);
  st = await waitStatus(/Valid:/);
  const before = countBlueprints();
  const gui = await confirmViaGui();
  check('right-click opens the confirmation GUI', gui.opened && /Confirm/i.test(gui.title || ''), gui.title);
  check('construction completes after CONFIRM', (gui.after || []).some((m) => /completed/.test(m)), gui.after);
  check('server world contains the cabin floor', await serverBlockIs(0, -60, 8, 'cobblestone'));
  await sleep(500);
  check('blueprint item consumed only after success', countBlueprints() === before - 1,
    { before, after: countBlueprints() });

  // 5. Overlap with the built cabin is rejected
  // Footprint half on the cabin roof, half on the grass: must not be accepted.
  out = await startPreview('example_cabin', 3, 8);
  st = await waitStatus(/COLLISION|SURFACE/, 6);
  const issues = await say('/sf status', 800);
  check('placing onto an existing build is rejected', issues.some((m) => /COLLISION|SURFACE_UNEVEN|SURFACE_SUPPORT/.test(m)),
    issues);
  await say('/sf cancel');

  // 6. Bedrock mode with the bunker
  out = await startPreview('example_bunker', 20, 0);
  await say('/sf mode bedrock', 600);
  st = await waitStatus(/Valid:/);
  const line = (st.last.find((m) => /anchor/.test(m)) || '');
  check('bedrock mode places the bunker directly above bedrock (Y -63)', st.ok && /anchor 20 -63 0/.test(line),
    st.last);
  await say('/sf cancel');

  // 6b. Nothing in range: the preview must wait, not target the player's own position
  cmd(`clear ${BOT}`);
  cmd(`sf give ${BOT} example_cabin 1`);
  await sleep(1000);
  await holdBlueprint();
  await bot.look(0, Math.PI / 2, true); // straight up at the sky
  await sleep(500);
  out = await (async () => { const m = chat.length; await rightClick(); await sleep(2500); return since(m); })();
  check('no target in range asks the player to aim', out.some((m) => /Look at a block/.test(m)), out);
  out = await say('/sf status', 800);
  check('no placement is validated without a target', !out.some((m) => /Valid:/.test(m)), out);
  await say('/sf cancel');

  // 7. WorldGuard region: not a member -> denied (even as op); member -> allowed
  if (process.env.SKIP_WG) {
    console.log('SKIP WorldGuard scenarios (SKIP_WG set)');
    return;
  }
  cmd(`op ${BOT}`);
  await sleep(800);
  await say('//pos1 30,-64,30', 800);
  await say('//pos2 50,100,50', 800);
  out = await say('/rg define sftest', 1500);
  check('WorldGuard region created', out.some((m) => /new region has been made|made named/i.test(m)), out);
  cmd(`tp ${BOT} 40 -60 22`);
  await sleep(1500);
  out = await startPreview('example_cabin', 40, 40);
  st = await waitStatus(/PROTECTION/);
  check('WorldGuard denies placement for a non-member (op does not bypass)', st.ok,
    st.last.filter((m) => /PROTECTION|Valid/.test(m)));
  await say('/sf cancel');
  cmd(`deop ${BOT}`);
  cmd(`rg addmember -w world sftest ${BOT}`);
  await sleep(1000);
  out = await startPreview('example_cabin', 40, 40);
  st = await waitStatus(/Valid:/);
  check('WorldGuard allows placement for a region member', st.ok, st.last.slice(-2));
  const gui2 = await confirmViaGui();
  check('member deployment inside the region completes', (gui2.after || []).some((m) => /completed/.test(m)),
    gui2.after);
  cmd(`rg flag -w world sftest -g all block-place deny`);
  await sleep(800);
  out = await startPreview('example_cabin', 32, 46);
  st = await waitStatus(/PROTECTION/);
  check('WorldGuard block-place deny flag is honoured for members', st.ok,
    st.last.filter((m) => /PROTECTION|Valid/.test(m)));
  await say('/sf cancel');
}

(async () => {
  let code = 1;
  try {
    await waitFor(/Done \(.*For help/, 420000);
    cmd('gamerule doDaylightCycle false');
    bot = await join();
    await sleep(2000);
    await scenarios();
    code = results.every((r) => r.pass) && results.length > 0 ? 0 : 1;
  } catch (e) {
    console.log('ERROR ' + e.stack);
    check('scenario completed without errors', false, String(e));
  } finally {
    try {
      bot && bot.quit();
    } catch (e) {
      // ignore
    }
    await sleep(1000);
    cmd('stop');
    await Promise.race([new Promise((r) => server.once('exit', r)), sleep(90000)]);
    server.kill();
    fs.writeFileSync(path.join(dir, 'bot-results.json'), JSON.stringify({ version, results }, null, 2));
    fs.writeFileSync(path.join(dir, 'bot-server.log'), log.join('\n'));
    const passed = results.filter((r) => r.pass).length;
    console.log(`RESULT ${passed}/${results.length} passed`);
    process.exit(code);
  }
})();
