// Ha az API_BASE_URL környezeti változó be van állítva (pl. Railway-en),
// azt írja be a production environment fájlba. Egyébként nem módosít semmit.
import { writeFileSync } from 'node:fs';

const url = process.env.API_BASE_URL;
if (url) {
  const file = new URL('../src/environments/environment.production.ts', import.meta.url);
  writeFileSync(file, `export const environment = {\n  production: true,\n  apiBaseUrl: ${JSON.stringify(url)},\n};\n`);
  console.log(`apiBaseUrl set to ${url}`);
}
