import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { CurrencyPipe, DatePipe } from '@angular/common';
import { FormBuilder, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { AdminService } from '../../core/services/admin.service';
import { EventService } from '../../core/services/event.service';
import { MediaUploadService } from '../../core/services/media-upload.service';
import {
  AdminBookingDetail,
  AdminEventResponse,
  AdminOverviewResponse,
  AdminPaymentRecord,
  BookingStatus,
  HostApplicationResponse,
  PaymentStatus,
  ReservationResponse,
  TicketType,
  UserResponse,
  UserRole
} from '../../core/models/peakpass.models';
import { StatusBadgeComponent } from '../../shared/components/status-badge.component';
import { TicketVerifierComponent } from '../../shared/components/ticket-verifier.component';
import { PEAKPASS_CATEGORIES, resolveMediaUrl } from '../../core/data/event-catalog.util';
import { extractErrorMessage } from '../../core/utils/error.util';

type AdminTab = 'overview' | 'hosts' | 'events' | 'bookings' | 'payments' | 'reservations';

@Component({
  selector: 'app-admin',
  standalone: true,
  imports: [ReactiveFormsModule, FormsModule, CurrencyPipe, DatePipe, StatusBadgeComponent, TicketVerifierComponent],
  template: `
    <section class="page-shell">
      <div class="container">
        <div class="head-bar">
          <div>
            <span class="eyebrow">Platform Administration</span>
            <h1 style="margin: 0.25rem 0 0;">Admin Console</h1>
          </div>
          <button type="button" class="btn btn-sm" (click)="refreshAll()">Refresh Data</button>
        </div>

        <div class="tabs">
          <button type="button" class="tab-btn" [class.active]="tab() === 'overview'" (click)="loadOverview()">
            Overview
          </button>
          <button type="button" class="tab-btn" [class.active]="tab() === 'hosts'" (click)="loadUsersTab()">
            Users &amp; Hosts
            @if (adminService.pendingHostCount() > 0) {
              <span class="pill-count">{{ adminService.pendingHostCount() }}</span>
            }
          </button>
          <button type="button" class="tab-btn" [class.active]="tab() === 'events'" (click)="loadEventsTab()">
            Events &amp; Inventory
            @if (overview()?.pendingEventApprovals) {
              <span class="pill-count">{{ overview()!.pendingEventApprovals }}</span>
            }
          </button>
          <button type="button" class="tab-btn" [class.active]="tab() === 'bookings'" (click)="loadBookings()">
            Bookings
          </button>
          <button type="button" class="tab-btn" [class.active]="tab() === 'payments'" (click)="loadPayments()">
            Payments
          </button>
          <button type="button" class="tab-btn" [class.active]="tab() === 'reservations'" (click)="loadReservations()">
            Reservations
          </button>
        </div>

        @if (feedback()) {
          <div class="alert alert-success">{{ feedback() }}</div>
        }
        @if (error()) {
          <div class="alert alert-error">{{ error() }}</div>
        }

        @if (tab() === 'overview') {
          @if (overview(); as ov) {
            <div class="kpi-grid">
              <div class="card kpi-card">
                <span class="kpi-label">Total Users &amp; Hosts</span>
                <strong class="kpi-val mono">{{ ov.totalUsers }}</strong>
                <span class="kpi-sub">{{ ov.totalStandardUsers }} users · {{ ov.totalHosts }} hosts · {{ ov.pendingHostApplications }} pending requests</span>
              </div>
              <div class="card kpi-card">
                <span class="kpi-label">Platform Events</span>
                <strong class="kpi-val mono">{{ ov.totalEvents }}</strong>
                <span class="kpi-sub">{{ ov.publishedEvents }} published · {{ ov.pendingEventApprovals }} pending</span>
              </div>
              <div class="card kpi-card">
                <span class="kpi-label">Tickets Sold / Available</span>
                <strong class="kpi-val mono">{{ ov.totalTicketsSold }} / {{ ov.totalTicketsAvailable }}</strong>
                <span class="kpi-sub">Inventory across all events</span>
              </div>
              <div class="card kpi-card">
                <span class="kpi-label">Total Bookings</span>
                <strong class="kpi-val mono">{{ ov.totalBookings }}</strong>
                <span class="kpi-sub">{{ ov.confirmedBookings }} confirmed</span>
              </div>
              <div class="card kpi-card">
                <span class="kpi-label">Successful Payments</span>
                <strong class="kpi-val mono">{{ ov.successfulPayments }}</strong>
                <span class="kpi-sub">Verified Razorpay captures</span>
              </div>
              <div class="card kpi-card">
                <span class="kpi-label">Platform Revenue (20%)</span>
                <strong class="kpi-val mono">{{ ov.totalRevenue | currency: 'INR' : 'symbol' : '1.2-2' }}</strong>
                <span class="kpi-sub">20% share of {{ ov.grossTicketSales | currency: 'INR' : 'symbol' : '1.2-2' }} eligible sales</span>
              </div>
            </div>
          }
        } @else if (tab() === 'hosts') {
          <div class="card panel" style="margin-bottom: 1.5rem;">
            <div class="section-top">
              <h2>Pending Host Approval Requests ({{ pendingHostApplications().length }})</h2>
            </div>
            @if (pendingHostApplications().length === 0) {
              <p class="muted" style="margin: 0;">No pending host requests awaiting review.</p>
            } @else {
              <div class="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Organizer &amp; Account</th>
                      <th>Organization</th>
                      <th>Contact</th>
                      <th>Requested</th>
                      <th>Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (hp of pendingHostApplications(); track hp.id) {
                      <tr>
                        <td>
                          <div><strong>{{ hp.organizerName }}</strong></div>
                          <div class="muted small">{{ hp.userEmail }}</div>
                        </td>
                        <td>
                          <div>{{ hp.organizationName }}</div>
                          @if (hp.bio) {
                            <div class="muted small">{{ hp.bio }}</div>
                          }
                        </td>
                        <td>
                          <div>{{ hp.contactEmail }}</div>
                          <div class="muted small">{{ hp.contactPhone }}</div>
                        </td>
                        <td class="mono small">{{ hp.createdAt | date: 'short' }}</td>
                        <td>
                          <div class="btn-row">
                            <button type="button" class="btn btn-primary btn-sm" (click)="approveHost(hp)">
                              Approve
                            </button>
                            <button type="button" class="btn btn-danger btn-sm" (click)="openRejectHostPrompt(hp)">
                              Reject
                            </button>
                          </div>
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            }
          </div>

          <div class="card panel" style="margin-bottom: 1.5rem;">
            <div class="section-top">
              <h2>Users &amp; Hosts</h2>
              <select [(ngModel)]="userRoleFilter" (ngModelChange)="loadUsersList()">
                <option value="">All Roles</option>
                <option value="USER">Users</option>
                <option value="HOST">Hosts</option>
                <option value="ADMIN">Admin</option>
              </select>
            </div>
            <div class="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Name</th>
                    <th>Email / Phone</th>
                    <th>Role</th>
                    <th>Status</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  @for (u of users(); track u.id) {
                    <tr>
                      <td class="mono">#{{ u.id }}</td>
                      <td>{{ u.fullName }}</td>
                      <td>
                        <div>{{ u.email }}</div>
                        @if (u.phone) {
                          <div class="muted small">{{ u.phone }}</div>
                        }
                      </td>
                      <td><app-status-badge [status]="u.role" /></td>
                      <td><app-status-badge [status]="u.active ? 'ACTIVE' : 'SUSPENDED'" /></td>
                      <td>
                        @if (u.role !== 'ADMIN') {
                          <button
                            type="button"
                            class="btn btn-sm"
                            [class.btn-danger]="u.active"
                            (click)="toggleUserStatus(u)">
                            {{ u.active ? 'Suspend' : 'Activate' }}
                          </button>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </div>

          <div class="card panel">
            <h2>All Host Applications ({{ hostProfiles().length }})</h2>
            @if (hostProfiles().length === 0) {
              <p class="muted" style="margin: 0;">No users have submitted host applications yet.</p>
            } @else {
              <div class="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Organizer</th>
                      <th>Organization</th>
                      <th>Contact</th>
                      <th>Status</th>
                      <th>Submitted</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (hp of hostProfiles(); track hp.id) {
                      <tr>
                        <td>
                          <div>{{ hp.organizerName }}</div>
                          <div class="muted small">{{ hp.userEmail }}</div>
                        </td>
                        <td>
                          <div>{{ hp.organizationName }}</div>
                          @if (hp.bio) {
                            <div class="muted small">{{ hp.bio }}</div>
                          }
                          @if (hp.rejectionReason) {
                            <div class="small" style="color: var(--err-text);">Rejected: {{ hp.rejectionReason }}</div>
                          }
                        </td>
                        <td>
                          <div>{{ hp.contactEmail }}</div>
                          <div class="muted small">{{ hp.contactPhone }}</div>
                        </td>
                        <td><app-status-badge [status]="hp.status" /></td>
                        <td class="mono">{{ hp.createdAt | date: 'short' }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            }
          </div>
        } @else if (tab() === 'events') {
          @if (pendingEvents().length > 0) {
            <div class="card panel" style="margin-bottom: 1.5rem;">
              <h2>Pending Events Awaiting Moderation ({{ pendingEvents().length }})</h2>
              <div class="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Submitted Event</th>
                      <th>Host</th>
                      <th>Date &amp; Venue</th>
                      <th>Ticket Tiers</th>
                      <th>Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (ev of pendingEvents(); track ev.id) {
                      <tr>
                        <td>
                          <strong>#{{ ev.id }} {{ ev.name }}</strong>
                          <div class="muted small">{{ ev.category }}</div>
                        </td>
                        <td>
                          <div>{{ ev.hostName || 'Host' }}</div>
                          <div class="muted small">{{ ev.hostEmail }}</div>
                        </td>
                        <td>
                          <div class="mono small">{{ ev.eventDate | date: 'MMM d, y · HH:mm' }}</div>
                          <div class="muted small">{{ ev.venue }}{{ ev.city ? ', ' + ev.city : '' }}</div>
                        </td>
                        <td>
                          @for (tier of ev.inventories; track tier.inventoryId) {
                            <div class="small mono">{{ tier.ticketTypeName }} · {{ tier.price | currency: 'INR' : 'symbol' : '1.0-0' }} ({{ tier.totalQuantity }})</div>
                          }
                        </td>
                        <td>
                          <div class="btn-row">
                            <button type="button" class="btn btn-primary btn-sm" (click)="approveAndPublishEvent(ev.id)">
                              Approve &amp; Publish
                            </button>
                            <button type="button" class="btn btn-danger btn-sm" (click)="openRejectPrompt(ev.id, ev.name)">
                              Reject
                            </button>
                          </div>
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            </div>
          }

          <div class="card panel" style="margin-bottom: 1.5rem;">
            <h2>All Platform Events ({{ adminEvents().length }})</h2>
            <div class="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Event</th>
                    <th>Host</th>
                    <th>Schedule</th>
                    <th>Inventory</th>
                    <th>Status</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  @for (ev of adminEvents(); track ev.id) {
                    <tr>
                      <td>
                        <strong>#{{ ev.id }} {{ ev.name }}</strong>
                        <div class="muted small">{{ ev.category }} · {{ ev.venue }}{{ ev.city ? ', ' + ev.city : '' }}</div>
                        @if (ev.rejectionReason) {
                          <div class="small" style="color: var(--err-text);">Rejected: {{ ev.rejectionReason }}</div>
                        }
                      </td>
                      <td>
                        <div>{{ ev.hostName || 'PeakPass Platform' }}</div>
                        @if (ev.hostEmail) {
                          <div class="muted small">{{ ev.hostEmail }}</div>
                        }
                      </td>
                      <td class="mono">{{ ev.eventDate | date: 'MMM d, y · HH:mm' }}</td>
                      <td>
                        <div class="mono">{{ ev.availableTickets }} / {{ ev.totalCapacity }} avail ({{ ev.ticketsSold }} sold)</div>
                        @for (tier of ev.inventories; track tier.inventoryId) {
                          <div class="muted small mono">{{ tier.ticketTypeName }}: {{ tier.price | currency: 'INR' : 'symbol' : '1.0-0' }} ({{ tier.availableQuantity }}/{{ tier.totalQuantity }})</div>
                        }
                      </td>
                      <td><app-status-badge [status]="ev.status" /></td>
                      <td>
                        <div class="btn-row">
                          @if (ev.status !== 'ACTIVE' && ev.status !== 'CANCELLED' && ev.status !== 'COMPLETED') {
                            <button type="button" class="btn btn-primary btn-sm" (click)="approveAndPublishEvent(ev.id)">
                              Publish
                            </button>
                          }
                          @if (ev.status === 'ACTIVE') {
                            <button type="button" class="btn btn-sm" (click)="unpublishEvent(ev.id)">Unpublish</button>
                          }
                          <button type="button" class="btn btn-sm" (click)="openEditEvent(ev)">Edit</button>
                          <button type="button" class="btn btn-sm" (click)="toggleFeatured(ev)">
                            {{ ev.featured ? 'Unfeature' : 'Feature' }}
                          </button>
                          <button type="button" class="btn btn-danger btn-sm" (click)="deleteEvent(ev)">
                            Remove
                          </button>
                        </div>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </div>

          <div class="admin-grid">
            <div class="card panel">
              <h2>{{ editingEventId() ? 'Edit Event #' + editingEventId() : 'Create Platform Event' }}</h2>
              <form [formGroup]="eventForm" (ngSubmit)="submitEvent()">
                <div class="field">
                  <label>Event Name</label>
                  <input type="text" formControlName="name" placeholder="Bollywood Music Night" />
                </div>
                <div class="two-col">
                  <div class="field">
                    <label>Venue</label>
                    <input type="text" formControlName="venue" placeholder="JLN Stadium" />
                  </div>
                  <div class="field">
                    <label>City</label>
                    <input type="text" formControlName="city" placeholder="New Delhi" />
                  </div>
                </div>
                <div class="two-col">
                  <div class="field">
                    <label>Event Date &amp; Time</label>
                    <input type="datetime-local" formControlName="eventDate" />
                  </div>
                  <div class="field">
                    <label>Booking Opens At (optional)</label>
                    <input type="datetime-local" formControlName="bookingOpensAt" />
                  </div>
                </div>
                <div class="field">
                  <label>Category</label>
                  <select formControlName="category">
                    @for (cat of categories; track cat) {
                      <option [value]="cat">{{ cat }}</option>
                    }
                  </select>
                </div>
                <div class="field">
                  <label for="adminBannerFile">Event Banner Image (from Device or Gallery)</label>
                  <input
                    id="adminBannerFile"
                    type="file"
                    accept="image/*"
                    [disabled]="uploadingImage()"
                    (change)="onAdminImageSelected($event)" />
                  @if (uploadingImage()) {
                    <span class="muted" style="font-size:0.78rem;display:block;margin-top:0.35rem;">Uploading image…</span>
                  }
                  @if (eventForm.controls.bannerUrl.value) {
                    <div style="display:flex;align-items:center;gap:0.75rem;margin-top:0.55rem;">
                      <img [src]="previewImageUrl(eventForm.controls.bannerUrl.value)" alt="Event preview" style="width:96px;height:60px;object-fit:cover;border-radius:8px;border:1px solid var(--border-strong);" />
                      <button type="button" class="btn btn-sm btn-danger" (click)="clearAdminImage()">Remove Image</button>
                    </div>
                  }
                </div>
                <div class="field">
                  <label>Description</label>
                  <textarea rows="2" formControlName="description"></textarea>
                </div>
                <label class="check-row">
                  <input type="checkbox" formControlName="featured" /> Feature on Homepage
                </label>
                <div class="btn-row">
                  <button type="submit" class="btn btn-primary" [disabled]="eventForm.invalid">
                    {{ editingEventId() ? 'Save Changes' : 'Publish Event' }}
                  </button>
                  @if (editingEventId()) {
                    <button type="button" class="btn" (click)="cancelEditEvent()">Cancel Edit</button>
                  }
                </div>
              </form>
            </div>

            <div class="stack">
              <div class="card panel">
                <h2>Create Ticket Tier</h2>
                <form [formGroup]="ticketTypeForm" (ngSubmit)="submitTicketType()">
                  <div class="field">
                    <label>Tier Name</label>
                    <input type="text" formControlName="name" placeholder="VIP / Fan Pit / General" />
                  </div>
                  <div class="field">
                    <label>Description</label>
                    <input type="text" formControlName="description" placeholder="Tier access & perks" />
                  </div>
                  <button type="submit" class="btn btn-primary" [disabled]="ticketTypeForm.invalid">Add Tier</button>
                </form>
              </div>

              <div class="card panel">
                <h2>Allocate Inventory &amp; Sync Hold Pool</h2>
                <form [formGroup]="inventoryForm" (ngSubmit)="submitInventory()">
                  <div class="field">
                    <label>Event</label>
                    <select formControlName="eventId">
                      @for (ev of adminEvents(); track ev.id) {
                        <option [value]="ev.id">#{{ ev.id }} — {{ ev.name }}</option>
                      }
                    </select>
                  </div>
                  <div class="field">
                    <label>Ticket Tier</label>
                    <select formControlName="ticketTypeId">
                      @for (tt of ticketTypes(); track tt.id) {
                        <option [value]="tt.id">#{{ tt.id }} — {{ tt.name }}</option>
                      }
                    </select>
                  </div>
                  <div class="two-col">
                    <div class="field">
                      <label>Price (INR)</label>
                      <input type="number" step="0.01" formControlName="price" />
                    </div>
                    <div class="field">
                      <label>Add Quantity</label>
                      <input type="number" formControlName="quantity" />
                    </div>
                  </div>
                  <div class="btn-row">
                    <button type="submit" class="btn btn-primary" [disabled]="inventoryForm.invalid">
                      Save Inventory
                    </button>
                    <button type="button" class="btn" (click)="syncRedisInventory()">
                      Sync Live Availability
                    </button>
                  </div>
                </form>
              </div>
            </div>
          </div>
        } @else if (tab() === 'bookings') {
          <app-ticket-verifier (verified)="loadBookings()" />

          <div class="card panel" style="margin-bottom: 1rem;">
            <form class="filter-bar" (ngSubmit)="loadBookings()">
              <input
                type="text"
                [(ngModel)]="bookingSearch"
                name="bookingSearch"
                placeholder="Search booking ID, user email, event..." />
              <select [(ngModel)]="bookingStatusFilter" name="bookingStatusFilter">
                <option value="">All Statuses</option>
                <option value="CONFIRMED">Confirmed</option>
                <option value="CANCELLED">Cancelled</option>
                <option value="FAILED">Failed</option>
              </select>
              <button type="submit" class="btn btn-primary btn-sm">Filter</button>
            </form>
          </div>

          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Booking Ref</th>
                  <th>User</th>
                  <th>Event</th>
                  <th>Tier / Qty</th>
                  <th>Reservation</th>
                  <th>Payment</th>
                  <th>Total</th>
                  <th>Booking</th>
                </tr>
              </thead>
              <tbody>
                @for (b of detailedBookings(); track b.id) {
                  <tr>
                    <td class="mono">{{ b.bookingReference }}</td>
                    <td>
                      <div>{{ b.userFullName }}</div>
                      <div class="muted small">{{ b.userEmail }}</div>
                    </td>
                    <td>{{ b.eventName }}</td>
                    <td>{{ b.ticketTypeName }} × {{ b.quantity }}</td>
                    <td>
                      @if (b.reservationId) {
                        <div class="mono small">{{ b.reservationId }}</div>
                        <app-status-badge [status]="b.reservationStatus || 'N/A'" />
                      } @else {
                        <span class="muted small">—</span>
                      }
                    </td>
                    <td>
                      @if (b.paymentStatus) {
                        <app-status-badge [status]="b.paymentStatus" />
                        <div class="muted small mono">{{ b.razorpayPaymentId || b.paymentReference }}</div>
                        @if (b.refundStatus && b.refundStatus !== 'NONE') {
                          <div class="small muted">Refund: <span class="mono">{{ b.refundStatus }}</span></div>
                        }
                      } @else {
                        <span class="muted small">—</span>
                      }
                    </td>
                    <td class="mono">{{ b.totalAmount | currency: 'INR' : 'symbol' : '1.2-2' }}</td>
                    <td>
                      <app-status-badge [status]="b.status" />
                      @if (b.cancelledAt) {
                        <div class="small muted">{{ b.cancelledAt | date: 'short' }}</div>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        } @else if (tab() === 'payments') {
          <div class="card panel" style="margin-bottom: 1rem;">
            <div class="filter-bar">
              <label for="payFilter">Payment Status:</label>
              <select id="payFilter" [(ngModel)]="paymentStatusFilter" (ngModelChange)="loadPayments()">
                <option value="">All Payments</option>
                <option value="CAPTURED">Captured</option>
                <option value="AUTHORIZED">Authorized</option>
                <option value="CREATED">Created</option>
                <option value="FAILED">Failed</option>
                <option value="REFUND_PENDING">Refund Pending</option>
                <option value="REFUNDED">Refunded</option>
                <option value="REFUND_REQUIRED">Refund Required</option>
              </select>
            </div>
          </div>

          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Payment Ref</th>
                  <th>User</th>
                  <th>Reservation / Booking</th>
                  <th>Razorpay References</th>
                  <th>Amount</th>
                  <th>Status</th>
                  <th>Created</th>
                </tr>
              </thead>
              <tbody>
                @for (p of payments(); track p.id) {
                  <tr>
                    <td class="mono">{{ p.paymentReference }}</td>
                    <td>{{ p.userEmail }}</td>
                    <td>
                      <div class="mono small">{{ p.reservationId }}</div>
                      @if (p.bookingReference) {
                        <div class="mono small muted">{{ p.bookingReference }}</div>
                      }
                    </td>
                    <td>
                      <div class="mono small">{{ p.razorpayOrderId }}</div>
                      @if (p.razorpayPaymentId) {
                        <div class="mono small muted">{{ p.razorpayPaymentId }}</div>
                      }
                      @if (p.refundFailureReason || p.failureReason) {
                        <div class="small" style="color: var(--err-text);">{{ p.refundFailureReason || p.failureReason }}</div>
                      }
                      @if (p.razorpayRefundId) {
                        <div class="small muted mono">Refund ID: {{ p.razorpayRefundId }}</div>
                      }
                    </td>
                    <td class="mono">{{ p.amount | currency: 'INR' : 'symbol' : '1.2-2' }}</td>
                    <td>
                      <app-status-badge [status]="p.status" />
                      @if (p.refundStatus && p.refundStatus !== 'NONE') {
                        <div class="small muted mono">Refund: {{ p.refundStatus }}</div>
                      }
                    </td>
                    <td class="mono">{{ p.createdAt | date: 'short' }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        } @else {
          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Reservation ID</th>
                  <th>User ID</th>
                  <th>Event / Tier</th>
                  <th>Qty</th>
                  <th>Total</th>
                  <th>Expires</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                @for (r of reservations(); track r.reservationId) {
                  <tr>
                    <td class="mono">{{ r.reservationId }}</td>
                    <td class="mono">#{{ r.userId }}</td>
                    <td class="mono">E#{{ r.eventId }} / T#{{ r.ticketTypeId }}</td>
                    <td class="mono">{{ r.quantity }}</td>
                    <td class="mono">{{ r.totalAmount | currency: 'INR' : 'symbol' : '1.2-2' }}</td>
                    <td class="mono">{{ r.expiresAt | date: 'short' }}</td>
                    <td><app-status-badge [status]="r.status" /></td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
      </div>
    </section>

    @if (rejectTarget(); as target) {
      <div class="modal-backdrop" (click)="rejectTarget.set(null)">
        <div class="modal-card card" role="dialog" aria-modal="true" (click)="$event.stopPropagation()">
          <h2 style="margin-top: 0;">{{ target.kind === 'host' ? 'Reject Host Request' : 'Reject Event' }}</h2>
          <p class="muted">{{ target.label }}</p>
          <div class="field">
            <label for="rejReason">Rejection Reason</label>
            <textarea id="rejReason" rows="3" [(ngModel)]="rejectReasonText" placeholder="Provide clear reason for rejection..."></textarea>
          </div>
          <div class="btn-row">
            <button type="button" class="btn btn-danger" [disabled]="!rejectReasonText.trim()" (click)="confirmReject()">
              Confirm Rejection
            </button>
            <button type="button" class="btn" (click)="rejectTarget.set(null)">Cancel</button>
          </div>
        </div>
      </div>
    }
  `,
  styles: [`
    .head-bar {
      display: flex;
      justify-content: space-between;
      align-items: flex-end;
      gap: 1rem;
      margin-bottom: 1.25rem;
      flex-wrap: wrap;
    }
    .tabs {
      display: flex;
      gap: 0.55rem;
      margin-bottom: 1.5rem;
      border-bottom: 1px solid var(--border);
      padding-bottom: 0.85rem;
      flex-wrap: wrap;
    }
    .tab-btn {
      display: inline-flex;
      align-items: center;
      gap: 0.45rem;
      padding: 0.48rem 1rem;
      border: 1px solid var(--border);
      background: var(--surface);
      color: var(--text-secondary);
      font-family: var(--font-sans);
      font-weight: 600;
      font-size: 0.84rem;
      cursor: pointer;
      border-radius: 6px;
    }
    .tab-btn.active {
      background: var(--accent);
      color: var(--on-accent);
      border-color: var(--accent);
    }
    .pill-count {
      padding: 0.1rem 0.45rem;
      border-radius: 999px;
      background: var(--warn-bg);
      color: var(--warn-text);
      font-size: 0.72rem;
    }
    .kpi-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(190px, 1fr));
      gap: 1rem;
    }
    .kpi-card {
      padding: 1.2rem;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }
    .kpi-label { font-size: 0.76rem; color: var(--text-secondary); text-transform: uppercase; letter-spacing: 0.06em; }
    .kpi-val { font-size: 1.65rem; }
    .kpi-sub { font-size: 0.78rem; color: var(--muted); }
    .section-top {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 1rem;
      margin-bottom: 1rem;
      flex-wrap: wrap;
    }
    .section-top select, .filter-bar input, .filter-bar select {
      padding: 0.5rem 0.75rem;
      background: var(--bg-elevated);
      border: 1px solid var(--border-strong);
      border-radius: 8px;
      color: var(--text);
      font-family: var(--font-sans);
    }
    .filter-bar { display: flex; gap: 0.75rem; align-items: center; flex-wrap: wrap; }
    .filter-bar input { flex: 1 1 240px; }
    .small { font-size: 0.78rem; }
    .admin-grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 1.5rem;
      align-items: start;
    }
    .stack { display: flex; flex-direction: column; gap: 1.5rem; }
    .panel { padding: 1.5rem; }
    .panel h2 { font-size: 1.25rem; margin: 0 0 1rem; }
    .two-col { display: grid; grid-template-columns: 1fr 1fr; gap: 0.75rem; }
    .field { margin-bottom: 0.9rem; }
    .field label { display: block; font-size: 0.82rem; color: var(--text-secondary); margin-bottom: 0.3rem; }
    .field input, .field select, .field textarea {
      width: 100%;
      padding: 0.62rem 0.8rem;
      background: var(--input-bg);
      border: 1px solid var(--border-strong);
      border-radius: 8px;
      color: var(--text);
      font-family: var(--font-sans);
    }
    .check-row {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      margin-bottom: 1rem;
      font-size: 0.9rem;
      color: var(--text-secondary);
    }
    .check-row input { accent-color: var(--accent-bright); }
    .btn-row { display: flex; gap: 0.5rem; flex-wrap: wrap; }
    .modal-backdrop {
      position: fixed;
      inset: 0;
      background: var(--overlay-bg);
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 1rem;
      z-index: 90;
    }
    .modal-card { width: 100%; max-width: 460px; padding: 1.5rem; }
    @media (max-width: 820px) {
      .admin-grid, .two-col { grid-template-columns: 1fr; }
    }
  `]
})
export class AdminComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  readonly adminService = inject(AdminService);
  private readonly eventService = inject(EventService);
  private readonly mediaUpload = inject(MediaUploadService);

  readonly categories = PEAKPASS_CATEGORIES;
  readonly uploadingImage = signal(false);
  readonly tab = signal<AdminTab>('overview');
  readonly overview = signal<AdminOverviewResponse | null>(null);
  readonly users = signal<UserResponse[]>([]);
  readonly hostProfiles = signal<HostApplicationResponse[]>([]);
  readonly pendingHostApplications = computed(() =>
    this.hostProfiles().filter((hp) => hp.status === 'PENDING')
  );
  readonly adminEvents = signal<AdminEventResponse[]>([]);
  readonly pendingEvents = computed(() =>
    this.adminEvents().filter((e) => e.status === 'PENDING_APPROVAL')
  );
  readonly ticketTypes = signal<TicketType[]>([]);
  readonly detailedBookings = signal<AdminBookingDetail[]>([]);
  readonly payments = signal<AdminPaymentRecord[]>([]);
  readonly reservations = signal<ReservationResponse[]>([]);
  readonly editingEventId = signal<number | null>(null);
  readonly rejectTarget = signal<{ kind: 'event' | 'host'; id: number; label: string } | null>(null);
  readonly feedback = signal<string | null>(null);
  readonly error = signal<string | null>(null);

  userRoleFilter: UserRole | '' = '';
  bookingSearch = '';
  bookingStatusFilter: BookingStatus | '' = '';
  paymentStatusFilter: PaymentStatus | '' = '';
  rejectReasonText = '';

  readonly eventForm = this.fb.nonNullable.group({
    name: ['', Validators.required],
    venue: ['', Validators.required],
    city: [''],
    eventDate: ['', Validators.required],
    bookingOpensAt: [''],
    category: ['Music Concerts'],
    bannerUrl: [''],
    description: [''],
    featured: [true]
  });

  readonly ticketTypeForm = this.fb.nonNullable.group({
    name: ['', Validators.required],
    description: ['']
  });

  readonly inventoryForm = this.fb.nonNullable.group({
    eventId: [1, Validators.required],
    ticketTypeId: [1, Validators.required],
    price: [499, [Validators.required, Validators.min(0)]],
    quantity: [50, [Validators.required, Validators.min(1)]]
  });

  ngOnInit(): void {
    this.loadOverview();
  }

  refreshAll(): void {
    this.clearMessages();
    this.loadOverview();
    if (this.tab() === 'hosts') this.loadUsersTab();
    if (this.tab() === 'events') this.loadEventsTab();
    if (this.tab() === 'bookings') this.loadBookings();
    if (this.tab() === 'payments') this.loadPayments();
    if (this.tab() === 'reservations') this.loadReservations();
  }

  loadOverview(): void {
    this.tab.set('overview');
    this.adminService.getOverview().subscribe({
      next: (ov) => this.overview.set(ov),
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  loadUsersTab(): void {
    this.tab.set('hosts');
    this.loadUsersList();
    this.adminService.getHostProfiles().subscribe({
      next: (list) => this.hostProfiles.set(list),
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  loadUsersList(): void {
    this.adminService.getUsers(this.userRoleFilter || undefined).subscribe({
      next: (list) => this.users.set(list),
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  toggleUserStatus(user: UserResponse): void {
    this.clearMessages();
    this.adminService.setUserActive(user.id, !user.active).subscribe({
      next: (updated) => {
        this.feedback.set(`Account ${updated.email} is now ${updated.active ? 'ACTIVE' : 'SUSPENDED'}.`);
        this.loadUsersTab();
      },
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  loadEventsTab(): void {
    this.tab.set('events');
    this.adminService.getAllEvents().subscribe({
      next: (list) => {
        this.adminEvents.set(list);
        if (list.length > 0 && !this.editingEventId()) {
          this.inventoryForm.patchValue({ eventId: list[0].id });
        }
      },
      error: (err) => this.error.set(extractErrorMessage(err))
    });
    this.eventService.getTicketTypes().subscribe({
      next: (list) => {
        this.ticketTypes.set(list);
        if (list.length > 0) this.inventoryForm.patchValue({ ticketTypeId: list[0].id });
      }
    });
  }

  openEditEvent(ev: AdminEventResponse): void {
    this.clearMessages();
    this.editingEventId.set(ev.id);
    this.eventForm.patchValue({
      name: ev.name,
      venue: ev.venue,
      city: ev.city ?? '',
      eventDate: ev.eventDate.slice(0, 16),
      bookingOpensAt: '',
      category: ev.category ?? 'Music Concerts',
      bannerUrl: ev.bannerUrl ?? '',
      description: ev.description ?? '',
      featured: ev.featured
    });
  }

  cancelEditEvent(): void {
    this.editingEventId.set(null);
    this.eventForm.reset({
      category: 'Music Concerts',
      featured: true,
      name: '',
      venue: '',
      city: '',
      eventDate: '',
      bookingOpensAt: '',
      bannerUrl: '',
      description: ''
    });
  }

  onAdminImageSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;

    this.clearMessages();
    this.uploadingImage.set(true);
    this.mediaUpload.uploadImage(file).subscribe({
      next: (uploaded) => {
        this.uploadingImage.set(false);
        this.eventForm.patchValue({ bannerUrl: uploaded.url });
      },
      error: (err) => {
        this.uploadingImage.set(false);
        this.error.set(extractErrorMessage(err, 'Could not upload image.'));
        input.value = '';
      }
    });
  }

  clearAdminImage(): void {
    this.eventForm.patchValue({ bannerUrl: '' });
  }

  previewImageUrl(url: string): string {
    return resolveMediaUrl(url);
  }

  deleteEvent(ev: AdminEventResponse): void {
    this.clearMessages();
    this.adminService.removeEvent(ev.id).subscribe({
      next: () => {
        this.feedback.set(`Removed event "${ev.name}" (#${ev.id}).`);
        this.loadEventsTab();
        this.loadOverviewQuiet();
      },
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  approveAndPublishEvent(eventId: number): void {
    this.clearMessages();
    this.adminService.approveEvent(eventId).subscribe({
      next: (ev) => {
        this.feedback.set(`Event "${ev.name}" published to public listings.`);
        this.loadEventsTab();
        this.loadOverviewQuiet();
      },
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  unpublishEvent(eventId: number): void {
    this.clearMessages();
    this.adminService.unpublishEvent(eventId).subscribe({
      next: (ev) => {
        this.feedback.set(`Event "${ev.name}" unpublished.`);
        this.loadEventsTab();
        this.loadOverviewQuiet();
      },
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  toggleFeatured(ev: AdminEventResponse): void {
    this.clearMessages();
    this.adminService.setEventFeatured(ev.id, !ev.featured).subscribe({
      next: (updated) => {
        this.feedback.set(`"${updated.name}" featured=${updated.featured}.`);
        this.loadEventsTab();
      },
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  approveHost(hp: HostApplicationResponse): void {
    this.clearMessages();
    this.adminService.approveHostApplication(hp.id).subscribe({
      next: () => {
        this.feedback.set(`Approved host request for "${hp.organizationName}" (${hp.userEmail}).`);
        this.loadUsersTab();
        this.loadOverviewQuiet();
      },
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  openRejectHostPrompt(hp: HostApplicationResponse): void {
    this.rejectReasonText = '';
    this.rejectTarget.set({ kind: 'host', id: hp.id, label: `${hp.organizerName} (${hp.organizationName})` });
  }

  openRejectPrompt(id: number, label: string): void {
    this.rejectReasonText = '';
    this.rejectTarget.set({ kind: 'event', id, label });
  }

  confirmReject(): void {
    const target = this.rejectTarget();
    const reason = this.rejectReasonText.trim();
    if (!target || !reason) return;
    this.clearMessages();

    if (target.kind === 'host') {
      this.adminService.rejectHostApplication(target.id, reason).subscribe({
        next: () => {
          this.rejectTarget.set(null);
          this.feedback.set(`Rejected host request for "${target.label}".`);
          this.loadUsersTab();
          this.loadOverviewQuiet();
        },
        error: (err) => this.error.set(extractErrorMessage(err))
      });
      return;
    }

    this.adminService.rejectEvent(target.id, reason).subscribe({
      next: () => {
        this.rejectTarget.set(null);
        this.feedback.set(`Rejected event "${target.label}".`);
        this.loadEventsTab();
        this.loadOverviewQuiet();
      },
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  submitEvent(): void {
    if (this.eventForm.invalid) return;
    this.clearMessages();
    const raw = this.eventForm.getRawValue();
    const isoEventDate = raw.eventDate.length === 16 ? `${raw.eventDate}:00` : raw.eventDate;
    const isoOpensAt =
      raw.bookingOpensAt && raw.bookingOpensAt.length === 16
        ? `${raw.bookingOpensAt}:00`
        : raw.bookingOpensAt || null;

    const editId = this.editingEventId();
    if (editId) {
      this.adminService
        .editEvent(editId, {
          name: raw.name,
          venue: raw.venue,
          city: raw.city || undefined,
          eventDate: isoEventDate,
          bookingOpensAt: isoOpensAt,
          category: raw.category,
          bannerUrl: raw.bannerUrl || undefined,
          description: raw.description || undefined,
          featured: raw.featured
        })
        .subscribe({
          next: (ev) => {
            this.feedback.set(`Updated event "${ev.name}" (#${ev.id}).`);
            this.cancelEditEvent();
            this.loadEventsTab();
          },
          error: (err) => this.error.set(extractErrorMessage(err))
        });
      return;
    }

    this.adminService
      .createEvent({
        name: raw.name,
        venue: raw.venue,
        city: raw.city || undefined,
        eventDate: isoEventDate,
        category: raw.category,
        bannerUrl: raw.bannerUrl || undefined,
        description: raw.description || undefined,
        featured: raw.featured
      })
      .subscribe({
        next: (ev) => {
          this.feedback.set(`Published event "${ev.name}" (#${ev.id}).`);
          this.cancelEditEvent();
          this.loadEventsTab();
        },
        error: (err) => this.error.set(extractErrorMessage(err))
      });
  }

  submitTicketType(): void {
    if (this.ticketTypeForm.invalid) return;
    this.clearMessages();
    this.adminService.createTicketType(this.ticketTypeForm.getRawValue()).subscribe({
      next: (tt) => {
        this.feedback.set(`Created ticket tier "${tt.name}" (#${tt.id}).`);
        this.ticketTypeForm.reset({ name: '', description: '' });
        this.loadEventsTab();
      },
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  submitInventory(): void {
    if (this.inventoryForm.invalid) return;
    this.clearMessages();
    const val = this.inventoryForm.getRawValue();
    this.adminService
      .addInventory({
        eventId: Number(val.eventId),
        ticketTypeId: Number(val.ticketTypeId),
        price: Number(val.price),
        quantity: Number(val.quantity)
      })
      .subscribe({
        next: (inv) => {
          this.feedback.set(`Updated inventory: ${inv.availableQuantity}/${inv.totalQuantity} available.`);
          this.loadEventsTab();
        },
        error: (err) => this.error.set(extractErrorMessage(err))
      });
  }

  syncRedisInventory(): void {
    this.clearMessages();
    const val = this.inventoryForm.getRawValue();
    this.adminService
      .initializeRedisInventory({
        eventId: Number(val.eventId),
        ticketTypeId: Number(val.ticketTypeId),
        forceReconcile: true
      })
      .subscribe({
        next: (res) =>
          this.feedback.set(`Live pool synced: ${res.redisAvailableQuantity} available (active holds: ${res.activeHeldQuantity}).`),
        error: (err) => this.error.set(extractErrorMessage(err))
      });
  }

  loadBookings(): void {
    this.tab.set('bookings');
    this.adminService
      .getDetailedBookings({
        search: this.bookingSearch,
        status: this.bookingStatusFilter
      })
      .subscribe({
        next: (list) => this.detailedBookings.set(list),
        error: (err) => this.error.set(extractErrorMessage(err))
      });
  }

  loadPayments(): void {
    this.tab.set('payments');
    this.adminService.getPayments(this.paymentStatusFilter || undefined).subscribe({
      next: (list) => this.payments.set(list),
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  loadReservations(): void {
    this.tab.set('reservations');
    this.adminService.getAllReservations().subscribe({
      next: (list) => this.reservations.set(list),
      error: (err) => this.error.set(extractErrorMessage(err))
    });
  }

  private loadOverviewQuiet(): void {
    this.adminService.getOverview().subscribe({
      next: (ov) => this.overview.set(ov)
    });
  }

  private clearMessages(): void {
    this.feedback.set(null);
    this.error.set(null);
  }
}
