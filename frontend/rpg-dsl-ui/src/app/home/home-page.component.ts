import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-home-page',
  standalone: true,
  imports: [RouterLink],
  template: `
    <h1>RPG DSL</h1>
    <p><a routerLink="/editor">Világ szerkesztése</a></p>
    <p><a routerLink="/play">Játék folytatása</a></p>
  `
})
export class HomePageComponent {}