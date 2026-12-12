import { Routes } from '@angular/router';
import { SectionPage } from './section-page';

export const routes: Routes = [
  { path: 'inicio', title: 'Inicio', component: SectionPage },
  {
    path: 'entrenar',
    title: 'Entrenar',
    loadComponent: () => import('./training').then((m) => m.Training),
  },
  {
    path: 'historial',
    title: 'Historial',
    loadComponent: () => import('./history').then((m) => m.History),
  },
  {
    path: 'historial/:id',
    title: 'Entrenamiento',
    loadComponent: () => import('./history').then((m) => m.Detail),
  },
  {
    path: 'progreso',
    title: 'Progreso',
    component: SectionPage,
    data: { message: 'Las estadísticas todavía no están disponibles.' },
  },
  { path: '', pathMatch: 'full', redirectTo: 'inicio' },
  { path: '**', redirectTo: 'inicio' },
];
