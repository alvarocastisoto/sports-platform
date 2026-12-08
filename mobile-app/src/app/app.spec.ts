import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideIonicAngular } from '@ionic/angular';
import { App } from './app';
import { routes } from './app.routes';

describe('App', () => {
  it('renders links to each main section', async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideIonicAngular(), provideRouter(routes)],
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
});
