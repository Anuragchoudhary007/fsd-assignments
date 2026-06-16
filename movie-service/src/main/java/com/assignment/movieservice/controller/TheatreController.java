package com.assignment.movieservice.controller;

import com.assignment.movieservice.exception.ResourceNotFoundException;
import com.assignment.movieservice.model.Theatre;
import com.assignment.movieservice.repository.LocationRepository;
import com.assignment.movieservice.repository.TheatreRepository;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/theatres")
public class TheatreController {

    private final TheatreRepository theatreRepository;
    private final LocationRepository locationRepository;

    public TheatreController(TheatreRepository theatreRepository, LocationRepository locationRepository) {
        this.theatreRepository = theatreRepository;
        this.locationRepository = locationRepository;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('THEATRE_OWNER', 'ADMIN')")
    public ResponseEntity<Theatre> createTheatre(@Valid @RequestBody Theatre theatre) {
        if (theatre.getLocationId() != null) {
            locationRepository.findById(theatre.getLocationId())
                    .orElseThrow(() -> new ResourceNotFoundException("Location not found with id: " + theatre.getLocationId()));
        }
        Theatre saved = theatreRepository.save(theatre);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Page<Theatre>> getAllTheatres(
            @RequestParam(required = false) String locationId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "name") String sortBy,
            @RequestParam(defaultValue = "asc") String direction
    ) {
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);

        Page<Theatre> result;
        if (locationId != null && !locationId.trim().isEmpty()) {
            result = theatreRepository.findByLocationId(locationId, pageable);
        } else {
            result = theatreRepository.findAll(pageable);
        }

        return ResponseEntity.ok(result);
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Theatre> getTheatreById(@PathVariable String id) {
        Theatre theatre = theatreRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Theatre not found with id: " + id));
        return ResponseEntity.ok(theatre);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('THEATRE_OWNER', 'ADMIN')")
    public ResponseEntity<Theatre> updateTheatre(@PathVariable String id, @Valid @RequestBody Theatre details) {
        Theatre theatre = theatreRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Theatre not found with id: " + id));

        if (details.getLocationId() != null) {
            locationRepository.findById(details.getLocationId())
                    .orElseThrow(() -> new ResourceNotFoundException("Location not found with id: " + details.getLocationId()));
        }

        theatre.setName(details.getName());
        theatre.setLocationId(details.getLocationId());
        theatre.setAddress(details.getAddress());

        return ResponseEntity.ok(theatreRepository.save(theatre));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('THEATRE_OWNER', 'ADMIN')")
    public ResponseEntity<Void> deleteTheatre(@PathVariable String id) {
        Theatre theatre = theatreRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Theatre not found with id: " + id));
        theatreRepository.delete(theatre);
        return ResponseEntity.noContent().build();
    }
}
