package com.assignment.bookingservice.controller;

import com.assignment.bookingservice.dto.LockRequest;
import com.assignment.bookingservice.dto.ConfirmRequest;
import com.assignment.bookingservice.exception.ResourceNotFoundException;
import com.assignment.bookingservice.exception.SeatAlreadyBookedException;
import com.assignment.bookingservice.model.Booking;
import com.assignment.bookingservice.model.Show;
import com.assignment.bookingservice.model.ShowSeat;
import com.assignment.bookingservice.repository.BookingRepository;
import com.assignment.bookingservice.repository.ShowRepository;
import com.assignment.bookingservice.repository.ShowSeatRepository;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/booking")
public class BookingController {

    private final BookingRepository bookingRepository;
    private final ShowRepository showRepository;
    private final ShowSeatRepository showSeatRepository;
    private final MongoTemplate mongoTemplate;

    public BookingController(
            BookingRepository bookingRepository,
            ShowRepository showRepository,
            ShowSeatRepository showSeatRepository,
            MongoTemplate mongoTemplate
    ) {
        this.bookingRepository = bookingRepository;
        this.showRepository = showRepository;
        this.showSeatRepository = showSeatRepository;
        this.mongoTemplate = mongoTemplate;
    }

    private String getCurrentUserEmail() {
        Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return principal != null ? principal.toString() : "anonymous@example.com";
    }

    @PostMapping("/lock")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Booking> lockSeats(@RequestBody LockRequest request) {
        String userEmail = getCurrentUserEmail();
        Show show = showRepository.findById(request.getShowId())
                .orElseThrow(() -> new ResourceNotFoundException("Show not found with id: " + request.getShowId()));

        List<String> lockedSeatIds = new ArrayList<>();
        double totalPrice = 0.0;

        try {
            for (String seatId : request.getSeatIds()) {
                String showSeatId = request.getShowId() + "_" + seatId;

                // Atomic search & update for locking:
                // Seat must be AVAILABLE, or LOCKED with expired timeout, or LOCKED by the same user
                Query query = new Query(Criteria.where("_id").is(showSeatId)
                        .orOperator(
                                Criteria.where("status").is("AVAILABLE"),
                                Criteria.where("status").is("LOCKED").and("lockedUntil").lt(LocalDateTime.now()),
                                Criteria.where("status").is("LOCKED").and("userEmail").is(userEmail)
                        ));

                Update update = new Update()
                        .set("status", "LOCKED")
                        .set("lockedUntil", LocalDateTime.now().plusMinutes(5))
                        .set("userEmail", userEmail);

                ShowSeat showSeat = mongoTemplate.findAndModify(
                        query,
                        update,
                        FindAndModifyOptions.options().returnNew(true),
                        ShowSeat.class
                );

                if (showSeat == null) {
                    throw new SeatAlreadyBookedException("Seat " + seatId + " is currently locked or booked by another user.");
                }

                lockedSeatIds.add(seatId);
                totalPrice += showSeat.getPrice();
            }
        } catch (Exception ex) {
            // Rollback locked seats back to AVAILABLE
            for (String seatId : lockedSeatIds) {
                String showSeatId = request.getShowId() + "_" + seatId;
                Query rollbackQuery = new Query(Criteria.where("_id").is(showSeatId).and("userEmail").is(userEmail));
                Update rollbackUpdate = new Update()
                        .set("status", "AVAILABLE")
                        .set("lockedUntil", null)
                        .set("userEmail", null);
                mongoTemplate.updateFirst(rollbackQuery, rollbackUpdate, ShowSeat.class);
            }
            throw ex;
        }

        Booking booking = Booking.builder()
                .showId(request.getShowId())
                .movieTitle(show.getMovieTitle())
                .userEmail(userEmail)
                .seatIds(request.getSeatIds())
                .totalPrice(totalPrice)
                .status("INITIATED")
                .createdAt(LocalDateTime.now())
                .build();

        return ResponseEntity.status(HttpStatus.CREATED).body(bookingRepository.save(booking));
    }

