import { Routes } from '@angular/router';
import { adminGuard, authGuard, hostGuard } from './core/guards/auth.guard';
import { AuthComponent } from './pages/auth/auth.component';
import { BookingFlowComponent } from './pages/booking-flow/booking-flow.component';
import { EventDetailsComponent } from './pages/event-details/event-details.component';
import { EventsComponent } from './pages/events/events.component';
import { LandingComponent } from './pages/landing/landing.component';
import { MyBookingsComponent } from './pages/my-bookings/my-bookings.component';

export const routes: Routes = [
  { path: '', component: LandingComponent },
  { path: 'events', component: EventsComponent },
  { path: 'events/:id', component: EventDetailsComponent },
  { path: 'login', component: AuthComponent, data: { mode: 'login' } },
  { path: 'admin-login', component: AuthComponent, data: { mode: 'admin-login' } },
  { path: 'register', component: AuthComponent, data: { mode: 'register' } },
  {
    path: 'host/apply',
    loadComponent: () =>
      import('./pages/host-application/host-application.component').then((m) => m.HostApplicationComponent)
  },
  {
    path: 'host/dashboard',
    canActivate: [hostGuard],
    loadComponent: () =>
      import('./pages/host-dashboard/host-dashboard.component').then((m) => m.HostDashboardComponent)
  },
  {
    path: 'profile',
    canActivate: [authGuard],
    loadComponent: () => import('./pages/profile/profile.component').then((m) => m.ProfileComponent)
  },
  { path: 'checkout/:reservationId', component: BookingFlowComponent, canActivate: [authGuard] },
  {
    path: 'bookings/:bookingId/confirmation',
    canActivate: [authGuard],
    loadComponent: () =>
      import('./pages/booking-confirmation/booking-confirmation.component').then(
        (m) => m.BookingConfirmationComponent
      )
  },
  { path: 'my-bookings', component: MyBookingsComponent, canActivate: [authGuard] },
  {
    path: 'admin',
    canActivate: [adminGuard],
    loadComponent: () => import('./pages/admin/admin.component').then((m) => m.AdminComponent)
  },
  { path: '**', redirectTo: '' }
];
