# API Gateway, Movie Catalog & Booking Service (MongoDB + Concurrent Lock) - Day 06

This repository contains a secure, production-ready **Microservices Architecture** with MongoDB persistence, centralized routing via API Gateway, Role-Based Access Control (RBAC), and transactional seat locking to prevent double bookings.

---

## System Architecture

```mermaid
graph TD
    Client[Client / Postman] -->|Port 8080| Gateway[api-gateway]
    
    Gateway -->|/auth/**| AuthService[auth-service: 8081]
    Gateway -->|/movies/**, /locations/**,<br> /theatres/**, /screens/**, /seats/**| MovieService[movie-service: 8082]
    Gateway -->|/booking/**, /shows/**| BookingService[booking-service: 8083]

    MovieService -->|Reads/Writes| CatalogDB[(MongoDB: catalog_db)]
    BookingService -->|Reads/Writes| BookingDB[(MongoDB: booking_db)]
    BookingService -->|RestTemplate GET /movies, /screens, /seats| MovieService
```

1. **`api-gateway` (Port 8080)**: Central gateway that intercepts client requests, performs JWT signature checks, and propagates authorization details (`X-User-Email`, `X-User-Role`) downstream.
2. **`auth-service` (Port 8081)**: Issue-point for user signup/login and JWT credentials generation.
3. **`movie-service` (Port 8082)**: Handles MongoDB CRUD operations for Locations, Theatres, Screens, Seats, and Movies. Restricts mutating requests based on role headers.
4. **`booking-service` (Port 8083)**: Manages movie screening schedules (Shows), dynamic seat layout status, and the ticket purchase workflow with atomic locking logic to prevent double bookings.

---

## Service Port & MongoDB Configurations

| Service Name | Port | Database | Authentication |
| :--- | :--- | :--- | :--- |
| **`api-gateway`** | `8080` | None | N/A (Token Validation Point) |
| **`auth-service`** | `8081` | H2 (In-memory) | Public |
| **`movie-service`** | `8082` | MongoDB (`mongodb://localhost:27017/catalog_db`) | Secured (Requires Gateway Headers) |
| **`booking-service`**| `8083` | MongoDB (`mongodb://localhost:27017/booking_db`) | Secured (Requires Gateway Headers) |

---

## Role-Based Access Control (RBAC)

Access is granted based on roles forwarded by the Gateway:

| Resource Path | HTTP Method | Allowed Roles | Service |
| :--- | :--- | :--- | :--- |
| `/locations/**` | `GET` | `USER`, `THEATRE_OWNER`, `ADMIN` | `movie-service` |
| `/locations/**` | `POST`, `PUT`, `DELETE` | `ADMIN` only | `movie-service` |
| `/theatres/**`, `/screens/**`, `/seats/**`, `/movies/**` | `GET` | `USER`, `THEATRE_OWNER`, `ADMIN` | `movie-service` |
| `/theatres/**`, `/screens/**`, `/seats/**`, `/movies/**` | `POST`, `PUT`, `DELETE` | `THEATRE_OWNER`, `ADMIN` | `movie-service` |
| `/shows/**` | `GET` | `USER`, `THEATRE_OWNER`, `ADMIN` | `booking-service` |
| `/shows/**` | `POST` | `THEATRE_OWNER`, `ADMIN` | `booking-service` |
| `/booking/**` | `GET`, `POST` | `USER`, `THEATRE_OWNER`, `ADMIN` | `booking-service` |

---

## Booking Flow & Seat Locking Logic

### 1. Booking Workflow States
Bookings cycle through the following states:
`INITIATED` (Temporary hold on seats) ➔ `CONFIRMED` (Booking purchased successfully) or `CANCELLED` (Hold released).

### 2. Double-Booking Prevention (Atomic Locking)
To prevent two concurrent threads from booking the same seat:
- Individual seat states are stored in the `show_seats` collection with an ID of `showId_seatId`.
- Each seat has a status of `AVAILABLE`, `LOCKED` (temporary for 5 minutes), or `BOOKED`.
- When reserving seats (`POST /booking/lock`), the service runs an **atomic update** using MongoDB's `findAndModify` command:
  ```java
  Query query = new Query(Criteria.where("_id").is(showSeatId)
          .orOperator(
                  Criteria.where("status").is("AVAILABLE"),
                  Criteria.where("status").is("LOCKED").and("lockedUntil").lt(LocalDateTime.now()),
                  Criteria.where("status").is("LOCKED").and("userEmail").is(currentUserEmail)
          ));
  Update update = new Update()
          .set("status", "LOCKED")
          .set("lockedUntil", LocalDateTime.now().plusMinutes(5))
          .set("userEmail", currentUserEmail);
  ```
- If `findAndModify` returns `null` for any of the requested seats, the seat is already occupied or held by another user. The transaction fails immediately, rollback logic releases any seats locked during that call, and a `400 Bad Request` is returned to the user.

---

## Running the Architecture Locally

Ensure you have **MongoDB** installed and running on port `27017` (`mongod`), along with **Java 17**.

Start the services in individual terminals:
```bash
# 1. Run Auth Service
cd auth-service && ./mvnw spring-boot:run

# 2. Run Movie Service (Catalog)
cd movie-service && ./mvnw spring-boot:run

# 3. Run Booking Service
cd booking-service && ./mvnw spring-boot:run

# 4. Run API Gateway
cd api-gateway && ./mvnw spring-boot:run
```

---

## Testing API Endpoints (via Port 8080 Gateway)

### 1. Register & Login Users (Public Routes)
Register different accounts. Use `POST /auth/register` then `POST /auth/login` to obtain the corresponding **Bearer Tokens**.

---

### 2. Show Scheduling (THEATRE_OWNER or ADMIN only)
- **POST `/shows`**
```json
{
  "movieId": "<paste_movie_mongodb_id>",
  "screenId": "<paste_screen_mongodb_id>",
  "startTime": "2026-06-17T18:00:00",
  "endTime": "2026-06-17T20:30:00"
}
```
*Creates show, fetches details from movie-service via RestTemplate, and generates the layout of available seats in the booking database.*

- **GET `/shows`**
  Fetch all created screening times.

---

### 3. Seat Layout Map (All Roles)
- **GET `/booking/show/{showId}/seats`**
  Returns dynamic layout of seats (AVAILABLE, LOCKED, or BOOKED) for the selected show.

---

### 4. Booking Flow APIs (All Roles)

#### Step A: Lock Seats (Initiate Booking)
- **POST `/booking/lock`**
```json
{
  "showId": "<paste_show_id>",
  "seatIds": ["seat-A1", "seat-A2"]
}
```
*Locks seats for 5 minutes and returns a booking document in `INITIATED` status with calculated totalPrice.*

#### Step B: Confirm Booking (Complete Purchase)
- **POST `/booking/confirm`**
```json
{
  "bookingId": "<paste_booking_id>"
}
```
*Transitions seat status from LOCKED to BOOKED and marks booking as `CONFIRMED`.*

#### Step C: Cancel Booking / Release Hold
- **POST `/booking/cancel`**
```json
{
  "bookingId": "<paste_booking_id>"
}
```
*Releases locks, returning seats to AVAILABLE, and marks booking status as `CANCELLED`.*

#### Step D: Fetch User Bookings
- **GET `/booking`**
  Lists all booking history for the authenticated user.
