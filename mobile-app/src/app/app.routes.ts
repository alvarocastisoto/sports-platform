import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: 'ajustes',
    title: 'Perfil deportivo',
    loadComponent: () => import('./settings').then((m) => m.Settings),
  },
  {
    path: 'inicio',
    title: 'Inicio',
    loadComponent: () => import('./section-page').then((m) => m.Home),
  },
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
    path: 'entrenar/carrera',
    title: 'Registrar carrera',
    loadComponent: () => import('./run-page').then((m) => m.RunPage),
  },
  {
    path: 'historial/carrera',
    title: 'Historial de carreras',
    loadComponent: () => import('./run-history').then((m) => m.RunHistory),
  },
  {
    path: 'historial/carrera/:id',
    title: 'Carrera',
    loadComponent: () => import('./run-page').then((m) => m.RunPage),
  },
  {
    path: 'historial/:id',
    title: 'Entrenamiento',
    loadComponent: () => import('./history').then((m) => m.Detail),
  },
  {
    path: 'progreso',
    title: 'Progreso',
    loadComponent: () => import('./section-page').then((m) => m.Progress),
  },
  { path: '', pathMatch: 'full', redirectTo: 'inicio' },
  { path: '**', redirectTo: 'inicio' },
];
