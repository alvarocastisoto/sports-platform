import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideIonicAngular } from '@ionic/angular';
import { Profile, ProfileApi } from './profile';
import { Session } from './session';
import { Settings } from './settings';

const defaults: Profile = { timeZone: 'UTC', unitSystem: 'METRIC', sports: [], goals: [] };

describe('Profile settings', () => {
  const get = vi.fn<ProfileApi['get']>();
  const replace = vi.fn<ProfileApi['replace']>();

  beforeEach(() => {
    vi.resetAllMocks();
    TestBed.configureTestingModule({
      providers: [
        provideIonicAngular(),
        provideRouter([]),
        { provide: ProfileApi, useValue: { get, replace } },
      ],
    });
  });

  it('only enables editing after a successful load and preserves the draft after failed saves', async () => {
    get.mockRejectedValueOnce(new Error()).mockResolvedValue(defaults);
    replace.mockRejectedValueOnce(new Error()).mockImplementation(async (profile) => profile);
    const fixture = TestBed.createComponent(Settings);
    const host: HTMLElement = fixture.nativeElement;
    await fixture.componentInstance.ionViewWillEnter();
    await fixture.whenStable();
    expect(host.querySelector('form')).toBeNull();
    expect(host.querySelector('[role=alert]')?.textContent).toContain('cargar');
    host.querySelector('button')!.click();
    await fixture.whenStable();
    expect(host.querySelector('input')?.value).toBe('UTC');
    const sports = host.querySelector('textarea')!;
    const save = host.querySelector('button')!;
    sports.value = 'Remo\n Remo ';
    sports.dispatchEvent(new Event('input', { bubbles: true }));
    save.click();
    await fixture.whenStable();
    expect(replace).not.toHaveBeenCalled();
    expect(host.querySelector('[role=alert]')?.textContent).toContain('repetidas');
    sports.value = 'Remo\nCarrera';
    sports.dispatchEvent(new Event('input', { bubbles: true }));
    save.click();
    await fixture.whenStable();
    expect(host.querySelector('[role=alert]')?.textContent).toContain('guardar');
    expect(sports.value).toBe('Remo\nCarrera');
    save.click();
    await fixture.whenStable();
    expect(replace).toHaveBeenLastCalledWith({ ...defaults, sports: ['Remo', 'Carrera'] });
    expect(host.querySelector('[role=status]')?.textContent).toContain('Perfil guardado');
  });
});

describe('Profile API', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('uses the session token for GET and PUT and ends the session on 401', async () => {
    const signedIn = signal(true);
    TestBed.configureTestingModule({
      providers: [{ provide: Session, useValue: { signedIn, accessToken: async () => 'fixture' } }],
    });
    const api = TestBed.inject(ProfileApi);
    const fetchMock = vi
      .fn<typeof fetch>()
      .mockResolvedValueOnce(Response.json(defaults))
      .mockResolvedValueOnce(new Response(null, { status: 401 }));
    vi.stubGlobal('fetch', fetchMock);
    expect(await api.get()).toEqual(defaults);
    await expect(api.replace(defaults)).rejects.toThrow();
    expect(signedIn()).toBe(false);
    expect(
      fetchMock.mock.calls.map(([url, init]) => [
        url,
        init?.method,
        new Headers(init?.headers).get('Authorization'),
      ]),
    ).toEqual([
      ['/api/v1/users/me', 'GET', 'Bearer fixture'],
      ['/api/v1/users/me', 'PUT', 'Bearer fixture'],
    ]);
    expect(fetchMock.mock.calls[1][1]?.body).toBe(JSON.stringify(defaults));
  });
});
