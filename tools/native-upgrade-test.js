// The update from the old Android app (Capacitor) to the native one, on an
// emulator, the way it happens on a player's phone:
// 1. the old app runs and saves a character and gold (IndexedDB),
// 2. the native app is installed over it (same package, same debug key),
// 3. it should offer "Import your save from the old app?", and Import should
//    bring the character and the gold over,
// 4. then every main-menu button opens without the app dying.
// Usage: node tools/native-upgrade-test.js <old.apk> <native.apk>
const { _android } = require('playwright');
const fs = require('fs');
const PKG = 'com.dungeon.descent';
const NAME = 'Upgrade Tester';
const GOLD = 4321;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const [oldApk, nativeApk] = process.argv.slice(2);
let failures = 0;
const check = (ok, what) => { console.log(`${ok ? 'PASS' : 'FAIL'} ${what}`); if (!ok) failures++; };

(async () => {
  const [device] = await _android.devices();
  if (!device) throw new Error('No emulator');
  const sh = async (cmd) => String(await device.shell(cmd));
  const alive = async () => (await sh(`pidof ${PKG}`)).trim().length > 0;
  const shot = async (name) => { try { fs.writeFileSync(`shots/${name}.png`, await device.screenshot()); } catch (e) {} };
  fs.mkdirSync('shots', { recursive: true });

  // ── 1. The old app makes a save ──
  console.log('Installing the old app');
  await device.installApk(fs.readFileSync(oldApk));
  await sh(`am start -n ${PKG}/.MainActivity`);
  await sleep(15000);
  const webview = await device.webView({ pkg: PKG }, { timeout: 90000 });
  const page = await webview.page();
  await sleep(8000);
  const saved = await page.evaluate(async ({ NAME, GOLD }) => {
    document.querySelectorAll('.overlay.active button, .ov.active button, [role=dialog] button').forEach((b) => {
      const t = (b.textContent || '') + ' ' + (b.getAttribute('aria-label') || '');
      if (b.offsetParent && /close|continue|ok|not now|got it|skip|✕/i.test(t) && !/quit|exit|delete|sign out/i.test(t)) try { b.click(); } catch (e) {}
    });
    CHARS.push({ name: NAME, cls: 'Warrior', race: 'Human', prof: 'Mercenary', difficulty: 'Wanderer', dungeon: 'Crypt of Malachar', createdAt: Date.now() });
    saveChars();
    setGlobalGold(GOLD);
    await new Promise((r) => setTimeout(r, 5000));
    // Read it back from IndexedDB, where the old app really keeps it.
    return await new Promise((resolve) => {
      const req = indexedDB.open('dd_game_db');
      req.onsuccess = () => {
        const tx = req.result.transaction('kv', 'readonly').objectStore('kv');
        const a = tx.get('dd_chars'), b = tx.get('dd_global_gold');
        tx.transaction.oncomplete = () => resolve({ chars: String(a.result || ''), gold: String(b.result || '') });
      };
      req.onerror = () => resolve({ chars: '', gold: '' });
    });
  }, { NAME, GOLD });
  check(saved.chars.includes(NAME), `old app saved the character (${saved.chars.length} characters of save data)`);
  check(saved.gold === String(GOLD), `old app saved ${GOLD} gold (found "${saved.gold}")`);
  await shot('1-old-app');
  await sh(`am force-stop ${PKG}`);

  // From here on, plain adb: the native app has no web view, and Playwright's
  // own UI driver would block "uiautomator dump".
  await device.close();
  const { execSync } = require('child_process');
  const adb = (cmd) => { try { return execSync(`adb shell ${JSON.stringify(cmd)}`, { encoding: 'utf8', timeout: 60000 }); } catch (e) { return String(e.stdout || ''); } };
  const png = (name) => { try { fs.writeFileSync(`shots/${name}.png`, execSync('adb exec-out screencap -p', { timeout: 30000 })); } catch (e) {} };
  const up = () => adb(`pidof ${PKG}`).trim().length > 0;
  let dumps = 0;
  const screen = () => {
    adb('uiautomator dump /sdcard/ui.xml');
    const xml = adb('cat /sdcard/ui.xml');
    fs.writeFileSync(`shots/ui-${++dumps}.xml`, xml);
    const nodes = [...xml.matchAll(/<node ([^>]*?)\/?>/g)].map((m) => {
      const a = (k) => ((m[1].match(new RegExp(` ${k}="([^"]*)"`)) || [])[1] || '');
      const b = a('bounds').match(/\d+/g) || [0, 0, 0, 0];
      return { text: a('text'), desc: a('content-desc'), click: a('clickable') === 'true', x1: +b[0], y1: +b[1], x2: +b[2], y2: +b[3] };
    });
    const all = nodes.map((n) => n.text || n.desc).filter(Boolean);
    const buttons = nodes.filter((n) => n.click).map((n) => {
      const inside = nodes.find((c) => (c.text || c.desc) && c.x1 >= n.x1 && c.x2 <= n.x2 && c.y1 >= n.y1 && c.y2 <= n.y2);
      return { label: n.text || n.desc || (inside ? inside.text || inside.desc : ''), x: (n.x1 + n.x2) >> 1, y: (n.y1 + n.y2) >> 1 };
    }).filter((b) => b.label);
    return { all, buttons, has: (t) => all.some((x) => x.includes(t)) };
  };
  const waitFor = async (t, ms) => { for (let s = 0; s < ms; s += 2000) { const sc = screen(); if (sc.has(t)) return sc; await sleep(2000); } return null; };

  // ── 2. The native app is installed over it ──
  console.log('Installing the native app over it');
  console.log(execSync(`adb install -r ${nativeApk}`, { encoding: 'utf8' }).trim());
  check(adb(`dumpsys package ${PKG}`).includes('versionName=12.5'), 'the native app replaced the old one');
  adb(`am start -n ${PKG}/.MainActivity`);
  await sleep(15000);
  png('2-native-first-launch');

  // ── 3. The import question, and Import ──
  const q = await waitFor('Import your save from the old app', 40000);
  check(!!q, 'the native app asks "Import your save from the old app?"');
  if (!q) console.log('Screen says:', screen().all.join(' | '));
  if (q) {
    const said = q.all.find((t) => t.includes('Found on this phone')) || '';
    console.log('Dialog says:', said);
    check(said.includes(NAME), 'the question names the character from the old app');
    check(said.includes(String(GOLD)), `the question counts ${GOLD} gold`);
    const imp = q.buttons.find((b) => b.label === 'Import');
    check(!!imp, 'there is an Import button');
    if (imp) adb(`input tap ${imp.x} ${imp.y}`);
    await sleep(5000);
    png('3-after-import');
    const after = screen();
    console.log('Menu says:', after.all.join(' | '));
    check(!after.has('Import your save from the old app'), 'the question went away');
    check(after.has(NAME) || !!(await waitFor(NAME, 10000)), 'the character is in the native app');
    check(after.has(String(GOLD)) || after.has(GOLD.toLocaleString('en-US')), `the menu shows ${GOLD} gold`);
  }
  // Opening again must not ask again.
  adb(`am force-stop ${PKG}`); adb(`am start -n ${PKG}/.MainActivity`); await sleep(12000);
  check(!screen().has('Import your save from the old app'), 'it does not ask again on the next launch');

  // ── 4. Every main-menu button opens, and Back returns ──
  const size = (adb('wm size').match(/(\d+)x(\d+)/) || [0, 1080, 2400]).slice(1).map(Number);
  const skip = /delete|reset|sign out|log out|quit|privacy|terms|discord|youtube|rate|import|buy|purchase|restore purchases|\$|R\$/i;
  const seen = new Set();
  let shots = 0;
  for (let pass = 0; pass < 6; pass++) {
    const todo = screen().buttons.filter((b) => !seen.has(b.label) && !skip.test(b.label));
    if (!todo.length) { adb(`input swipe ${size[0] >> 1} ${size[1] * 0.75 | 0} ${size[0] >> 1} ${size[1] * 0.3 | 0} 400`); await sleep(1500); continue; }
    for (const b of todo) {
      seen.add(b.label);
      // Positions move after a scroll; find the button again on the current screen.
      const now = screen().buttons.find((x) => x.label === b.label);
      if (!now) continue;
      adb(`input tap ${now.x} ${now.y}`);
      await sleep(2500);
      const ok = up();
      console.log(`${ok ? 'OK  ' : 'DEAD'} ${b.label}`);
      if (shots < 25) png(`4-${String(++shots).padStart(2, '0')}`);
      if (!ok) { failures++; adb(`am start -n ${PKG}/.MainActivity`); await sleep(10000); continue; }
      adb('input keyevent 4');
      await sleep(1500);
      if (!adb('dumpsys activity activities').match(new RegExp(`(topResumedActivity|mResumedActivity)[^\\n]*${PKG}`))) { adb(`am start -n ${PKG}/.MainActivity`); await sleep(6000); }
    }
  }
  console.log(`Opened ${seen.size} menu items.`);
  png('5-end');
  console.log(failures ? `${failures} FAILED` : 'ALL PASSED');
  process.exit(failures ? 1 : 0);
})().catch((e) => { console.log('ERROR', e.message); process.exit(1); });
