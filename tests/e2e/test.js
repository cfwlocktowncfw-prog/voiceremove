// End to end: real server, real player connection, real commands.
const { spawn } = require('child_process');
const mineflayer = require('mineflayer');

const server = spawn('java', ['-Xmx2G', '-jar', 'server.jar', 'nogui'], { cwd: 'build/e2e-server' });
let log = '';
const chat = [];
server.stdout.on('data', d => { log += d; process.stdout.write(d); });
server.stderr.on('data', d => process.stdout.write(d));
server.on('exit', c => { if (!finished) fail('server exited ' + c); });

let finished = false, passed = 0;
const sleep = ms => new Promise(r => setTimeout(r, ms));
const console_ = c => server.stdin.write(c + '\n');
function fail(why) { finished = true; console.log('E2E FAIL: ' + why); server.kill(); process.exit(1); }
async function until(test, what, ms = 60000) {
  for (const end = Date.now() + ms; Date.now() < end; await sleep(100)) if (test()) return;
  fail('timeout: ' + what);
}
let marker = 0;
async function holds(condition) {
  const id = ++marker;
  console_(`execute ${condition} run say YES${id}`);
  console_(`say END${id}`);
  await until(() => log.includes(`END${id}`), 'marker');
  return log.includes(`YES${id}\n`);
}
async function check(condition, expected, what) {
  if (await holds(condition) !== expected) fail(what);
  passed++; console.log('E2E ok: ' + what);
}
const is = (p, b) => `if block ${p} minecraft:${b}`;

(async () => {
  await until(() => log.includes('Done ('), 'server start', 300000);
  const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: 'tester', version: '1.21.11' });
  bot.on('error', e => fail('bot ' + e.message));
  bot.on('kicked', r => fail('kicked ' + JSON.stringify(r)));
  bot.on('messagestr', m => chat.push(m));
  await new Promise(r => bot.once('spawn', r));
  const heard = async (text, from) => until(() => chat.slice(from).some(m => m.includes(text)), 'message ' + text);
  async function run(command, expect) {
    const from = chat.length;
    bot.chat('/voiceremove ' + command);
    await heard(expect, from);
  }

  console_('op tester');
  console_('gamerule spawn_mobs false');
  console_('tp tester 8 -50 8');
  await sleep(3000);
  const near = '10 -50 10', chest = '12 -50 10', far = '40 -50 8', torch = '9 -50 12', wall = '10 -50 12';
  console_('forceload add 0 0 48 16');
  await sleep(2000);
  console_(`setblock ${near} minecraft:stone`);
  console_(`setblock ${far} minecraft:stone`);
  console_(`setblock ${chest} minecraft:chest{Items:[{Slot:0b,id:"minecraft:diamond",count:7}]}`);
  console_(`setblock ${torch} minecraft:torch`);
  console_(`setblock 11 -50 12 minecraft:dirt`);
  console_(`setblock ${wall} minecraft:wall_torch[facing=west]`);
  await check(is(near, 'stone'), true, 'setup');

  await run('request minecraft:stone 8', 'Detected');
  await check(is(near, 'stone'), true, 'nothing is removed before confirmation');
  await run('confirm', 'Done. Removed 1 blocks');
  await check(is(near, 'air'), true, 'stone in radius removed');
  await check(is(far, 'stone'), true, 'stone outside radius kept');
  await run('undo', 'Undo done. Restored 1');
  await check(is(near, 'stone'), true, 'undo restores stone');

  await run('request minecraft:chest 8', 'Detected');
  await run('confirm', 'Done. Removed 1 blocks');
  await check(is(chest, 'air'), true, 'chest removed');
  await check('if entity @e[type=item]', false, 'chest contents are not dropped');
  await run('undo', 'Undo done. Restored 1');
  await check(`if data block ${chest} Items[{id:"minecraft:diamond",count:7}]`, true, 'undo restores chest items');

  await run('request minecraft:torch 8', 'Detected');
  await run('confirm', 'Done. Removed 2 blocks');
  await run('undo', 'Undo done. Restored 2');
  await check(is(wall, 'wall_torch[facing=west]'), true, 'wall torch restored with its direction');

  await run('request minecraft:stone world', 'Detected');
  await run('confirm', 'Done. Removed 2 blocks');
  await check(is(near, 'air'), true, 'whole world: near');
  await check(is(far, 'air'), true, 'whole world: far');
  await run('undo', 'Undo done. Restored 2');
  await check(is(far, 'stone'), true, 'whole world undo');

  console_('deop tester');
  await sleep(2000);
  const from = chat.length;
  bot.chat('/voiceremove request minecraft:stone 8');
  await sleep(4000);
  if (chat.slice(from).some(m => m.includes('Detected'))) fail('non-operator was allowed');
  passed++; console.log('E2E ok: non-operator is refused');

  if (/\[VoiceRemove\] Stopped by an error|Job failed|Exception in server tick/.test(log)) fail('error in server log');
  finished = true;
  console.log(`E2E PASSED ${passed} checks`);
  bot.quit(); console_('stop');
  await sleep(10000);
  process.exit(0);
})().catch(e => fail(e.stack));
