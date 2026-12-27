// 27: the software catalog of the portal, all components and one of them.
//   node portal.mjs <output directory>      (BACKSTAGE_URL, default http://backstage.localtest.me)
import { camera } from "./lib.mjs";

const url = process.env.BACKSTAGE_URL ?? "http://backstage.localtest.me";
const { page, shot, done } = await camera();
await page.goto(`${url}/catalog?filters%5Bkind%5D=component&filters%5Buser%5D=all`);
await page.getByRole("button", { name: /^enter$/i }).click({ timeout: 15_000 }).catch(() => {});   // guest sign-in
// The link of a component, not the cell of a table: the markup of the list changes between versions of Backstage
const component = page.locator('a[href*="/catalog/default/component/"]').first();
await component.waitFor({ timeout: 60_000 }).catch(async (error) => {
  await shot("portal-failed", "27-backstage: the catalog did not open, see what the browser saw", 1100);
  await done();
  throw error;
});
await shot("portal-catalog", "27-backstage: every service with its owner, Backstage", 1100);
await component.click();
await page.waitForURL("**/catalog/default/component/**");
await shot("portal-component", "27-backstage: one component, its links and neighbours, Backstage", 1100);
await done();
