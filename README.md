# API Gateway & Movie Catalog Service (MongoDB + RBAC) - Day 05

This repository contains a secure, production-ready **Microservices Architecture** with MongoDB persistence, centralized routing via API Gateway, and Role-Based Access Control (RBAC).

---

## System Architecture

```mermaid
graph TD
    Client[Client / Postman] -->|Port 8080| Gateway[api-gateway]
    
    Gateway -->|/auth/**| AuthService[auth-service: 8081]
    Gateway -->|/movies/**, /locations/**,<br> /theatres/**, /screens/**, /seats/**| MovieService[movie-service: 8082]
    Gateway -->|/booking/**| BookingService[booking-service: 8083]

    MovieService -->|Reads/Writes| MongoDB[(MongoDB: 27017)]
    BookingService -->|RestTemplate GET /movies/{id}| MovieService
```

1. **`api-gateway` (Port 8080)**: Central gateway that intercepts client requests, performs JWT signature checks, and propagates authorization details (`X-User-Email`, `X-User-Role`) downstream.
2. **`auth-service` (Port 8081)**: Issue-point for user signup/login and JWT credentials generation.
3. **`movie-service` (Port 8082)**: Handles MongoDB CRUD operations for Locations, Theatres, Screens, Seats, and Movies. Restricts mutating requests based on role headers.
4. **`booking-service` (Port 8083)**: Books tickets, executing a synchronous validation query to `movie-service` via `RestTemplate`.

---

## Service Port & MongoDB Configurations

| Service Name | Port | Database | Authentication |
| :--- | :--- | :--- | :--- |
| **`api-gateway`** | `8080` | None | N/A (Token Validation Point) |
| **`auth-service`** | `8081` | H2 (In-memory) | Public |
| **`movie-service`** | `8082` | MongoDB (`mongodb://localhost:27017/catalog_db`) | Secured (Requires Gateway Headers) |
| **`booking-service`**| `8083` | In-memory List | Secured (Requires Gateway Headers) |

---

## Role-Based Access Control (RBAC)

Downstream endpoints are secured inside `movie-service` using Spring Security method protection (`@PreAuthorize`). Access is granted based on roles forwarded by the Gateway:

| Resource Path | HTTP Method | Allowed Roles |
| :--- | :--- | :--- |
| `/locations/**` | `GET` | `USER`, `THEATRE_OWNER`, `ADMIN` |
| `/locations/**` | `POST`, `PUT`, `DELETE` | `ADMIN` only |
| `/theatres/**` | `GET` | `USER`, `THEATRE_OWNER`, `ADMIN` |
| `/theatres/**` | `POST`, `PUT`, `DELETE` | `THEATRE_OWNER`, `ADMIN` |
| `/screens/**` | `GET` | `USER`, `THEATRE_OWNER`, `ADMIN` |
| `/screens/**` | `POST`, `PUT`, `DELETE` | `THEATRE_OWNER`, `ADMIN` |
| `/seats/**` | `GET` | `USER`, `THEATRE_OWNER`, `ADMIN` |
| `/seats/**` | `POST`, `PUT`, `DELETE` | `THEATRE_OWNER`, `ADMIN` |
| `/movies/**` | `GET` | `USER`, `THEATRE_OWNER`, `ADMIN` |
| `/movies/**` | `POST`, `PUT`, `DELETE` | `THEATRE_OWNER`, `ADMIN` |

---

## MongoDB Document Links

- **Theatre** -> Links to Location via `locationId`.
- **Screen** (Auditorium) -> Links to Theatre via `theatreId`.
- **Seat** -> Links to Screen via `screenId`.
- **Movie** -> Contains catalog metadata (title, genre, duration, rating, releaseDate).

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

## Testing API Endpoints (via Port 8080)

### 1. Register & Login Users (Public Routes)
Register different accounts (e.g., `user@test.com` with role `USER`, `owner@test.com` with role `THEATRE_OWNER`, and `admin@test.com` with role `ADMIN`).
Use `POST /auth/register` then `POST /auth/login` to obtain the corresponding **Bearer Tokens**.

---

### 2. Location APIs (ADMIN only for write operations)
- **POST `/locations`** (Requires Admin Token)
```json
{
  "name": "Nexus Koramangala",
  "city": "Bangalore",
  "state": "Karnataka"
}
```
*Copy the returned location `"id"`.*

---

### 3. Theatre APIs (THEATRE_OWNER or ADMIN only for write operations)
- **POST `/theatres`** (Requires Theatre Owner/Admin Token)
```json
{
  "name": "PVR IMAX",
  "locationId": "<paste_location_id_here>",
  "address": "Hosur Rd, Koramangala"
}
```
*Copy the returned theatre `"id"`.*

- **GET `/theatres?page=0&size=10&sortBy=name&direction=asc`** (All roles)
  Retrieves paginated, sorted list of theatres.

---

### 4. Screen / Auditorium APIs (THEATRE_OWNER or ADMIN for write operations)
- **POST `/screens`**
```json
{
  "name": "Screen 1 - 3D IMAX",
  "theatreId": "<paste_theatre_id_here>",
  "totalSeats": 150
}
```
*Copy the returned screen `"id"`.*

---

### 5. Seat Layout APIs (THEATRE_OWNER or ADMIN for write operations)
- **POST `/seats/bulk`** (Generate seat matrix)
```json
[
  { "screenId": "<paste_screen_id_here>", "rowName": "A", "seatNumber": 1, "type": "GOLD", "price": 300.00 },
  { "screenId": "<paste_screen_id_here>", "rowName": "A", "seatNumber": 2, "type": "GOLD", "price": 300.00 },
  { "screenId": "<paste_screen_id_here>", "rowName": "B", "seatNumber": 1, "type": "SILVER", "price": 180.00 }
]
```
- **GET `/seats/screen/{screenId}`** (All roles)
  Fetches full seat layout configured for the screen.

---

### 6. Movie Catalog APIs (THEATRE_OWNER or ADMIN for write operations)
- **POST `/movies`**
```json
{
  "title": "Interstellar",
  "genre": "Sci-Fi",
  "duration": 169,
  "rating": 8.6,
  "releaseDate": "2014-11-07"
}
```
*Copy the returned movie `"id"`.*

- **GET `/movies?page=0&size=10&sortBy=rating&direction=desc`** (All roles)
  Fetch movies catalog with custom page sizes, sorting by rating, release date, or title.

- **GET `/movies/search?title=Inter&genre=Sci-Fi`** (All roles)
  Fuzzy searches title or exact matches genre, with optional parameters.

---

### 7. Create a Booking (USER/OWNER/ADMIN)
- **POST `/booking`**
```json
{
  "movieId": "<paste_mongodb_movie_id_here>",
  "showTime": "19:30"
}
```
*Returns `201 Created` with verified movie title retrieved from MongoDB.*
