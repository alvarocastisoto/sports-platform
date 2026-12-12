import { Session } from './session';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideIonicAngular } from '@ionic/angular';
import { App } from './app';
import { routes } from './app.routes';

describe('App', () => {
  it('renders links to each main section', async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideIonicAngular(),
        provideRouter(routes),
        { provide: Session, useValue: { signedIn: () => true, failed: () => false } },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const host: HTMLElement = fixture.nativeElement;
    const links = Array.from(host.querySelectorAll('nav a'));

    expect(links.map((link) => link.textContent?.trim())).toEqual([
      'Inicio',
      'Entrenar',
      'Historial',
      'Progreso',
    ]);
    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/inicio',
      '/entrenar',
      '/historial',
      '/progreso',
    ]);
  });
  it('only offers login to guests', async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideIonicAngular(),
        provideRouter(routes),
        { provide: Session, useValue: { signedIn: () => false, failed: () => false } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const host: HTMLElement = fixture.nativeElement;
    expect(host.querySelector('nav')).toBeNull();
    expect(host.querySelector('button')?.textContent?.trim()).toBe('Iniciar sesión');
  });
});
