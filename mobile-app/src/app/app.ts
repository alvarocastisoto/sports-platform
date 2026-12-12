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
import { Component, inject, viewChild } from '@angular/core';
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
  private readonly outlet = viewChild(IonRouterOutlet);

  constructor() {
    if (androidLocal) {
      const router = inject(Router);
      inject(Platform).backButton.subscribeWithPriority(1, async () => {
        const outlet = this.outlet();
        if (outlet?.canGoBack()) {
          await outlet.pop();
        } else if (this.session.signedIn() && router.url !== '/inicio') {
          await router.navigateByUrl('/inicio', { replaceUrl: true });
        } else {
          await NativeApp.minimizeApp();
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
