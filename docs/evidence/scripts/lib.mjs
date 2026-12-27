// The camera: Chrome, and a footer under every picture with the commit, the run and the time, so that the picture can be
// found again and repeated. Shared by the scripts beside it; each of them takes the pictures of one subproject.
import { mkdirSync, writeFileSync } from "node:fs";
import { chromium } from "playwright-core";

export async function camera(out = process.argv[2] ?? "evidence") {
  const env = process.env;
  const commit = (env.EVIDENCE_COMMIT ?? env.GITHUB_SHA ?? "local").slice(0, 8);
  const run = env.GITHUB_RUN_ID
    ? `${env.GITHUB_SERVER_URL}/${env.GITHUB_REPOSITORY}/actions/runs/${env.GITHUB_RUN_ID}` : "local run";
  mkdirSync(out, { recursive: true });
  const browser = await chromium.launch({
    channel: env.CHROME ? undefined : "chrome",
    executablePath: env.CHROME,
    // The hosts of the platform without DNS or a hosts file
    args: ["--host-resolver-rules=MAP *.localtest.me 127.0.0.1"],
  });
  const context = await browser.newContext({ viewport: { width: 1600, height: 1000 }, deviceScaleFactor: 1.5 });
  const page = await context.newPage();
  const list = [];

  async function shot(name, title, height = 1000) {
    await page.setViewportSize({ width: 1600, height });
    await page.waitForLoadState("networkidle", { timeout: 15_000 }).catch(() => {});
    await page.waitForTimeout(4000);        // charts draw after the last answer
    await page.mouse.move(800, 2);          // no tooltip in the picture
    const taken = new Date().toISOString().replace("T", " ").slice(0, 16) + " UTC";
    const picture = (await page.screenshot()).toString("base64");
    const frame = await context.newPage();
    await frame.setViewportSize({ width: 1600, height: height + 44 });
    await frame.setContent(`<body style="margin:0;background:#2b3a4a"><img style="display:block;width:100%"
      src="data:image/png;base64,${picture}"><p style="margin:0;padding:12px 20px;color:#fff;font:15px sans-serif">
      <b style="color:#f6b23c">Hephaestus</b> &nbsp; ${title} &nbsp;|&nbsp; ${commit} &nbsp;|&nbsp; ${taken}
      &nbsp;|&nbsp; ${run}</p>`);
    await frame.waitForTimeout(300);
    await frame.screenshot({ path: `${out}/${name}.png` });
    await frame.close();
    list.push({ file: `${name}.png`, title, commit, taken, run });
    console.log(`ok    ${name}.png`);
  }

  /** Logs in to Grafana; returns a function that reads its API as JSON. */
  async function grafana(url) {
    await page.goto(`${url}/login`);
    const call = (path, body) => page.evaluate(async ([p, b]) => {
      const answer = await fetch(p, b && { method: "POST", body: JSON.stringify(b), headers: { "Content-Type": "application/json" } });
      if (!answer.ok) throw new Error(`${p}: ${answer.status}`);
      return answer.json();
    }, [path, body]);
    await call("/login", { user: "admin", password: "admin" });
    return call;
  }

  async function done() {
    writeFileSync(`${out}/evidence.json`, JSON.stringify(list, null, 2) + "\n");
    await browser.close();
  }
  return { page, shot, grafana, done };
}
