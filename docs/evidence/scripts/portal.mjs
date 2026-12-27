// 27: the software catalog of the portal, all components and one of them.
//   node portal.mjs <output directory>      (BACKSTAGE_URL, default http://backstage.localtest.me)
import { camera } from "./lib.mjs";

const url = process.env.BACKSTAGE_URL ?? "http://backstage.localtest.me";
const { page, shot, done } = await camera();
await page.goto(`${url}/catalog?filters%5Bkind%5D=component&filters%5Buser%5D=all`);
await page.getByRole("button", { name: /^enter$/i }).click({ timeout: 15_000 }).catch(() => {});   // guest sign-in
await page.locator("table tbody tr a").first().waitFor({ timeout: 60_000 });
await shot("portal-catalog", "27-backstage: every service with its owner, Backstage", 1100);
await page.locator("table tbody tr a").first().click();
await page.waitForURL("**/catalog/**");
await shot("portal-component", "27-backstage: one component, its links and neighbours, Backstage", 1100);
await done();
