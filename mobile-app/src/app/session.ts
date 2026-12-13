import { androidLocal } from './android-local';
import type { AndroidOidc } from './android-oidc';
import { Injectable, signal } from '@angular/core';
import type Keycloak from 'keycloak-js';

declare const SPORTS_OIDC_PORT: number | undefined;
const oidcPort = typeof SPORTS_OIDC_PORT === 'undefined' ? 8180 : SPORTS_OIDC_PORT;

@Injectable({ providedIn: 'root' })
export class Session {
  readonly signedIn = signal(false);
  readonly failed = signal(false);
  private android?: AndroidOidc;
  private client!: Keycloak;

  async initialize() {
    try {
      if (androidLocal) {
        const { AndroidOidc } = await import('./android-oidc');
        this.android = new AndroidOidc();
        await this.android.initialize(
          (client) => {
            this.client = client;
            this.failed.set(false);
            this.signedIn.set(!!client.authenticated);
          },
          () => this.failed.set(true),
        );
        return;
      }
      const { default: Client } = await import('keycloak-js');
      this.client = new Client({
        url: 'http://localhost:' + oidcPort,
        realm: 'sports-platform',
        clientId: 'sports-platform-web',
      });
      const active = await this.client.init({
        flow: 'standard',
        pkceMethod: 'S256',
        checkLoginIframe: false,
        redirectUri: location.origin + '/auth/callback',
      });
      this.signedIn.set(active);
    } catch {
      this.failed.set(true);
    }
    if (location.pathname === '/auth/callback') {
      const path = sessionStorage.getItem('returnPath') ?? '';
      sessionStorage.removeItem('returnPath');
      const local = /^\/(inicio|entrenar|historial(\/[a-f0-9-]{36})?|progreso|ajustes)$/i.test(path);
      history.replaceState(null, '', local ? path : '/inicio');
    }
  }

  async login() {
    try {
      if (this.android) {
        this.failed.set(false);
        await this.android.login(this.client);
        return;
      }
      sessionStorage.setItem('returnPath', location.pathname);
      await this.client.login({ redirectUri: location.origin + '/auth/callback' });
    } catch {
      this.failed.set(true);
    }
  }

  async logout() {
    try {
      if (this.android) {
        this.signedIn.set(false);
        await this.android.logout(this.client);
        return;
      }
      await this.client.logout({ redirectUri: location.origin + '/auth/callback' });
    } catch {
      this.failed.set(true);
    }
  }

  async accessToken() {
    try {
      await this.client.updateToken(30);
      if (this.client.token) return this.client.token;
    } catch {
      this.failed.set(true);
    }
    this.signedIn.set(false);
    throw new Error('Sesión caducada');
  }
}
