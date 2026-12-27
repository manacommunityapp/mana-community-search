package com.manacommunity.search.controller;

import com.manacommunity.search.dto.SearchResponse;
import com.manacommunity.search.service.SearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Unauthenticated public discovery API backing Mana Explore and search-engine indexing.
 * Strictly returns {@code SearchVisibility.PUBLIC} entries only.
 */
@Tag(name = "Public Explore", description = "Unauthenticated public discovery across activities, schools, products, and services")
@RestController
@RequestMapping("/api/public/v1/explore")
@RequiredArgsConstructor
public class PublicExploreController {

    private final SearchService searchService;

    @Operation(summary = "Search public listings across Mana Explore")
    @GetMapping
    public ResponseEntity<SearchResponse> explore(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String area,
            @RequestParam(required = false) List<String> type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int clampedSize = Math.min(Math.max(size, 1), 50);
        return ResponseEntity.ok(searchService.explorePublic(q, city, area, type, Math.max(page, 0), clampedSize));
    }

    @Operation(summary = "Autocomplete prefix suggestions for public listings")
    @GetMapping("/suggestions")
    public ResponseEntity<List<String>> suggestions(
            @RequestParam String q,
            @RequestParam(defaultValue = "8") int limit) {
        return ResponseEntity.ok(searchService.publicSuggestions(q, limit));
    }

    @Operation(summary = "Browse nearby public listings filtered by city, area, and category type")
    @GetMapping("/nearby")
    public ResponseEntity<SearchResponse> nearby(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String area,
            @RequestParam(required = false) List<String> type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int clampedSize = Math.min(Math.max(size, 1), 50);
        return ResponseEntity.ok(searchService.explorePublic(null, city, area, type, Math.max(page, 0), clampedSize));
    }
}
