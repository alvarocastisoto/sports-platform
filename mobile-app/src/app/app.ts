import {
  homeOutline,
  barbellOutline,
  timeOutline,
  statsChartOutline,
  logOutOutline,
  arrowForwardOutline,
} from 'ionicons/icons';
import { Component, inject } from '@angular/core';
import { Session } from './session';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { IonApp, IonIcon, IonRouterOutlet } from '@ionic/angular';

@Component({
  imports: [IonApp, IonIcon, IonRouterOutlet, RouterLink, RouterLinkActive],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly session = inject(Session);
  protected readonly logoutIcon = logOutOutline;
  protected readonly arrow = arrowForwardOutline;
  protected readonly sections = [
    { path: '/inicio', icon: homeOutline, label: 'Inicio' },
    { path: '/entrenar', icon: barbellOutline, label: 'Entrenar' },
    { path: '/historial', icon: timeOutline, label: 'Historial' },
    { path: '/progreso', icon: statsChartOutline, label: 'Progreso' },
  ];
}
