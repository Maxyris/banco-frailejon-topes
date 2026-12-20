import { Component } from '@angular/core';

import { MisTopes } from './topes/mis-topes';

@Component({
  selector: 'app-root',
  imports: [MisTopes],
  template: `
    <a class="saltar" href="#contenido">Saltar al contenido</a>
    <header class="encabezado">
      <p class="marca">Banco Frailejón</p>
    </header>
    <main id="contenido" tabindex="-1">
      <app-mis-topes />
    </main>
  `,
})
export class App {}
