import { defineConfig, devices } from '@playwright/test';

/**
 * Pruebas en navegador real: accesibilidad automática (axe, WCAG 2.2 AA) en Chrome, Edge y
 * Firefox, y comportamiento a 360 px. La API se simula con page.route para que el resultado
 * no dependa del estado de la base de datos; la integración real se verifica con la API
 * corriendo (ver README).
 */
const PUERTO = 4300;

export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  retries: 0,
  reporter: [['list']],
  use: {
    baseURL: `http://localhost:${PUERTO}`,
    locale: 'es-CO',
    timezoneId: 'America/Bogota',
  },
  projects: [
    { name: 'chrome', use: { ...devices['Desktop Chrome'] } },
    { name: 'edge', use: { ...devices['Desktop Edge'], channel: 'msedge' } },
    { name: 'firefox', use: { ...devices['Desktop Firefox'] } },
  ],
  webServer: {
    command: `npx ng serve --port ${PUERTO}`,
    url: `http://localhost:${PUERTO}`,
    reuseExistingServer: true,
    timeout: 120_000,
  },
});
