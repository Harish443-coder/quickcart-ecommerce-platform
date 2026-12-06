# QuickCart — High-Concurrency Retail Storefront & Operations Platform

QuickCart is a full-stack, enterprise-grade e-commerce and retail inventory management system built with **Java 21**, **Spring Boot 4.2.0**, **MySQL 8.4**, **Flyway**, **Spring Security (JWT)**, and a modular **Vanilla JavaScript / HTML5 / CSS3** client.

It is engineered around strict **ACID transactional integrity**, **deadlock-free pessimistic locking**, **idempotent order placement**, **simulated payment lifecycles**, and an **immutable inventory movement audit ledger**.

---

## 1. Key Engineering Highlights

* **Overselling Prevention (`PESSIMISTIC_WRITE`):** Acquires database row-level write locks (`SELECT ... FOR UPDATE`) on product records during checkout, cancellation, replenishment, and cycle-count adjustments so concurrent buyers can never drive stock negative.
* **Deadlock-Free Lock Ordering:** Sorts cart and order line items by `productId` ascending prior to acquiring `PESSIMISTIC_WRITE` locks, eliminating circular lock-wait deadlocks across concurrent transactions.
* **Idempotent Order Checkout (`Idempotency-Key`):** Honors client-supplied `Idempotency-Key` headers backed by a composite unique database constraint (`uk_orders_user_idempotency`), safely returning the original order on network retries or double-clicks.
* **Immutable Inventory Audit Ledger (`inventory_movements`):** Logs every stock mutation (`STOCK_RECEIVED`, `STOCK_SOLD`, `STOCK_RESTORED`, `STOCK_REPLENISHED`, `STOCK_ADJUSTED`) with signed deltas, `stockBefore`, `stockAfter`, order references, and audit reasons.
* **Role-Based Access Control (RBAC):** Stateless JWT authentication (`Bearer` tokens) separating public catalog browsing, `CUSTOMER` self-service workspaces (cart, wishlist, multi-address book, 4-stage order tracking, eligible self-cancellation), and `ADMIN` operations (KPIs, revenue charts, catalog CRUD, stock control, fulfillment, customer governance, and valuation reports).
* **Interactive API Documentation & Automated Concurrency Tests:** Includes Swagger/OpenAPI 3.0 with JWT Bearer authorization and a multi-threaded `ExecutorService` + `CountDownLatch` integration test verifying race-condition safety against MySQL 8.4.

---

## 2. Technology Stack

| Layer | Technology |
| :--- | :--- |
| **Language & Runtime** | Java 21 |
| **Backend Framework** | Spring Boot 4.2.0 (Spring Web, Spring Data JPA, Spring Security, Bean Validation) |
| **Database & Migrations** | MySQL 8.4, Flyway (`V1` core schema + `V2` retail platform enhancements) |
| **Authentication** | Stateless JWT (`jjwt`), BCrypt password hashing |
| **API Documentation** | SpringDoc OpenAPI 3.0 / Swagger UI (`bearerAuth`) |
| **Frontend** | Semantic HTML5, Responsive CSS3 Grid/Flexbox, Modular Vanilla JS (`app.js`, `admin.js`) |
| **Testing** | JUnit 5, Mockito, Spring Boot Test (`ExecutorService` + `CountDownLatch` concurrency suite) |

---

## 3. Architecture Overview

```text
Browser Client (Storefront / My Account / Retailer Console)  &  Swagger UI / Postman
                                       │
                                       ▼  HTTP / JSON + Authorization: Bearer <JWT>
┌───────────────────────────────────────────────────────────────────────────────────┐
│ Spring Security Filter Chain (JwtAuthenticationFilter + Role-Based Matchers)      │
└───────────────────────────────────────────────────────────────────────────────────┘
                                       │
                                       ▼
┌───────────────────────────────────────────────────────────────────────────────────┐
│ REST Controllers (/api/auth, /api/products, /api/cart, /api/wishlist,             │
│                   /api/customers, /api/orders, /api/admin/**)                     │
└───────────────────────────────────────────────────────────────────────────────────┘
                                       │
                                       ▼  @Transactional Service Boundaries
┌───────────────────────────────────────────────────────────────────────────────────┐
│ Domain Services (OrderService, InventoryService, CartService, ProductService,     │
│                  WishlistService, CustomerService, ReportService)                 │
└───────────────────────────────────────────────────────────────────────────────────┘
                                       │
                                       ▼  Spring Data JPA + PESSIMISTIC_WRITE Locks
┌───────────────────────────────────────────────────────────────────────────────────┐
│ MySQL 8.4 (quickcart_db — Versioned via Flyway V1 & V2 Migrations)                │
│ Tables: users, categories, products, carts, cart_items, wishlist_items,           │
│         customer_addresses, orders, order_items, inventory_movements              │
└───────────────────────────────────────────────────────────────────────────────────┘