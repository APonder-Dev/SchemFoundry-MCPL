// In-game FactionsUUID + Vault test for SchemFoundry on the DrugRun Paper 26.3 server.
//
// Two offline-mode clients (SFBot, SFRival) join through ViaVersion/ViaBackwards (the bots speak 26.1). The server
// must temporarily run with online-mode=false; scripts/smoke/drugrun-bot.sh handles backup, config and restore.
// Builds a glass test platform at Y 149 around X 2992..3071, Z 2992..3007 and checks:
//   wilderness allowed, own faction claim allowed, rival faction claim denied, Vault money charged on success,
//   deployment refused (and nothing charged) when the player cannot afford it, a player in the build area blocks
//   it, the library GUI, PlaceholderAPI values, a refund after an injected build failure, and a refund after a real
//   server crash mid-build (the server is halted and restarted; startup recovery must roll back and refund).
// The server is started with -Dschemfoundry.test.fail-blueprint=sf_test_fail and
// -Dschemfoundry.test.halt-blueprint=sf_test_crash (test-only fault injection).
//
//   node scenario-drugrun.js <server-dir> <java-executable> <port>
'use strict';
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');
const mineflayer = require('mineflayer');
const { Vec3 } = require('vec3');

const [dir, java, port] = process.argv.slice(2);
const VERSION = '26.1';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const results = [];
const log = [];

