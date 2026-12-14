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
      const info = await page.evaluate(async (xml) => {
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
      }, xml);
      await (await page.$('#score')).screenshot({ path: path.join(outDir, `${id}.png`) });
      console.log(id, JSON.stringify(info));
    } catch (e) {
      console.log('FAIL', id, String(e).slice(0, 300));
    }
    await context.close();
  }
  await browser.close();
})().catch((e) => { console.error(e); process.exit(1); });
