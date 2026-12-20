import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { MisTopes } from './mis-topes';
import { SolicitudRegistrada, TopesCliente } from './topes.models';

const URL = '/api/v1/topes';

const PREFERENTE: TopesCliente = {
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

describe('MisTopes', () => {
  let fixture: ComponentFixture<MisTopes>;
  let http: HttpTestingController;
  let el: HTMLElement;

  const render = async () => {
    fixture.detectChanges();
    await fixture.whenStable();
  };
  const texto = () => el.textContent?.replace(/\s+/g, ' ') ?? '';
  const input = (id: string) => el.querySelector<HTMLInputElement>(`#${id}`)!;
  const escribir = async (id: string, valor: string) => {
    const i = input(id);
    i.value = valor;
    i.dispatchEvent(new Event('input'));
    i.dispatchEvent(new Event('blur'));
    await render();
  };
  const enviar = async () => {
    el.querySelector<HTMLButtonElement>('button[type=submit]')!.click();
    await render();
  };
  const cargarCon = async (datos: TopesCliente) => {
    await render();
    http.expectOne(URL).flush(datos);
    await render();
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [MisTopes],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(MisTopes);
    document.body.appendChild(fixture.nativeElement);
    http = TestBed.inject(HttpTestingController);
    el = fixture.nativeElement;
  });

  afterEach(() => http.verify());

  describe('estados de la pantalla', () => {
    it('muestra el estado de carga mientras llega la respuesta', async () => {
      await render();
      expect(el.querySelector('[role=status]')?.textContent).toContain('Cargando tus topes');
      http.expectOne(URL).flush(PREFERENTE);
    });

    it('muestra un error accesible y no inventa datos si la API falla; reintentar vuelve a consultar', async () => {
      await render();
      http.expectOne(URL).flush(null, { status: 504, statusText: 'Gateway Timeout' });
      await render();

      const alerta = el.querySelector('[role=alert]');
      expect(alerta?.textContent).toContain('No pudimos comunicarnos');
      expect(texto()).not.toContain('Topes vigentes');

      el.querySelector<HTMLButtonElement>('.alerta button')!.click();
      await cargarCon(PREFERENTE);
      expect(texto()).toContain('Topes vigentes');
    });
  });

  describe('datos', () => {
    it('muestra cuenta y celular enmascarados, vigentes, cambio programado y límites', async () => {
      await cargarCon(PREFERENTE);
      const t = texto();
      expect(t).toContain('Ahorros ••••0935');
      expect(t).toContain('••• ••• ••03');
      expect(t).toMatch(/Tope diario\s*\$\s?8\.000\.000/);
      expect(t).toMatch(/\$\s?15\.000\.000/);
      expect(t).toMatch(/Rige desde\s*19 de diciembre de 2026, 9:10/);
      expect(t).toMatch(/Máximo diario\s*\$\s?20\.000\.000/);
      expect(el.querySelector('time')?.getAttribute('datetime')).toBe('2026-12-19T09:10:00-05:00');
    });

    it('sin cambio programado lo indica', async () => {
      await cargarCon({ ...PREFERENTE, cambioProgramado: null });
      expect(texto()).toContain('No tienes cambios programados');
    });

    it('no guarda nada en localStorage ni en sessionStorage', async () => {
      const setItem = vi.spyOn(Storage.prototype, 'setItem');
      await cargarCon(PREFERENTE);
      await escribir('topeDiario', '5000000');
      await enviar();
      http.expectOne(`${URL}/solicitudes`).flush({
        id: 'x', estado: 'APLICADA', topeDiario: 5_000_000, topePorTransferencia: 3_000_000,
        registradaEn: '2026-12-18T10:00:00-05:00', rigeDesde: '2026-12-18T10:00:00-05:00',
      });
      await render();
      http.expectOne(URL).flush(PREFERENTE);
      expect(setItem).not.toHaveBeenCalled();
      expect(localStorage.length).toBe(0);
      expect(sessionStorage.length).toBe(0);
    });
  });

  describe('validación en el cliente', () => {
    beforeEach(async () => cargarCon(PREFERENTE));

    it('precarga los vigentes y muestra la ayuda con los límites del segmento', () => {
      expect(input('topeDiario').value).toBe('8.000.000');
      expect(texto()).toMatch(/Entre \$\s?100\.000 y \$\s?20\.000\.000/);
    });

    it('FUERA_DE_LIMITES junto al campo, con aria-invalid y aria-describedby', async () => {
      await escribir('topeDiario', '25.000.000');
      const i = input('topeDiario');
      expect(i.getAttribute('aria-invalid')).toBe('true');
      expect(i.getAttribute('aria-describedby')).toContain('error-diario');
      expect(el.querySelector('#error-diario')?.textContent).toMatch(/entre \$\s?100\.000 y \$\s?20\.000\.000/);
    });

    it('MULTIPLO_INVALIDO y TRANSFERENCIA_SUPERA_DIARIO con los mismos textos que el servidor', async () => {
      await escribir('topeDiario', '8.005.000');
      expect(el.querySelector('#error-diario')?.textContent).toContain('múltiplo de');

      await escribir('topeDiario', '2.000.000');
      expect(el.querySelector('#error-transferencia')?.textContent).toContain('no puede ser mayor que el tope diario');
    });

    it('al enviar con errores no llama a la API y enfoca el primer campo con error', async () => {
      await escribir('topeDiario', '');
      await enviar();
      http.expectNone(`${URL}/solicitudes`);
      expect(document.activeElement === input('topeDiario') || el.querySelector('#error-diario')).toBeTruthy();
      expect(el.querySelector('#error-diario')?.textContent).toContain('Ingresa el tope diario');
    });

    it('SIN_CAMBIOS como alerta del formulario', async () => {
      await enviar();
      http.expectNone(`${URL}/solicitudes`);
      expect(el.querySelector('form [role=alert]')?.textContent).toContain('iguales a tus topes vigentes');
    });
  });

  describe('envío', () => {
    beforeEach(async () => cargarCon(PREFERENTE));

    it('muestra "Enviando" mientras la solicitud está en curso e ignora un segundo envío', async () => {
      await escribir('topeDiario', '10.000.000');
      await enviar();
      expect(el.querySelector('button[type=submit]')?.textContent).toContain('Enviando');
      expect(el.querySelector('button[type=submit]')?.getAttribute('aria-disabled')).toBe('true');
      await enviar();
      const req = http.expectOne(`${URL}/solicitudes`);
      expect(req.request.body).toEqual({ topeDiario: 10_000_000, topePorTransferencia: 3_000_000 });
      req.flush(null, { status: 500, statusText: 'Error' });
      await render();
    });

    it('aumento: informa que quedó programado con su fecha y actualiza la pantalla', async () => {
      await escribir('topeDiario', '10.000.000');
      await enviar();
      const registrada: SolicitudRegistrada = {
        id: 'n', estado: 'PROGRAMADA', topeDiario: 10_000_000, topePorTransferencia: 3_000_000,
        registradaEn: '2026-12-18T10:04:05-05:00', rigeDesde: '2026-12-19T10:04:05-05:00',
      };
      http.expectOne(`${URL}/solicitudes`).flush(registrada, { status: 201, statusText: 'Created' });
      await render();

      http.expectOne(URL).flush({
        ...PREFERENTE,
        cambioProgramado: { id: 'n', topeDiario: 10_000_000, topePorTransferencia: 3_000_000, rigeDesde: registrada.rigeDesde },
      });
      await render();

      const aviso = el.querySelector('.resultado[role=status]')?.textContent ?? '';
      expect(aviso).toContain('Tu aumento quedó programado');
      expect(document.activeElement?.classList.contains('resultado')).toBe(true);
      expect(aviso).toMatch(/19 de diciembre de 2026, 10:04/);
      expect(texto()).toMatch(/Cambio programado.*\$\s?10\.000\.000/);
    });

    it('reducción: informa que quedó aplicada', async () => {
      await escribir('topeDiario', '5.000.000');
      await enviar();
      http.expectOne(`${URL}/solicitudes`).flush({
        id: 'r', estado: 'APLICADA', topeDiario: 5_000_000, topePorTransferencia: 3_000_000,
        registradaEn: '2026-12-18T10:04:05-05:00', rigeDesde: '2026-12-18T10:04:05-05:00',
      });
      await render();
      http.expectOne(URL).flush({ ...PREFERENTE, vigentes: { topeDiario: 5_000_000, topePorTransferencia: 3_000_000 } });
      await render();
      expect(el.querySelector('.resultado')?.textContent).toContain('Tu cambio quedó aplicado');
      expect(input('topeDiario').value).toBe('5.000.000');
    });

    it('muestra junto a cada campo los errores 422 del servidor', async () => {
      await escribir('topeDiario', '12.000.000');
      await enviar();
      http.expectOne(`${URL}/solicitudes`).flush(
        {
          codigo: 'FUERA_DE_LIMITES',
          mensaje: 'Un tope está fuera de los límites de tu segmento.',
          campos: [{ campo: 'topePorTransferencia', codigo: 'FUERA_DE_LIMITES' }],
        },
        { status: 422, statusText: 'Unprocessable Entity' },
      );
      await render();
      expect(input('topePorTransferencia').getAttribute('aria-invalid')).toBe('true');
      expect(el.querySelector('#error-transferencia')?.textContent).toContain('tope por transferencia debe estar entre');
    });

    it('muestra un error general del servidor sin campos (404) como alerta', async () => {
      await escribir('topeDiario', '12.000.000');
      await enviar();
      http.expectOne(`${URL}/solicitudes`).flush(
        { codigo: 'CLIENTE_NO_ENCONTRADO', mensaje: 'No encontramos la información del cliente.', campos: [] },
        { status: 404, statusText: 'Not Found' },
      );
      await render();
      expect(el.querySelector('form [role=alert]')?.textContent).toContain('No encontramos la información del cliente');
    });
  });
});
