export type UserRole = 'USER' | 'HOST' | 'ADMIN' | 'CUSTOMER';
export type EventStatus =
  | 'DRAFT'
  | 'PENDING_APPROVAL'
  | 'ACTIVE'
  | 'UNPUBLISHED'
  | 'REJECTED'
  | 'CANCELLED'
  | 'COMPLETED';
export type HostApplicationStatus = 'PENDING' | 'APPROVED' | 'REJECTED';
export type ReservationStatus = 'HELD' | 'CONFIRMED' | 'CANCELLED' | 'EXPIRED' | 'FAILED';
export type PaymentStatus =
  | 'CREATED'
  | 'AUTHORIZED'
  | 'CAPTURED'
  | 'FAILED'
  | 'REFUND_PENDING'
  | 'REFUNDED'
  | 'REFUND_REQUIRED';
export type RefundStatus = 'NONE' | 'PENDING' | 'PROCESSED' | 'FAILED';
export type BookingStatus = 'CONFIRMED' | 'CANCELLED' | 'FAILED';

export interface UserResponse {
  id: number;
  fullName: string;
  email: string;
  phone: string | null;
  role: UserRole;
  active: boolean;
  emailVerified: boolean;
  phoneVerified: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface AuthResponse {
  token: string;
  tokenType: string;
  expiresAt: string;
  user: UserResponse;
}

export interface SendVerificationEmailResponse {
  alreadyVerified: boolean;
  emailVerified: boolean;
  maskedEmail: string;
  expiresAt: string | null;
  resendAvailableAt: string | null;
  message: string;
}

export interface VerifyEmailResponse {
  verified: boolean;
  status: string;
  message: string;
}

export interface InventoryAvailability {
  inventoryId: number;
  eventId: number;
  eventName: string;
  ticketTypeId: number;
  ticketTypeName: string;
  price: number;
  totalQuantity: number;
  availableQuantity: number;
  soldQuantity: number;
  heldQuantity?: number;
  inStock: boolean;
  version: number;
}

export interface EventSummary {
  id: number;
  name: string;
  description: string | null;
  venue: string;
  city: string | null;
  eventDate: string;
  bookingOpensAt: string | null;
  status: EventStatus;
  category: string | null;
  bannerUrl: string | null;
  featured: boolean;
  hostName: string | null;
  startingPrice: number | null;
  totalCapacity: number;
  availableTickets: number;
  bookable: boolean;
  bookingState: string;
  primaryTag: string;
  urgencyTag: string | null;
  createdAt: string;
  updatedAt: string;
  isFallback?: boolean;
  isCached?: boolean;
}

export interface EventDetails {
  id: number;
  name: string;
  description: string | null;
  venue: string;
  city: string | null;
  eventDate: string;
  bookingOpensAt: string | null;
  status: EventStatus;
  category: string | null;
  bannerUrl: string | null;
  featured: boolean;
  hostName: string | null;
  rejectionReason: string | null;
  totalCapacity: number;
  availableTickets: number;
  bookable: boolean;
  bookingState: string;
  primaryTag: string;
  urgencyTag: string | null;
  inventories: InventoryAvailability[];
  createdAt: string;
  updatedAt: string;
}

export interface TicketType {
  id: number;
  name: string;
  description: string | null;
  active?: boolean;
}

export interface HostApplicationResponse {
  id: number;
  userId: number;
  userEmail: string;
  userFullName: string;
  organizerName: string;
  organizationName: string;
  contactEmail: string;
  contactPhone: string;
  websiteOrSocial: string | null;
  logoUrl: string | null;
  bio: string | null;
  status: HostApplicationStatus;
  rejectionReason: string | null;
  reviewedByEmail: string | null;
  reviewedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface HostOnboardingResponse {
  auth: AuthResponse | null;
  application: HostApplicationResponse;
}

export interface HostEventSummary {
  id: number;
  name: string;
  description: string | null;
  venue: string;
  city: string | null;
  eventDate: string;
  bookingOpensAt: string | null;
  status: EventStatus;
  category: string | null;
  bannerUrl: string | null;
  featured: boolean;
  rejectionReason: string | null;
  totalCapacity: number;
  availableTickets: number;
  ticketsSold: number;
  confirmedBookings: number;
  revenue: number;
  inventories: InventoryAvailability[];
  createdAt: string;
  updatedAt: string;
}

export interface HostDashboardResponse {
  totalEvents: number;
  publishedEvents: number;
  pendingEvents: number;
  draftEvents: number;
  totalTicketsSold: number;
  totalConfirmedBookings: number;
  totalRevenue: number;
  events: HostEventSummary[];
}

export interface AdminOverviewResponse {
  totalUsers: number;
  totalStandardUsers: number;
  totalHosts: number;
  pendingHostApplications: number;
  totalEvents: number;
  publishedEvents: number;
  pendingEventApprovals: number;
  totalBookings: number;
  confirmedBookings: number;
  totalTicketsSold: number;
  totalTicketsAvailable: number;
  successfulPayments: number;
  grossTicketSales: number;
  totalRevenue: number;
}

export interface AdminEventResponse {
  id: number;
  name: string;
  description: string | null;
  venue: string;
  city: string | null;
  eventDate: string;
  bookingOpensAt: string | null;
  status: EventStatus;
  category: string | null;
  bannerUrl: string | null;
  featured: boolean;
  hostId: number | null;
  hostName: string | null;
  hostEmail: string | null;
  rejectionReason: string | null;
  totalCapacity: number;
  availableTickets: number;
  ticketsSold: number;
  inventories: InventoryAvailability[];
  createdAt: string;
  updatedAt: string;
}

export interface AdminBookingDetail {
  id: number;
  bookingReference: string;
  reservationId: string | null;
  reservationStatus: ReservationStatus | null;
  userId: number;
  userFullName: string;
  userEmail: string;
  eventId: number;
  eventName: string;
  venue: string;
  eventDate: string;
  ticketTypeId: number;
  ticketTypeName: string;
  quantity: number;
  unitPrice: number;
  totalAmount: number;
  status: BookingStatus;
  paymentStatus: PaymentStatus | null;
  paymentReference: string | null;
  razorpayPaymentId: string | null;
  refundStatus: RefundStatus | null;
  razorpayRefundId: string | null;
  refundedAt: string | null;
  cancelledAt: string | null;
  createdAt: string;
}

export interface AdminPaymentRecord {
  id: number;
  paymentReference: string;
  reservationId: string;
  userId: number;
  userEmail: string;
  bookingId: number | null;
  bookingReference: string | null;
  razorpayOrderId: string;
  razorpayPaymentId: string | null;
  amount: number;
  currency: string;
  status: PaymentStatus;
  refundStatus: RefundStatus;
  razorpayRefundId: string | null;
  refundFailureReason: string | null;
  failureReason: string | null;
  verifiedAt: string | null;
  capturedAt: string | null;
  refundInitiatedAt: string | null;
  refundedAt: string | null;
  createdAt: string;
}

export interface ReservationResponse {
  reservationId: string;
  userId: number;
  eventId: number;
  ticketTypeId: number;
  quantity: number;
  unitPrice: number;
  totalAmount: number;
  status: ReservationStatus;
  createdAt: string;
  expiresAt: string;
  bookingId: number | null;
  bookingReference: string | null;
}

export interface RedisAvailability {
  eventId: number;
  eventName: string;
  ticketTypeId: number;
  ticketTypeName: string;
  price: number;
  mysqlTotalQuantity: number;
  mysqlAvailableQuantity: number;
  redisAvailableQuantity: number | null;
  activeHeldQuantity: number;
  initializedInRedis: boolean;
  inSync: boolean;
}

export interface BookingResponse {
  id: number;
  bookingReference: string;
  userId: number;
  userFullName: string;
  userEmail: string;
  eventId: number;
  eventName: string;
  venue: string;
  eventCity: string | null;
  eventBannerUrl: string | null;
  eventDate: string;
  ticketTypeId: number;
  ticketTypeName: string;
  quantity: number;
  unitPrice: number;
  totalAmount: number;
  status: BookingStatus;
  ticketVerificationToken: string | null;
  entryCode: string | null;
  entryUsed: boolean;
  entryUsedAt: string | null;
  cancelledAt: string | null;
  refundStatus: RefundStatus;
  razorpayRefundId: string | null;
  refundInitiatedAt: string | null;
  refundedAt: string | null;
  refundMessage: string | null;
  createdAt: string;
}

export interface TicketVerificationResponse {
  valid: boolean;
  verificationStatus: string;
  message: string;
  bookingReference: string;
  eventName: string;
  venue: string;
  eventDate: string;
  ticketTypeName: string;
  quantity: number;
  entryCode: string | null;
  entryUsed: boolean;
  entryUsedAt: string | null;
}

export interface PaymentOrderResponse {
  paymentId: number;
  paymentReference: string;
  reservationId: string;
  razorpayOrderId: string;
  razorpayKeyId: string;
  amount: number;
  currency: string;
  status: PaymentStatus;
  expiresAt: string;
  createdAt: string;
}

export interface PaymentVerificationResponse {
  paymentId: number;
  paymentReference: string;
  reservationId: string;
  razorpayOrderId: string;
  razorpayPaymentId: string;
  amount: number;
  currency: string;
  paymentStatus: PaymentStatus;
  bookingConfirmed: boolean;
  refundInitiated: boolean;
  message: string;
  booking: BookingResponse | null;
  verifiedAt: string;
}

export interface PaymentStatusResponse {
  id: number;
  paymentReference: string;
  reservationId: string;
  userId: number;
  bookingId: number | null;
  bookingReference: string | null;
  razorpayOrderId: string;
  razorpayPaymentId: string | null;
  amount: number;
  currency: string;
  status: PaymentStatus;
  failureReason: string | null;
  verifiedAt: string | null;
  capturedAt: string | null;
  refundedAt: string | null;
  createdAt: string;
}

export interface ApiErrorResponse {
  timestamp: string;
  status: number;
  error: string;
  message: string;
  path: string;
  validationErrors?: Record<string, string>;
}
