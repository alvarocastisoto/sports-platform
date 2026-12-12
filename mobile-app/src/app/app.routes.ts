import { Routes } from '@angular/router';
import { SectionPage } from './section-page';

export const routes: Routes = [
  { path: 'inicio', title: 'Inicio', component: SectionPage },
  {
    path: 'entrenar',
    title: 'Entrenar',
    component: SectionPage,
    data: { message: 'El registro de sesiones todavía no está disponible.' },
  },
  {
    path: 'historial',
    title: 'Historial',
    component: SectionPage,
    data: { message: 'La consulta de sesiones todavía no está disponible.' },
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
