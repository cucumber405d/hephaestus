// 07: the login of the shop at Keycloak and what the gateway knows about the user after it.
//   node login.mjs <output directory>       (after 07-security/scripts/stack-up.sh; the user is the test user of the realm)
import { readFileSync } from "node:fs";
import { camera } from "./lib.mjs";

const realm = JSON.parse(readFileSync(new URL("../../../07-security/keycloak/hephaestus-realm.json", import.meta.url)));
const alice = realm.users.find((user) => user.username === "alice");
const { page, shot, done } = await camera();
await page.goto("http://localhost:8080/oauth2/authorization/keycloak");
await page.locator("#username").fill(alice.username);
await shot("login-keycloak", "07-security: the shop sends the browser to Keycloak (Authorization Code with PKCE)", 800);
await page.locator("#password").fill(alice.credentials[0].value);
await page.locator("#password").press("Enter");
await page.waitForURL("http://localhost:8080/**");
await done();
