import AxeBuilder from '@axe-core/playwright';
import { Page, expect, test } from '@playwright/test';

const WCAG_22_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];

const TOPES = {
  segmento: 'PREFERENTE',
  cuenta: 'Ahorros ••••0935',
  celularNotificaciones: '••• ••• ••03',
  vigentes: { topeDiario: 8_000_000, topePorTransferencia: 3_000_000 },
  cambioProgramado: {
    id: '5b1e7c2a',
    topeDiario: 15_000_000,
    topePorTransferencia: 5_000_000,
    rigeDesde: '2026-12-19T09:10:00-05:00',
  },
  limites: { minimo: 100_000, maximoDiario: 20_000_000, maximoPorTransferencia: 10_000_000, multiplo: 10_000 },
};

async function simularApi(page: Page, opciones: { get?: number; post?: { status: number; body: unknown } } = {}) {
  await page.route('**/api/v1/topes', (route) =>
    opciones.get && opciones.get >= 400
      ? route.fulfill({ status: opciones.get, body: '' })
      : route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(TOPES) }),
  );
  if (opciones.post) {
    const { status, body } = opciones.post;
    await page.route('**/api/v1/topes/solicitudes', (route) =>
      route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) }),
    );
  }
}

async function sinViolaciones(page: Page) {
  const { violations } = await new AxeBuilder({ page }).withTags(WCAG_22_AA).analyze();
  expect(violations.map((v) => `${v.id}: ${v.nodes.length} nodo(s)`)).toEqual([]);
}

test.describe('Mis topes: accesibilidad WCAG 2.2 AA (axe)', () => {
  test('pantalla cargada', async ({ page }) => {
    await simularApi(page);
    await page.goto('/');
    await expect(page.getByRole('heading', { name: 'Topes vigentes' })).toBeVisible();
    await sinViolaciones(page);
  });

  test('formulario con errores de validación visibles', async ({ page }) => {
    await simularApi(page);
    await page.goto('/');
    await page.getByLabel('Nuevo tope diario (pesos)').fill('');
    await page.getByLabel('Nuevo tope por transferencia (pesos)').fill('abc');
    await page.getByRole('button', { name: 'Solicitar cambio' }).click();
    await expect(page.getByLabel('Nuevo tope diario (pesos)')).toHaveAttribute('aria-invalid', 'true');
    // activeElement y no toBeFocused: Firefox headless marca la ventana como inactiva en paralelo.
    await expect.poll(() => page.evaluate(() => document.activeElement?.id)).toBe('topeDiario');
    await sinViolaciones(page);
  });

  test('estado de error de la API', async ({ page }) => {
    await simularApi(page, { get: 504 });
    await page.goto('/');
    await expect(page.getByRole('alert')).toContainText('No pudimos comunicarnos');
    await sinViolaciones(page);
  });

  test('resultado de una solicitud programada', async ({ page }) => {
    await simularApi(page, {
      post: {
        status: 201,
        body: {
          id: 'n', estado: 'PROGRAMADA', topeDiario: 10_000_000, topePorTransferencia: 3_000_000,
          registradaEn: '2026-12-18T10:04:05-05:00', rigeDesde: '2026-12-19T10:04:05-05:00',
        },
      },
    });
    await page.goto('/');
    await page.getByLabel('Nuevo tope diario (pesos)').fill('10.000.000');
    await page.getByRole('button', { name: 'Solicitar cambio' }).click();
    await expect(page.getByText('Tu aumento quedó programado')).toBeVisible();
    await expect(page.locator('.resultado')).toContainText(/19 de diciembre de 2026.*10:04/);
    await sinViolaciones(page);
  });
});

test.describe('Mis topes: comportamiento', () => {
  test('a 360 px no hay desplazamiento horizontal y sigue siendo accesible', async ({ page }) => {
    await page.setViewportSize({ width: 360, height: 740 });
    await simularApi(page);
    await page.goto('/');
    await expect(page.getByRole('heading', { name: 'Cambiar topes' })).toBeVisible();
    const anchoDocumento = await page.evaluate(() => document.documentElement.scrollWidth);
    expect(anchoDocumento).toBeLessThanOrEqual(360);
    await sinViolaciones(page);
  });

  test('se opera solo con teclado y los errores del servidor aparecen junto al campo', async ({ page }) => {
    await simularApi(page, {
      post: {
        status: 422,
        body: {
          codigo: 'FUERA_DE_LIMITES',
          mensaje: 'Un tope está fuera de los límites de tu segmento.',
          campos: [{ campo: 'topePorTransferencia', codigo: 'FUERA_DE_LIMITES' }],
        },
      },
    });
    await page.goto('/');
    await page.getByLabel('Nuevo tope diario (pesos)').focus();
    await page.keyboard.press('Control+A');
    await page.keyboard.type('12000000');
    await page.keyboard.press('Enter');
    const transferencia = page.getByLabel('Nuevo tope por transferencia (pesos)');
    await expect(transferencia).toHaveAttribute('aria-invalid', 'true');
    await expect.poll(() => page.evaluate(() => document.activeElement?.id)).toBe('topePorTransferencia');
    await expect(page.locator('#error-transferencia')).toContainText('debe estar entre');
  });

  test('no guarda datos del cliente en el almacenamiento del navegador', async ({ page }) => {
    await simularApi(page);
    await page.goto('/');
    await expect(page.getByText('Ahorros ••••0935')).toBeVisible();
    const almacenado = await page.evaluate(() => ({ local: localStorage.length, session: sessionStorage.length }));
    expect(almacenado).toEqual({ local: 0, session: 0 });
  });
});