    @PostMapping("/confirm")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Booking> confirmBooking(@RequestBody ConfirmRequest request) {
        String userEmail = getCurrentUserEmail();
        Booking booking = bookingRepository.findById(request.getBookingId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found with id: " + request.getBookingId()));

        if (!booking.getUserEmail().equals(userEmail)) {
            throw new SeatAlreadyBookedException("Access denied: This booking does not belong to you.");
        }

        if (!"INITIATED".equals(booking.getStatus())) {
            throw new SeatAlreadyBookedException("Booking cannot be confirmed. Current status: " + booking.getStatus());
        }

        List<String> confirmedSeatIds = new ArrayList<>();
        try {
            for (String seatId : booking.getSeatIds()) {
                String showSeatId = booking.getShowId() + "_" + seatId;

                // Atomic search & update for confirming:
                // Seat must currently be LOCKED by this user
                Query query = new Query(Criteria.where("_id").is(showSeatId)
                        .and("status").is("LOCKED")
                        .and("userEmail").is(userEmail));

                Update update = new Update()
                        .set("status", "BOOKED")
                        .set("lockedUntil", null);

                ShowSeat showSeat = mongoTemplate.findAndModify(
                        query,
                        update,
                        FindAndModifyOptions.options().returnNew(true),
                        ShowSeat.class
                );

                if (showSeat == null) {
                    throw new SeatAlreadyBookedException("Seat lock expired or invalidated for seat: " + seatId);
                }
                confirmedSeatIds.add(seatId);
            }
        } catch (Exception ex) {
            // Rollback confirmed seats back to LOCKED state so transaction is clean
            for (String seatId : confirmedSeatIds) {
                String showSeatId = booking.getShowId() + "_" + seatId;
                Query rollbackQuery = new Query(Criteria.where("_id").is(showSeatId).and("status").is("BOOKED"));
                Update rollbackUpdate = new Update()
                        .set("status", "LOCKED")
                        .set("lockedUntil", LocalDateTime.now().plusMinutes(5));
                mongoTemplate.updateFirst(rollbackQuery, rollbackUpdate, ShowSeat.class);
            }
            throw ex;
        }

        booking.setStatus("CONFIRMED");
        return ResponseEntity.ok(bookingRepository.save(booking));
    }

    @PostMapping("/cancel")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Booking> cancelBooking(@RequestBody ConfirmRequest request) {
        String userEmail = getCurrentUserEmail();
        Booking booking = bookingRepository.findById(request.getBookingId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found with id: " + request.getBookingId()));

        if (!booking.getUserEmail().equals(userEmail)) {
            throw new SeatAlreadyBookedException("Access denied: This booking does not belong to you.");
        }

        if ("CANCELLED".equals(booking.getStatus())) {
            return ResponseEntity.ok(booking);
        }

        // Release seats
        for (String seatId : booking.getSeatIds()) {
            String showSeatId = booking.getShowId() + "_" + seatId;
            Query query = new Query(Criteria.where("_id").is(showSeatId));
            Update update = new Update()
                    .set("status", "AVAILABLE")
                    .set("lockedUntil", null)
                    .set("userEmail", null);
            mongoTemplate.updateFirst(query, update, ShowSeat.class);
        }

        booking.setStatus("CANCELLED");
        return ResponseEntity.ok(bookingRepository.save(booking));
    }

    @GetMapping("/show/{showId}/seats")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<ShowSeat>> getSeatsByShow(@PathVariable String showId) {
        showRepository.findById(showId)
                .orElseThrow(() -> new ResourceNotFoundException("Show not found with id: " + showId));
        return ResponseEntity.ok(showSeatRepository.findByShowId(showId));
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<Booking>> getUserBookings() {
        String userEmail = getCurrentUserEmail();
        return ResponseEntity.ok(bookingRepository.findByUserEmail(userEmail));
    }
}
