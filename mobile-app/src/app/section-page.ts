import { Component, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { IonContent } from '@ionic/angular';

@Component({
  imports: [IonContent, RouterLink],
  template: `
    <ion-content>
      <section>
        <h1>{{ title }}</h1>
        @if (message) {
          <p>{{ message }}</p>
        } @else {
          <a routerLink="/entrenar">Ir a Entrenar</a>
        }
      </section>
    </ion-content>
  `,
  styles: `
    section {
      max-width: 52rem;
      margin-inline: auto;
      padding: clamp(2rem, 9vw, 6rem) max(1rem, 5vw);
    }

    h1 {
      font-size: clamp(2rem, 8vw, 4rem);
      line-height: 1.05;
      letter-spacing: -0.035em;
    }

    p {
      max-width: 36rem;
      color: var(--app-muted);
      line-height: 1.6;
    }

    a {
      display: inline-flex;
      align-items: center;
      min-height: 44px;
      color: var(--app-accent);
      font-weight: 650;
    }
  `,
})
export class SectionPage {
  private readonly route = inject(ActivatedRoute);
  protected readonly title = this.route.snapshot.title;
  protected readonly message: string | undefined = this.route.snapshot.data['message'];
}
