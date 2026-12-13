import { Capacitor } from '@capacitor/core';

declare const SPORTS_ANDROID_LOCAL: boolean | undefined;
export const androidLocal =
  typeof SPORTS_ANDROID_LOCAL !== 'undefined' &&
  SPORTS_ANDROID_LOCAL &&
  Capacitor.getPlatform() === 'android';

export const gatewayOrigin = androidLocal ? 'http://localhost:8080' : '';
