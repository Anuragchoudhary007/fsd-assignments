package com.assignment.movieservice.controller;

import com.assignment.movieservice.model.Movie;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/movies")
public class MovieController {

    private final Map<Long, Movie> movieCatalog = new HashMap<>();

    public MovieController() {
        movieCatalog.put(1L, new Movie(1L, "Inception", "Sci-Fi"));
        movieCatalog.put(2L, new Movie(2L, "The Dark Knight", "Action"));
        movieCatalog.put(3L, new Movie(3L, "Interstellar", "Sci-Fi"));
    }

    @GetMapping
    public ResponseEntity<Collection<Movie>> getAllMovies() {
        return ResponseEntity.ok(movieCatalog.values());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Movie> getMovieById(@PathVariable Long id) {
        Movie movie = movieCatalog.get(id);
        if (movie == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        return ResponseEntity.ok(movie);
    }
}
