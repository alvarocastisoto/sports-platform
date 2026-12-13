import { Injectable, signal } from '@angular/core';
import type Keycloak from 'keycloak-js';

declare const SPORTS_OIDC_PORT: number | undefined;
const oidcPort = typeof SPORTS_OIDC_PORT === 'undefined' ? 8180 : SPORTS_OIDC_PORT;

@Injectable({ providedIn: 'root' })
export class Session {
  readonly signedIn = signal(false);
  readonly failed = signal(false);
  private client!: Keycloak;

  async initialize() {
    try {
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
      sessionStorage.setItem('returnPath', location.pathname);
      await this.client.login({ redirectUri: location.origin + '/auth/callback' });
    } catch {
      this.failed.set(true);
    }
  }

  async logout() {
    try {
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
