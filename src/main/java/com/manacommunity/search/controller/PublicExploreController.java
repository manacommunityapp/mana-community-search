package com.manacommunity.search.controller;

import com.manacommunity.search.domain.SearchIndex;
import com.manacommunity.search.dto.SearchResponse;
import com.manacommunity.search.dto.SearchResultDto;
import com.manacommunity.search.service.SearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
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

    @Value("${explore.public.base-url:https://manacommunity.app}")
    private String publicBaseUrl;

    private static final int MAX_SITEMAP_URLS = 50_000;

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

    @Operation(summary = "Browse nearby public listings filtered by city, area, geo-radius, and category type")
    @GetMapping("/nearby")
    public ResponseEntity<SearchResponse> nearby(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String area,
            @RequestParam(required = false) List<String> type,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lng,
            @RequestParam(required = false) Double radiusKm,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int clampedSize = Math.min(Math.max(size, 1), 50);
        return ResponseEntity.ok(searchService.explorePublicGeo(null, city, area, type, lat, lng, radiusKm, Math.max(page, 0), clampedSize));
    }

    @Operation(summary = "List active PUBLIC listing counts grouped by category module")
    @GetMapping("/categories")
    public ResponseEntity<java.util.Map<String, Long>> categories() {
        return ResponseEntity.ok(searchService.publicCategoryCounts());
    }

    @Operation(summary = "Get a single PUBLIC listing detail (404 if missing or non-public)")
    @GetMapping("/listings/{id}")
    public ResponseEntity<SearchResultDto> getPublicListing(@PathVariable Long id) {
        return searchService.findPublicById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @Operation(summary = "Dynamic XML sitemap containing strictly PUBLIC discovery URLs")
    @GetMapping(value = "/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> sitemap() {
        String base = publicBaseUrl.endsWith("/")
                ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1)
                : publicBaseUrl;
        StringBuilder xml = new StringBuilder(1024);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        appendUrl(xml, base + "/explore", null);
        appendUrl(xml, base + "/explore/hyderabad", null);

        List<SearchIndex> items = searchService.listPublicActive();
        int count = 2;
        for (SearchIndex item : items) {
            if (count >= MAX_SITEMAP_URLS) break;
            String lastmod = item.getUpdatedAt() != null
                    ? DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC).format(item.getUpdatedAt())
                    : null;
            appendUrl(xml, base + "/explore/listing/" + item.getId(), lastmod);
            count++;
        }
        xml.append("</urlset>\n");
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_XML).body(xml.toString());
    }

    private static void appendUrl(StringBuilder xml, String loc, String lastmod) {
        xml.append("  <url><loc>").append(escapeXml(loc)).append("</loc>");
        if (lastmod != null) {
            xml.append("<lastmod>").append(escapeXml(lastmod)).append("</lastmod>");
        }
        xml.append("</url>\n");
    }

    private static String escapeXml(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
