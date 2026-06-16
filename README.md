# API Gateway & Microservices Communication (Day 04)

This project demonstrates a production-ready, secure **Microservices Architecture** built with Spring Boot, Spring Cloud Gateway, and inter-service HTTP communication.

---

## Architecture Overview

```mermaid
graph TD
    Client[Client / Postman] -->|Port 8080| Gateway[api-gateway]
    
    Gateway -->|/auth/**| AuthService[auth-service: 8081]
    Gateway -->|/movies/**| MovieService[movie-service: 8082]
    Gateway -->|/booking/**| BookingService[booking-service: 8083]

    BookingService -->|RestTemplate GET /movies/{id}| MovieService
```

1. **`api-gateway` (Port 8080)**: Central gateway that intercepts all client requests, logs execution details, validates JWT tokens for protected routes, and forwards request identities downstream.
2. **`auth-service` (Port 8081)**: Manages registration, login, and generates JWT tokens.
3. **`movie-service` (Port 8082)**: Manages movie listings and genres.
4. **`booking-service` (Port 8083)**: Manages ticket booking. Communicates synchronously with `movie-service` to verify movie existence before confirming a booking.

---

## Service Configuration & Port Mapping

| Service Name | Port | Description | Authentication |
| :--- | :--- | :--- | :--- |
| **`api-gateway`** | `8080` | Public Entrypoint & Router | N/A |
| **`auth-service`** | `8081` | Handles User Signup/Login | Public |
| **`movie-service`** | `8082` | Movie Catalog System | **Secured** (Requires Gateway JWT Validation) |
| **`booking-service`**| `8083` | Booking Processing | **Secured** (Requires Gateway JWT Validation) |

---

## Centralized Authentication & JWT Propagation

### 1. Gateway JWT Filter
The `api-gateway` includes an `AuthenticationFilter` applied to `/movies/**` and `/booking/**`.
- It extracts the `Authorization` header (`Bearer <token>`).
- Validates the token's signature using the shared secret key.
- Extracts user claims (`email`, `roles`).
- Mutates the downstream request by injecting headers:
  - `X-User-Email`: Enforces downstream user identity.
  - `X-User-Role`: Enforces downstream user authorization.

### 2. Downstream Security Trust
Internal microservices (`movie-service` and `booking-service`) rely on these headers instead of repeating token parsing. This ensures stateless, high-performance security.

---

## Inter-Service Communication

In `booking-service`, when a ticket is created:
1. It reads the `X-User-Email` header injected by the Gateway.
2. It makes a synchronous HTTP request to `movie-service` using **`RestTemplate`**:
   `GET http://localhost:8082/movies/{movieId}`
3. If `movie-service` returns `404 Not Found`, the booking fails with a `400 Bad Request` ("Movie not found with ID X").
4. If it returns `200 OK`, the booking is confirmed (`CONFIRMED`).

---

## Steps to Run the Services

Ensure you have **Java 17** installed. Open four terminal windows and run each service:

### 1. Run Auth Service (Port 8081)
```bash
cd auth-service
./mvnw spring-boot:run
```

### 2. Run Movie Service (Port 8082)
```bash
cd movie-service
./mvnw spring-boot:run
```

### 3. Run Booking Service (Port 8083)
```bash
cd booking-service
./mvnw spring-boot:run
```

### 4. Run API Gateway (Port 8080)
```bash
cd api-gateway
./mvnw spring-boot:run
```

---

## Testing the Endpoints via Gateway (Postman / Curl)

### 1. Register a User (Public Route)
- **Method**: `POST`
- **URL**: `http://localhost:8080/auth/register`
- **Payload**:
```json
{
  "name": "Anurag",
  "email": "anurag@example.com",
  "password": "securepassword",
  "role": "USER"
}
```

### 2. Login User to Receive JWT (Public Route)
- **Method**: `POST`
- **URL**: `http://localhost:8080/auth/login`
- **Payload**:
```json
{
  "email": "anurag@example.com",
  "password": "securepassword"
}
```
*Copy the returned `token` from the response.*

### 3. Fetch Movies Catalog (Protected Route - Gateway Validated)
- **Method**: `GET`
- **URL**: `http://localhost:8080/movies`
- **Headers**:
  - `Authorization`: `Bearer <paste_jwt_token_here>`

### 4. Create a Booking (Protected Route - Gateway Validated + Inter-Service Comm)
- **Method**: `POST`
- **URL**: `http://localhost:8080/booking`
- **Headers**:
  - `Authorization`: `Bearer <paste_jwt_token_here>`
- **Payload (Valid Movie ID: 1, 2, or 3)**:
```json
{
  "movieId": 1,
  "showTime": "18:00"
}
```
- **Response**: Returns `201 Created` with booking details confirming the movie title ("Inception").

- **Payload (Invalid Movie ID: 999)**:
```json
{
  "movieId": 999,
  "showTime": "18:00"
}
```
- **Response**: Returns `400 Bad Request` ("Booking failed: Movie not found with ID 999").
