import { App } from '@capacitor/app';
import { Browser } from '@capacitor/browser';
import Keycloak from 'keycloak-js';

const issuer = 'http://localhost:8180/realms/sports-platform';
const redirectUri = 'com.sportsplatform.mobile://auth/callback';
const pendingKey = 'android-login';
const lifetime = 10 * 60 * 1000;

export function rememberLogin(url: string) {
  const state = new URL(url).searchParams.get('state');
  if (!state) throw new Error('Falta el estado de autorización');
  localStorage.setItem(pendingKey, JSON.stringify({ state, expires: Date.now() + lifetime }));
}

export function consumeCallback(url: string) {
  if (!url.startsWith(redirectUri + '?') || url.includes('#')) return;
  const params = new URL(url).searchParams;
  const allowed = ['code', 'state', 'session_state', 'iss', 'error', 'error_description'];
  for (const key of params.keys()) {
    if (!allowed.includes(key) || params.getAll(key).length !== 1) return;
  }
  if (params.get('iss') !== issuer || !!params.get('code') === !!params.get('error')) return;
  const pending = localStorage.getItem(pendingKey);
  if (!pending) return;
  const { state, expires } = JSON.parse(pending);
  if (!state || state !== params.get('state') || !(expires > Date.now())) return;
  localStorage.removeItem(pendingKey);
  return params;
}

export class AndroidOidc {
  private createClient() {
    return new Keycloak({
      url: 'http://localhost:8180',
      realm: 'sports-platform',
      clientId: 'sports-platform-android',
    });
  }

  private readonly options = {
    // Capacitor expone window.cordova y el adaptador Cordova ignora el retorno de logout.
    adapter: 'default',
    flow: 'standard',
    pkceMethod: 'S256',
    responseMode: 'query',
    checkLoginIframe: false,
    redirectUri,
  } as const;

  async initialize(onLogin: (client: Keycloak) => void, onError: () => void) {
    const client = this.createClient();
    await client.init(this.options);
    onLogin(client);
    const receive = async ({ url }: { url: string }) => {
      try {
        const params = consumeCallback(url);
        if (!params) return;
        // Keycloak procesa la respuesta en init y recupera su nonce y verificador PKCE.
        const next = this.createClient();
        const path = location.pathname;
        history.replaceState(history.state, '', path + '?' + params);
        try {
          if (await next.init(this.options)) onLogin(next);
          else onError();
        } finally {
          history.replaceState(history.state, '', path);
        }
      } catch {
        onError();
      }
    };
    await App.addListener('appUrlOpen', receive);
    const launch = await App.getLaunchUrl();
    if (launch) await receive(launch);
  }

  async login(client: Keycloak) {
    // Volver atrás en la confirmación de logout puede dejar activa la cookie SSO del navegador.
    const url = await client.createLoginUrl({ prompt: 'login' });
    rememberLogin(url);
    await Browser.open({ url });
  }

  async logout(client: Keycloak) {
    localStorage.removeItem(pendingKey);
    await client.clearToken();
    const url = client.createLogoutUrl({ redirectUri: 'com.sportsplatform.mobile://auth/logout' });
    await Browser.open({ url });
  }
}
