import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { consumeCallback, rememberLogin } from './android-oidc';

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