let server;
let buf = '';
const waiters = [];
function startServer() {
  buf = '';
  server = spawn(java, ['-Xms2G', '-Xmx4G', '-Dschemfoundry.test.fail-blueprint=sf_test_fail',
    '-Dschemfoundry.test.halt-blueprint=sf_test_crash', '-jar', 'server.jar', '--nogui'], { cwd: dir });
  for (const st of [server.stdout, server.stderr]) {
    st.setEncoding('utf8');
    st.on('data', (c) => {
      buf += c;
      let i;
      while ((i = buf.indexOf('\n')) >= 0) {
        onLine(buf.slice(0, i).replace(/\x1b\[[0-9;]*m/g, ''));
        buf = buf.slice(i + 1);
      }
    });
  }
}
function onLine(line) {
  log.push(line);
  for (const w of [...waiters]) {
    if (w.re.test(line)) {
      waiters.splice(waiters.indexOf(w), 1);
      w.resolve(line);
    }
  }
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
async function balance(name) {
  const p = waitFor(new RegExp('Balance of ' + name + '[^0-9-]*([-0-9,.]+)'), 10000);
  cmd('balance ' + name);
  const line = await p;
  return Number(line.match(new RegExp('Balance of ' + name + '[^0-9-]*([-0-9,.]+)'))[1].replace(/,/g, ''));
}
function check(name, pass, detail) {
  results.push({ name, pass: !!pass, detail });
  console.log((pass ? 'PASS ' : 'FAIL ') + name + (detail === undefined ? '' : ' - ' + JSON.stringify(detail)));
}

function join(username) {
  return new Promise((resolve, reject) => {
    const b = mineflayer.createBot({ host: '127.0.0.1', port: Number(port), username, version: VERSION, auth: 'offline',
      physicsEnabled: false });
    // ViaBackwards 5.12.3 mistranslates 26.1 movement packets for Paper 26.3 ("Invalid move player packet").
    // The bots never walk (they are moved with /tp), so their position packets are suppressed; rotation, chat,
    // item use, arm swings and inventory clicks are sent normally.
    const write = b._client.write.bind(b._client);
    b._client.write = (name, params) => (name === 'position' || name === 'position_look' ? undefined : write(name, params));
    b.chatLog = [];
    b.on('messagestr', (m) => b.chatLog.push(m));
    b.on('windowOpen', (w) => {
      if (!b.expectWindow) {
        try { b.closeWindow(w); } catch (e) { /* ignore */ }
      }
    });
    b.once('spawn', () => resolve(b));
    b.once('error', reject);
    b.once('kicked', (r) => reject(new Error(username + ' kicked: ' + JSON.stringify(r))));
  });
}

async function say(b, text, wait = 900) {
  const mark = b.chatLog.length;
  b.chat(text);
  await sleep(wait);
  return b.chatLog.slice(mark);
}

async function place(b, x, z) {
  cmd(`tp ${b.username} ${x} 150 ${z - 6}`);
  await sleep(1500);
}

async function preview(b, blueprint, x, z, y) {
  cmd(`clear ${b.username}`);
  await sleep(300);
  cmd(`sf give ${b.username} ${blueprint} 1`);
  await sleep(1200);
  const item = b.inventory.items().find((i) => i.name === 'paper');
  if (!item) {
    return ['no blueprint item received'];
  }
  await b.equip(item, 'hand');
  await b.lookAt(new Vec3(x + 0.5, 149.99, z + 0.5), true);
  await sleep(700);
  const mark = b.chatLog.length;
  b.activateItem();
  await sleep(150);
  b.deactivateItem();
  await sleep(1800);
  await say(b, `/sf y ${y}`, 600);
  return b.chatLog.slice(mark);
}

async function status(b, re, tries = 12) {
  let last = [];
  for (let i = 0; i < tries; i++) {
    last = await say(b, '/sf status', 800);
    if (last.some((m) => re.test(m))) {
      return { ok: true, last };
    }
  }
  return { ok: false, last };
}

async function confirm(b) {
  b.expectWindow = true;
  const win = new Promise((resolve) => b.once('windowOpen', resolve));
  b.activateItem();
  await sleep(150);
  b.deactivateItem();
  const w = await Promise.race([win, sleep(6000).then(() => null)]);
  b.expectWindow = false;
  if (!w) {
    return { opened: false, after: [] };
  }
  const mark = b.chatLog.length;
  await b.clickWindow(11, 0, 0);
  await sleep(5000);
  return { opened: true, after: b.chatLog.slice(mark) };
}

function claimed(lines) {
  return lines.some((m) => /claimed|claim(ed)? (this )?land/i.test(m)) && !lines.some((m) => /can ?not claim|need more power/i.test(m));
}

async function scenarios(bot, rival) {
  // Test platform (chunks are loaded around the bots first).
  await place(bot, 3032, 3000);
  await place(rival, 3064, 3000);
  await sleep(3000);
  cmd('fill 2992 149 2992 3071 149 3007 minecraft:glass');
  await sleep(1000);
  await place(bot, 3032, 3000);
  await place(rival, 3064, 3000);

  // Factions: rival claims chunk (191,187), SFBot claims chunk (189,187); chunk (187,187) stays wilderness.
  let out = await say(rival, '/f create sfrival', 1500);
  cmd(`tp ${rival.username} 3064 150 3000`);
  await sleep(1200);
  out = out.concat(await say(rival, '/f claim', 1500));
  check('rival faction created and claimed its chunk', claimed(out), out.slice(-4));
  out = await say(bot, '/f create sfbots', 1500);
  cmd(`tp ${bot.username} 3032 150 3000`);
  await sleep(1200);
  out = out.concat(await say(bot, '/f claim', 1500));
  check('SFBot faction created and claimed its chunk', claimed(out), out.slice(-4));

  // 1. Wilderness
  await place(bot, 3000, 3000);
  out = await preview(bot, 'example_bunker', 3000, 3000, 160);
  check('preview starts on 26.3 through ViaVersion', out.some((m) => /Previewing example_bunker/.test(m)), out);
  let st = await status(bot, /Valid:/);
  check('wilderness placement allowed', st.ok, st.last.slice(-2));
  await say(bot, '/sf cancel');

  // 2. Own faction land
  await place(bot, 3032, 3000);
  await preview(bot, 'example_bunker', 3032, 3000, 160);
  st = await status(bot, /Valid:/);
  check('placement in own faction claim allowed', st.ok, st.last.slice(-2));
  await say(bot, '/sf cancel');

  // 3. Rival faction land
  await place(bot, 3064, 3000);
  await preview(bot, 'example_bunker', 3064, 3000, 160);
  st = await status(bot, /PROTECTION/);
  check('placement in rival faction claim denied', st.ok && st.last.some((m) => /sfrival/i.test(m)),
    st.last.filter((m) => /PROTECTION|Valid/.test(m)));
  await say(bot, '/sf cancel');

  // 4. Vault cost charged on success
  cmd(`eco set ${bot.username} 1000`);
  await sleep(800);
  await place(bot, 3000, 3000);
  await preview(bot, 'sf_test_paid', 3000, 3000, 165);
  st = await status(bot, /Valid:/);
  const before = await balance(bot.username);
  const c = await confirm(bot);
  const done = c.after.some((m) => /completed/.test(m));
  const after = await balance(bot.username);
  check('paid deployment completes', c.opened && done, c.after);
  check('Vault charged exactly the blueprint cost (250)', done && before - after === 250, { before, after });

  // 5. Cannot afford: refused, nothing charged, item kept
  cmd(`eco set ${bot.username} 10`);
  await sleep(800);
  await preview(bot, 'sf_test_paid', 3000, 3000, 180);
  st = await status(bot, /Valid:/);
  const c2 = await confirm(bot);
  const bal2 = await balance(bot.username);
  const refused = c2.after.some((m) => /cannot afford/i.test(m));
  check('deployment refused when the player cannot afford it', refused, c2.after);
  check('nothing charged when refused', bal2 === 10, { balance: bal2 });
  check('blueprint item kept when refused', bot.inventory.items().some((i) => i.name === 'paper'));
  await say(bot, '/sf cancel');

  // 6. A player standing in the build area blocks it
  await place(bot, 3000, 3000);
  await preview(bot, 'example_bunker', 3000, 2996, 150);
  st = await status(bot, /ENTITY/);
  check('player standing in the build area blocks placement', st.ok, st.last.filter((m) => /ENTITY|Valid/.test(m)));
  await say(bot, '/sf cancel');

  // 7. Library GUI
  bot.expectWindow = true;
  const libWin = new Promise((resolve) => bot.once('windowOpen', resolve));
  bot.chat('/sf library');
  const lw = await Promise.race([libWin, sleep(5000).then(() => null)]);
  const title = lw ? (typeof lw.title === 'string' ? lw.title : JSON.stringify(lw.title)) : '';
  const entries = lw ? lw.slots.slice(0, 45).filter((x) => x).length : 0;
  check('library GUI lists the blueprints', lw && /Blueprint Library/.test(title) && entries >= 2, { title, entries });
  if (lw) {
    cmd(`clear ${bot.username}`);
    await sleep(500);
    await bot.clickWindow(0, 0, 0);
    await sleep(1500);
    check('admin click in the library hands out a blueprint', bot.inventory.items().some((i) => i.name === 'paper'));
    bot.closeWindow(lw);
  }
  bot.expectWindow = false;

  // 8. PlaceholderAPI
  await preview(bot, 'example_bunker', 3000, 3000, 210); // clear air: the paid bunker occupies Y 165-170
  await status(bot, /Valid:/);
  const papi = {};
  for (const ph of ['previewing', 'session_blueprint', 'session_mode', 'session_status', 'blueprints']) {
    const line = waitFor(new RegExp('SFPH-' + ph + ':'), 4000).then((l) => l.split('SFPH-' + ph + ':')[1].trim())
      .catch(() => '?');
    cmd(`papi parse ${bot.username} SFPH-${ph}:%schemfoundry_${ph}%`);
    papi[ph] = await Promise.race([line, sleep(4000).then(() => '?')]);
    await sleep(200);
  }
  check('PlaceholderAPI exposes the preview session', papi.previewing === 'true'
      && papi.session_blueprint === 'example_bunker' && papi.session_mode === 'customy'
      && papi.session_status === 'valid' && Number(papi.blueprints) >= 2, papi);
  await say(bot, '/sf cancel');

  // 9. Injected failure after excavation: rolled back, money refunded, blueprint kept
  cmd(`eco set ${bot.username} 1000`);
  await sleep(800);
  await preview(bot, 'sf_test_fail', 3000, 3000, 180);
  await status(bot, /Valid:/);
  const f = await confirm(bot);
  await sleep(4000);
  const afterFail = await balance(bot.username);
  const failMsgs = f.after.concat(bot.chatLog.slice(-6));
  check('failed build is rolled back and reported', failMsgs.some((m) => /area was restored/.test(m)), failMsgs.slice(-4));
  check('money refunded after a failed build', afterFail === 1000, { balance: afterFail });
  check('blueprint kept after a failed build', bot.inventory.items().some((i) => i.name === 'paper'));
}

/** Real crash mid-build: the JVM is halted during PASTING; after restart, recovery must roll back and refund. */
async function crashScenario(bot) {
  await say(bot, '/sf cancel');
  cmd(`eco set ${bot.username} 1000`);
  await sleep(800);
  await place(bot, 3000, 3000);
  await preview(bot, 'sf_test_crash', 3000, 3000, 190);
  await status(bot, /Valid:/);
  const exited = new Promise((resolve) => server.once('exit', resolve));
  bot.expectWindow = true;
  const win = new Promise((resolve) => bot.once('windowOpen', resolve));
  bot.activateItem();
  await sleep(150);
  bot.deactivateItem();
  const w = await Promise.race([win, sleep(6000).then(() => null)]);
  bot.expectWindow = false;
  if (w) {
    bot.clickWindow(11, 0, 0).catch(() => {});
  }
  const code = await Promise.race([exited, sleep(60000).then(() => 'timeout')]);
  check('server halted mid-build (simulated crash)', code === 137, { exitCode: code });
  try { bot.quit(); } catch (e) { /* already gone */ }
  startServer();
  await waitFor(/Done \(.*For help/, 600000);
  const rec = await Promise.race([waitFor(/Startup recovery [0-9a-f]{8}: (ROLLED_BACK|RECOVERY_REQUIRED)/, 120000),
    sleep(120000).then(() => 'none')]);
  check('startup recovery rolled the interrupted build back', /ROLLED_BACK/.test(rec), rec);
  await sleep(3000);
  const bal = await balance('SFBot');
  check('money refunded after the crash (player offline)', bal === 1000, { balance: bal });
}

(async () => {
  let code = 1;
  let bot;
  let rival;
  try {
    startServer();
    await waitFor(/Done \(.*For help/, 600000);
    for (const n of ['SFBot', 'SFRival']) {
      cmd(`whitelist add ${n}`);
    }
    await sleep(1500);
    bot = await join('SFBot');
    rival = await join('SFRival');
    cmd('op SFBot');
    cmd('op SFRival');
    await sleep(2500);
    await scenarios(bot, rival);
    try { rival.quit(); } catch (e) { /* ignore */ }
    rival = null;
    await crashScenario(bot);
    bot = null;
    code = results.length > 0 && results.every((r) => r.pass) ? 0 : 1;
  } catch (e) {
    console.log('ERROR ' + e.stack);
    check('scenario completed without errors', false, String(e));
  } finally {
    for (const b of [bot, rival]) {
      try { b && b.quit(); } catch (e) { /* ignore */ }
    }
    cmd('deop SFBot');
    cmd('deop SFRival');
    await sleep(1500);
    cmd('stop');
    await Promise.race([new Promise((r) => server.once('exit', r)), sleep(120000)]);
    server.kill();
    fs.writeFileSync(path.join(dir, 'bot-results.json'), JSON.stringify({ version: '26.3 via ' + VERSION, results }, null, 2));
    fs.writeFileSync(path.join(dir, 'bot-server.log'), log.join('\n'));
    console.log(`RESULT ${results.filter((r) => r.pass).length}/${results.length} passed`);
    process.exit(code);
  }
})();
