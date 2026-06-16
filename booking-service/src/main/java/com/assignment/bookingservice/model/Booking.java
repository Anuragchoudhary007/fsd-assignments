package com.assignment.bookingservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Booking {
    private Long id;
    private String movieId;
    private String movieTitle;
    private String userEmail;
    private String showTime;
    private String status; // e.g. CONFIRMED, FAILED
}
