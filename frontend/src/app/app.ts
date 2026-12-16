import { Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { EventService } from './core/services/event.service';
import { FooterComponent } from './shared/components/footer.component';
import { NavbarComponent } from './shared/components/navbar.component';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet, NavbarComponent, FooterComponent],
  template: `
    <app-navbar />
    <main>
      <router-outlet />
    </main>
    <app-footer />
  `
})
export class App {
  private readonly eventService = inject(EventService);

  constructor() {
    this.eventService.warmUpEvents();
  }
}
