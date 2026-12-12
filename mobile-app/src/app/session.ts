import { Injectable, signal } from '@angular/core';
import type Keycloak from 'keycloak-js';

@Injectable({ providedIn: 'root' })
export class Session {
  readonly signedIn = signal(false);
  readonly failed = signal(false);
  private client!: Keycloak;

  async initialize() {
    try {
      const { default: Client } = await import('keycloak-js');
      this.client = new Client({
        url: 'http://localhost:8180',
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
    if (location.pathname === '/auth/callback') history.replaceState(null, '', '/inicio');
  }

  async login() {
    try {
      await this.client.login({ redirectUri: location.origin + '/auth/callback' });
    } catch {
      this.failed.set(true);
    }
  }

  async logout() {
    this.signedIn.set(false);
    try {
      await this.client.logout({ redirectUri: location.origin + '/auth/callback' });
    } catch {
      location.replace('/inicio');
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
