package com.assignment.bookingservice.controller;

import com.assignment.bookingservice.dto.BookingRequest;
import com.assignment.bookingservice.dto.MovieDto;
import com.assignment.bookingservice.model.Booking;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

@RestController
@RequestMapping("/booking")
public class BookingController {

    private final RestTemplate restTemplate;
    private final String movieServiceUrl;
    private final List<Booking> bookings = new ArrayList<>();
    private final AtomicLong idCounter = new AtomicLong(1L);

    public BookingController(
            RestTemplate restTemplate,
            @Value("${application.movie-service.url}") String movieServiceUrl
    ) {
        this.restTemplate = restTemplate;
        this.movieServiceUrl = movieServiceUrl;
    }

    @PostMapping
    public ResponseEntity<?> createBooking(
            @RequestBody BookingRequest request,
            @RequestHeader(value = "X-User-Email", required = false) String userEmail
    ) {
        if (userEmail == null) {
            userEmail = "anonymous@example.com"; // Fallback for local bypass/direct testing
        }

        try {
            // Synchronous inter-service communication to verify movie exists
            ResponseEntity<MovieDto> movieResponse = restTemplate.getForEntity(
                    movieServiceUrl + "/" + request.getMovieId(),
                    MovieDto.class
            );

            if (movieResponse.getStatusCode() == HttpStatus.OK && movieResponse.getBody() != null) {
                MovieDto movie = movieResponse.getBody();
                
                Booking booking = Booking.builder()
                        .id(idCounter.getAndIncrement())
                        .movieId(movie.getId())
                        .movieTitle(movie.getTitle())
                        .userEmail(userEmail)
                        .showTime(request.getShowTime())
                        .status("CONFIRMED")
                        .build();

                bookings.add(booking);
                return ResponseEntity.status(HttpStatus.CREATED).body(booking);
            }
        } catch (HttpClientErrorException.NotFound ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body("Booking failed: Movie not found with ID " + request.getMovieId());
        } catch (Exception ex) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Booking failed: Error contacting movie-service: " + ex.getMessage());
        }

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Booking failed: Invalid state");
    }

    @GetMapping
    public ResponseEntity<List<Booking>> getBookings() {
        return ResponseEntity.ok(bookings);
    }
}
