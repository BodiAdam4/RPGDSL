import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    pathMatch: 'full',
    loadComponent: () =>
      import('./home/home-page.component').then(m => m.HomePageComponent)
  },
  {
    path: 'editor',
    loadComponent: () =>
      import('./editor/editor-page.component').then(m => m.EditorPageComponent)
  },
  {
    path: 'play/:sessionId',
    loadComponent: () =>
      import('./play/play-page.component').then(m => m.PlayPageComponent)
  },
  {
    path: 'play',
    loadComponent: () =>
      import('./play/session-entry.component').then(m => m.SessionEntryComponent)
  },
  { path: '**', redirectTo: '' }
];