// The platform in Argo CD: every Application with its state.
//   ARGOCD_PASSWORD=... node argocd.mjs <output directory>     (ARGOCD_URL, default http://argocd.localtest.me)
import { camera } from "./lib.mjs";

const url = process.env.ARGOCD_URL ?? "http://argocd.localtest.me";
const { page, shot, done } = await camera();
await page.goto(`${url}/login`);
await page.locator('input[name="username"]').fill("admin");
await page.locator('input[name="password"]').fill(process.env.ARGOCD_PASSWORD);
await page.getByRole("button", { name: /sign in/i }).click();
await page.waitForURL("**/applications**");
await page.goto(`${url}/applications?view=tiles`);
await page.locator(".applications-tiles, .applications-list").first().waitFor({ timeout: 60_000 });
// Ten per page: one picture for each page
const total = await page.evaluate(async () => (await (await fetch("/api/v1/applications?fields=items.metadata.name")).json()).items.length);
for (let number = 1; number <= Math.ceil(total / 10); number++) {
  if (number > 1) await page.getByText("Next", { exact: true }).first().click();
  await page.waitForTimeout(1000);
  const height = await page.locator(".applications-tiles").evaluate((tiles) => Math.ceil(tiles.getBoundingClientRect().bottom) + 60);
  await shot(`argocd-applications-${number}`, `Argo CD: ${total} Applications of the platform, everything from Git`,
    Math.min(Math.max(height, 900), 1800));
}
await done();
