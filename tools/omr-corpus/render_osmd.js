#!/usr/bin/env node
/**
 * T-0008 / P0 用 OSMD（OpenSheetMusicDisplay，VexFlow 排版）把 MusicXML 渲染成清晰印刷页。
 *
 * 为什么不用 `:ui:preview`：自研渲染器目前不画调号/拍号、符干符杠、临时记号、延音线
 * （见 docs/handoff/renderer.md §6.5），出来的页不能当「清晰印刷谱」评测识别准确率。
 * OSMD 是真实制谱引擎，画的是完整乐谱；它不画 TAB，所以这个语料只覆盖五线谱。
 *
 * 用法：
 *   node tools/omr-corpus/render_osmd.js \
 *     --sources tools/omr-corpus/sources.tsv \
 *     --repo . --out /tmp/osmd-render/printed
 *
 * 依赖（不进仓库）：
 *   npm install opensheetmusicdisplay@3.0.0 playwright-core
 * 环境变量：
 *   OSMD_BUNDLE   opensheetmusicdisplay.min.js 路径
 *                 （默认 node_modules/opensheetmusicdisplay/build/opensheetmusicdisplay.min.js）
 *   CHROME_EXECUTABLE  无头 Chromium 可执行文件路径
 *   PLAYWRIGHT_CORE    playwright-core 模块路径（默认直接 require('playwright-core')）
 */
const fs = require('fs');
const path = require('path');

function arg(name, fallback) {
  const i = process.argv.indexOf(`--${name}`);
  return i >= 0 && process.argv[i + 1] ? process.argv[i + 1] : fallback;
}
const repo = path.resolve(arg('repo', '.'));
const sourcesPath = path.resolve(arg('sources', path.join(__dirname, 'sources.tsv')));
const outDir = path.resolve(arg('out', '/tmp/osmd-render/printed'));
// OSMD 3.0.0 会把带 clef-octave-change 的谱号当成「把音高移八度」来排版：吉他 8vb 谱号下
// `<pitch>C4</pitch>` 会被画到 C5。MusicXML 的 `<pitch>` 是书写音高，这样整页会高一个八度、
// 超出吉他音域。这个开关在送进 OSMD 前把音符 octave 加上谱号的 octave-change 抵消它，
// 让页面显示回书写位置（8vb 谱号本身保留）。只用于渲染，不改源谱/真值。
const cancelOctaveClefDisplay = process.argv.includes('--cancel-octave-clef-display');
const bundle = process.env.OSMD_BUNDLE ||
  path.join(process.cwd(), 'node_modules/opensheetmusicdisplay/build/opensheetmusicdisplay.min.js');
const chrome = process.env.CHROME_EXECUTABLE;
if (!chrome) {
  console.error('需要设置 CHROME_EXECUTABLE 指向无头 Chromium');
  process.exit(2);
}
if (!fs.existsSync(bundle)) {
  console.error(`找不到 OSMD 打包文件：${bundle}（设置 OSMD_BUNDLE）`);
  process.exit(2);
}
let chromium;
try {
  ({ chromium } = require(process.env.PLAYWRIGHT_CORE || 'playwright-core'));
} catch (e) {
  console.error('需要 playwright-core：设置 PLAYWRIGHT_CORE 或 npm install playwright-core');
  process.exit(2);
}

(async () => {
  const rows = fs.readFileSync(sourcesPath, 'utf8').trim().split('\n').filter(Boolean).map((l) => l.split('\t'));
  fs.mkdirSync(outDir, { recursive: true });
  const browser = await chromium.launch({ executablePath: chrome, headless: true, args: ['--no-sandbox', '--disable-gpu'] });
  for (const [id, rel] of rows) {
    const context = await browser.newContext({ viewport: { width: 1240, height: 1754 }, deviceScaleFactor: 2 });
    const page = await context.newPage();
    try {
      const xml = fs.readFileSync(path.join(repo, rel), 'utf8');
      await page.setContent(
        '<!doctype html><html><head><meta charset="utf-8"><style>html,body{margin:0;padding:0;background:#fff;}#score{width:1160px;margin:20px auto;background:#fff;}</style></head><body><div id="score"></div></body></html>',
      );
      await page.addScriptTag({ path: bundle });
      const info = await page.evaluate(async ({ xml, cancelClef }) => {
        // 抵消 OSMD 对 octave clef 的排版位移（见脚本顶部说明）。按 part 顺序遍历，
        // 记录每个 staff 当前的 clef-octave-change；音符 octave 加上该值。
        if (cancelClef) {
          const doc = new DOMParser().parseFromString(xml, 'application/xml');
          for (const part of doc.querySelectorAll('part')) {
            const shift = {};
            const walker = doc.createTreeWalker(part, NodeFilter.SHOW_ELEMENT);
            let node;
            while ((node = walker.nextNode())) {
              if (node.tagName === 'clef') {
                const staff = node.getAttribute('number') || '1';
                const el = node.querySelector('clef-octave-change');
                shift[staff] = el ? parseInt(el.textContent, 10) || 0 : 0;
              } else if (node.tagName === 'note') {
                const pitch = node.querySelector('pitch');
                if (!pitch) continue;
                const staffEl = node.querySelector('staff');
                const staff = staffEl ? staffEl.textContent.trim() : '1';
                const delta = shift[staff] || 0;
                const octave = pitch.querySelector('octave');
                if (delta && octave) octave.textContent = String(parseInt(octave.textContent, 10) + delta);
              }
            }
          }
          xml = new XMLSerializer().serializeToString(doc);
        }
        const OSMD = window.opensheetmusicdisplay.OpenSheetMusicDisplay;
        const osmd = new OSMD('score', {
          backend: 'svg', drawTitle: true, drawComposer: true, autoResize: false,
          drawingParameters: 'compact', disableCursor: true,
        });
        await osmd.load(xml);
        osmd.render();
        const svg = document.querySelector('#score svg');
        const box = svg ? svg.getBoundingClientRect() : null;
        return { width: box ? Math.round(box.width) : 0, height: box ? Math.round(box.height) : 0 };
      }, { xml, cancelClef: cancelOctaveClefDisplay });
      await (await page.$('#score')).screenshot({ path: path.join(outDir, `${id}.png`) });
      console.log(id, JSON.stringify(info));
    } catch (e) {
      console.log('FAIL', id, String(e).slice(0, 300));
    }
    await context.close();
  }
  await browser.close();
})().catch((e) => { console.error(e); process.exit(1); });
