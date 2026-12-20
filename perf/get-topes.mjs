// Medición de rendimiento de GET /api/v1/topes: 50 conexiones concurrentes.
// Requisito: p95 <= 150 ms. autocannon no reporta p95; se usa p97,5 como cota
// conservadora (si p97,5 <= 150 ms, p95 también lo es).
//
// Uso: node perf/get-topes.mjs [url] [segundos]
//   (con la API corriendo en http://localhost:8080)
import autocannon from 'autocannon';
import { mkdirSync, writeFileSync } from 'node:fs';

const url = process.argv[2] ?? 'http://localhost:8080/api/v1/topes';
const duracion = Number(process.argv[3] ?? 20);
const UMBRAL_MS = 150;

// Rota entre los clientes de prueba para no medir siempre la misma fila.
const clientes = ['c-7f3a91', 'c-2b8e40', 'c-5e0a17', 'c-91d6c2', 'c-3d4f88'];
let i = 0;

const resultado = await autocannon({
  url,
  connections: 50,
  duration: duracion,
  requests: [
    {
      method: 'GET',
      setupRequest: (req) => ({ ...req, headers: { 'X-Cliente-Id': clientes[i++ % clientes.length] } }),
    },
  ],
});

const l = resultado.latency;
const resumen = {
  fecha: new Date().toISOString(),
  conexiones: 50,
  duracionSegundos: duracion,
  peticiones: resultado.requests.total,
  peticionesPorSegundo: resultado.requests.average,
  no2xx: resultado.non2xx,
  errores: resultado.errors,
  latenciaMs: { p50: l.p50, p90: l.p90, p97_5: l.p97_5, p99: l.p99, max: l.max },
  umbralP95Ms: UMBRAL_MS,
};

mkdirSync(new URL('./results/', import.meta.url), { recursive: true });
writeFileSync(new URL('./results/get-topes.json', import.meta.url), JSON.stringify(resumen, null, 2));
console.table(resumen.latenciaMs);
console.log(`Peticiones: ${resumen.peticiones} (${resumen.peticionesPorSegundo} req/s), no 2xx: ${resumen.no2xx}, errores: ${resumen.errores}`);

const ok = l.p97_5 <= UMBRAL_MS && resumen.no2xx === 0 && resumen.errores === 0;
console.log(ok ? `OK: p97,5 = ${l.p97_5} ms <= ${UMBRAL_MS} ms` : `FALLA: p97,5 = ${l.p97_5} ms o hubo errores`);
process.exit(ok ? 0 : 1);
