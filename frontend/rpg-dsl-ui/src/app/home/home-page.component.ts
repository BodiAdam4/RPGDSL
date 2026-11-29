import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-home-page',
  standalone: true,
  imports: [RouterLink],
  template: `
  <section class="home">
    <h1>Kalandok</h1>
    <p>Szerkessz egy világot, vagy folytasd a korábban elkezdett játékot.</p>

    <div class="actions">
      <a class="primary" routerLink="/editor">Világ szerkesztése</a>
      <a class="secondary" routerLink="/play">Játék folytatása</a>
    </div>
  </section>
`,
styleUrl: './home-page.component.scss',
})
export class HomePageComponent {}