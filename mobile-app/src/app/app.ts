import { Component, inject } from '@angular/core';
import { Session } from './session';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { IonApp, IonRouterOutlet } from '@ionic/angular';

@Component({
  imports: [IonApp, IonRouterOutlet, RouterLink, RouterLinkActive],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly session = inject(Session);
  protected readonly sections = [
    { path: '/inicio', label: 'Inicio' },
    { path: '/entrenar', label: 'Entrenar' },
    { path: '/historial', label: 'Historial' },
    { path: '/progreso', label: 'Progreso' },
  ];
}
