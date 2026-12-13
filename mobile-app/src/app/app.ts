import { App as NativeApp } from '@capacitor/app';
import { androidLocal } from './android-local';
import {
  homeOutline,
  barbellOutline,
  timeOutline,
  statsChartOutline,
  logOutOutline,
  arrowForwardOutline,
} from 'ionicons/icons';
import { Location } from '@angular/common';
import { Component, inject } from '@angular/core';
import { Session } from './session';
import { Router, RouterLink, RouterLinkActive } from '@angular/router';
import { IonApp, IonIcon, IonRouterOutlet, Platform } from '@ionic/angular';

@Component({
  imports: [IonApp, IonIcon, IonRouterOutlet, RouterLink, RouterLinkActive],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly session = inject(Session);

  constructor() {
    if (androidLocal) {
      const router = inject(Router);
      const location = inject(Location);
      inject(Platform).backButton.subscribeWithPriority(1, async () => {
        if (!this.session.signedIn() || router.url === '/inicio') {
          await NativeApp.minimizeApp();
        } else if (history.length > 1 && history.state?.navigationId > 1) {
          // Ionic reutiliza la vista de detalle aunque se abra desde otra sección.
          location.back();
        } else {
          await router.navigateByUrl('/inicio', { replaceUrl: true });
        }
      });
    }
  }

  protected readonly logoutIcon = logOutOutline;
  protected readonly arrow = arrowForwardOutline;
  protected readonly sections = [
    { path: '/inicio', icon: homeOutline, label: 'Inicio' },
    { path: '/entrenar', icon: barbellOutline, label: 'Entrenar' },
    { path: '/historial', icon: timeOutline, label: 'Historial' },
    { path: '/progreso', icon: statsChartOutline, label: 'Progreso' },
  ];
}
