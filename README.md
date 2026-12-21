# PeakPass

Full-stack event ticket booking platform built with Java 25, Spring Boot 4, Angular 21, MySQL, Redis, and Razorpay.

🌐 **Live Demo:** [https://peakpass.vercel.app/](https://peakpass.vercel.app/)

## Overview

PeakPass handles high-concurrency event ticket reservations, online checkout, and entry pass verification. Customers browse events, reserve tickets under a temporary hold, pay via Razorpay, and receive verified QR/PDF tickets. Approved hosts create, edit, and manage events and ticket tiers, while administrators oversee host approvals, event publishing, revenue share, and platform operations.

## Key Features

- **Authentication and RBAC:** Stateless JWT authentication with `ADMIN`, `USER`, and `HOST` roles, plus tab-scoped frontend sessions.
- **Email OTP Verification:** 6-digit SMTP OTP verification with hashed token storage, attempt limits, and resend cooldowns required for hosts.
- **Event Browsing and Booking:** Public event discovery with live inventory counts, category filters, and dynamic booking status schedules.
- **Atomic Ticket Holds:** Redis Lua scripts reserve and release tickets atomically with a 5-minute TTL, scheduled expiration cleanup, and MySQL reconciliation.
- **Razorpay Payments:** Razorpay Test Mode order creation, HMAC-SHA256 payment signature verification, idempotent request handling, and deduplicated webhook processing.
- **Digital Passes and Entry Check-In:** Booking confirmation pages with ticket holder details, downloadable PDF tickets, single-use QR codes, and fallback Entry Codes.
- **Host and Admin Dashboards:** Host workflow for creating, editing, restocking, and tracking 100% event revenue; Admin portal for host/event approvals, check-in verification, and 20% platform revenue tracking.
- **Cancellation and Refunds:** Idempotent booking cancellations that invalidate QR/Entry codes, restore inventory, initiate Razorpay refunds, and track pending/failed refunds with retry support.

## Tech Stack

- **Backend:** Java 25, Spring Boot 4.0.10, Spring Security, Spring Data JPA, Flyway
- **Frontend:** Angular 21, TypeScript, jsPDF, qrcode, jsQR
- **Database:** MySQL 8.4
- **Caching & Concurrency:** Redis (Lua scripts)
- **Payments:** Razorpay (Test Mode)
- **Tooling:** Maven, Docker, Docker Compose

## How to Run Locally

**Prerequisites:** Java 25, Maven, Node.js (with npm), and Docker.

1. Copy `.env.example` to `.env` and fill in your local database passwords, `JWT_SECRET` (minimum 32 characters), SMTP settings, and Razorpay Test Mode credentials.
2. Start MySQL and Redis:
   ```bash
   docker compose up -d mysql redis
   ```
3. Start the Spring Boot backend (runs Flyway migrations automatically on port `8080`):
   ```bash
   mvn spring-boot:run
   ```
4. Start the Angular frontend (runs on `http://localhost:4200`):
   ```bash
   cd frontend
   npm install
   npm start
   ```

## Project Structure

```text
PeakPass/
├── src/main/java/com/peakpass/
│   ├── config/        # Redis, Razorpay, JWT, and CORS configuration
│   ├── controller/    # REST endpoints for auth, events, v3 holds, bookings, payments, host, admin
│   ├── dto/           # Request and response records
│   ├── entity/        # JPA entities
│   ├── security/      # JWT filter, token service, admin bootstrap
│   └── service/       # Reservation, payment, email OTP, host, and admin services
├── src/main/resources/
│   ├── db/migration/  # Flyway SQL migrations
│   └── redis/         # Lua scripts for atomic inventory holds and releases
├── frontend/src/app/
│   ├── core/          # Auth, API services, guards, interceptors, models
│   ├── pages/         # Events, checkout, booking confirmation, my-bookings, host, admin
│   └── shared/        # Reusable UI and QR ticket verification components
├── docker-compose.yml
└── Dockerfile
```
