import { Browser } from '@capacitor/browser';
import type Keycloak from 'keycloak-js';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AndroidOidc, consumeCallback, rememberLogin } from './android-oidc';

const callback = 'com.sportsplatform.mobile://auth/callback';
const issuer = 'http://localhost:8180/realms/sports-platform';
const response = callback + '?state=expected&code=sample&iss=' + encodeURIComponent(issuer);

describe('Android OIDC callback', () => {
  beforeEach(() => rememberLogin('https://example.invalid/auth?state=expected'));
  afterEach(() => {
    localStorage.clear();
    vi.useRealTimers();
  });

  it('accepts a matching response only once', () => {
    expect(consumeCallback(response)?.get('code')).toBe('sample');
    expect(consumeCallback(response)).toBeUndefined();
  });

  it.each([
    response.replace('auth/', 'auth.evil/'),
    response.replace('callback', 'callback/'),
    response.replace('expected', 'other'),
    response.replace('8180', '8181'),
    response + '#token',
    response + '&code=other',
    response + '&error=denied',
    response + '&access_token=value',
  ])('rejects invalid input without losing the pending login %s', (url) => {
    expect(consumeCallback(url)).toBeUndefined();
    expect(consumeCallback(response)).toBeDefined();
  });

  it('expires an abandoned login', () => {
    vi.useFakeTimers();
    vi.advanceTimersByTime(600001);
    expect(consumeCallback(response)).toBeUndefined();
  });
});

vi.mock('@capacitor/app', () => ({
  App: { addListener: vi.fn(), getLaunchUrl: vi.fn() },
}));
vi.mock('@capacitor/browser', () => ({ Browser: { open: vi.fn() } }));

it('uses the registered logout URI even when Capacitor exposes Cordova', async () => {
  vi.stubGlobal('cordova', {});
  try {
    const oidc = new AndroidOidc();
    const initialized = vi.fn<(client: Keycloak) => void>();
    await oidc.initialize(initialized, vi.fn());
    const client = initialized.mock.calls[0][0];
    await oidc.login(client);
    const login = new URL(vi.mocked(Browser.open).mock.calls[0][0].url);
    expect(login.searchParams.get('prompt')).toBe('login');
    expect(login.searchParams.get('code_challenge_method')).toBe('S256');
    expect(login.searchParams.get('redirect_uri')).toBe(callback);
    await oidc.logout(client);
    const url = new URL(vi.mocked(Browser.open).mock.calls[1][0].url);
    expect(url.searchParams.get('post_logout_redirect_uri')).toBe(
      'com.sportsplatform.mobile://auth/logout',
    );
    expect(url.searchParams.has('id_token_hint')).toBe(false);
  } finally {
    vi.unstubAllGlobals();
  }
});
