// Ejecuta las pruebas de Playwright en Firefox dentro de la imagen oficial (Linux).
// Útil en Windows con Smart App Control, que bloquea el firefox.exe sin firma de Playwright.
// Uso: npm run e2e:firefox   (requiere Docker en ejecución)
import { spawnSync } from 'node:child_process';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const { version } = require('@playwright/test/package.json');
const imagen = `mcr.microsoft.com/playwright:v${version}-noble`;
const dir = process.cwd();

const args = [
  'run', '--rm', '--ipc=host',
  '-v', `${dir}:/app`,
  // node_modules y la caché de Angular propios del contenedor: los de Windows no sirven en Linux.
  '-v', '/app/node_modules',
  '-v', '/app/.angular',
  '-w', '/app',
  imagen,
  'bash', '-c', 'npx -y npm@11 ci --no-audit --no-fund && npx playwright test --project=firefox',
];

console.log(`docker ${args.join(' ')}`);
const r = spawnSync('docker', args, { stdio: 'inherit' });
process.exit(r.status ?? 1);
