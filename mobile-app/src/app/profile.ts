import { gatewayOrigin } from './android-local';
import { Injectable, inject } from '@angular/core';
import { Session } from './session';

export interface Profile {
  timeZone: string;
  unitSystem: 'METRIC' | 'IMPERIAL';
  sports: string[];
  goals: string[];
}

@Injectable({ providedIn: 'root' })
export class ProfileApi {
  private readonly session = inject(Session);

  get() {
    return this.request();
  }

  replace(profile: Profile) {
    return this.request(profile);
  }

  private async request(profile?: Profile): Promise<Profile> {
    const headers = new Headers({ Authorization: 'Bearer ' + (await this.session.accessToken()) });
    if (profile) headers.set('Content-Type', 'application/json');
    const response = await fetch(gatewayOrigin + '/api/v1/users/me', {
      method: profile ? 'PUT' : 'GET',
      headers,
      body: JSON.stringify(profile),
      cache: 'no-store',
      redirect: 'error',
      signal: AbortSignal.timeout(15000),
    });
    if (response.status === 401) this.session.signedIn.set(false);
    if (response.status === 400) throw new RangeError('Perfil inválido');
    if (!response.ok) throw new Error('Petición rechazada');
    return response.json();
  }
}
