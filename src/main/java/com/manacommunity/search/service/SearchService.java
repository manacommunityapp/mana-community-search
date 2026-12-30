package com.manacommunity.search.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manacommunity.search.domain.SearchIndex;
import com.manacommunity.search.domain.SearchModule;
import com.manacommunity.search.domain.SearchVisibility;
import com.manacommunity.search.dto.SearchResponse;
import com.manacommunity.search.dto.SearchResultDto;
import com.manacommunity.search.dto.SearchableItem;
import com.manacommunity.search.repository.SearchIndexRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Full-text search, indexing, autocomplete suggestions, and inter-community public discovery.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SearchService {

    private static final List<SearchVisibility> COMMUNITY_VISIBILITIES =
            List.of(SearchVisibility.PUBLIC, SearchVisibility.COMMUNITY);

    private static final Set<String> EXCLUDED_PUBLIC_STATUSES = Set.of(
            "DRAFT", "UNPUBLISHED", "PRIVATE", "INVITE_ONLY", "MEMBERS_ONLY",
            "COMMUNITY", "ARCHIVED", "EXPIRED", "CANCELLED", "HIDDEN", "SUSPENDED"
    );

    private final SearchIndexRepository searchIndexRepository;
    private final ObjectMapper objectMapper;

    @Value("${search.engine:postgres}")
    private String searchEngine;

    @Transactional
    public SearchIndex index(Long communityId, SearchableItem item) {
        SearchIndex existing = searchIndexRepository
                .findByCommunityIdAndModuleAndEntityId(communityId, item.module(), item.entityId())
                .orElse(null);

        String tagsText = item.tags() != null
                ? item.tags().stream().filter(t -> t != null && !t.isBlank()).collect(Collectors.joining(","))
                : null;
        String metadataJson = toJson(item.metadata());
        SearchVisibility visibility = item.visibility() != null ? item.visibility() : SearchVisibility.COMMUNITY;

        if (existing != null) {
            existing.setTitle(item.title());
            existing.setSubtitle(item.subtitle());
            existing.setDescription(item.description());
            existing.setTags(tagsText);
            existing.setImageUrl(item.imageUrl());
            existing.setDeepLinkType(item.deepLinkType());
            existing.setDeepLinkId(item.deepLinkId());
            existing.setVisibility(visibility);
            existing.setOwnerUserId(item.ownerUserId());
            existing.setMetadata(metadataJson);
            existing.setActive(true);
            existing.setUpdatedAt(Instant.now());
            return searchIndexRepository.save(existing);
        }

        SearchIndex created = SearchIndex.builder()
                .communityId(communityId)
                .module(item.module())
                .entityId(item.entityId())
                .title(item.title())
                .subtitle(item.subtitle())
                .description(item.description())
                .tags(tagsText)
                .imageUrl(item.imageUrl())
                .deepLinkType(item.deepLinkType())
                .deepLinkId(item.deepLinkId())
                .visibility(visibility)
                .ownerUserId(item.ownerUserId())
                .metadata(metadataJson)
                .build();
        return searchIndexRepository.save(created);
    }

    @Transactional
    public int indexBatch(Long communityId, List<SearchableItem> items) {
        if (items == null || items.isEmpty()) return 0;
        for (SearchableItem item : items) {
            index(communityId, item);
        }
        return items.size();
    }

    @Transactional
    public void deactivate(Long communityId, SearchModule module, String entityId) {
        searchIndexRepository
                .findByCommunityIdAndModuleAndEntityId(communityId, module, entityId)
                .ifPresent(si -> {
                    si.setActive(false);
                    si.setUpdatedAt(Instant.now());
                    searchIndexRepository.save(si);
                });
    }

    @Transactional
    public void remove(Long communityId, SearchModule module, String entityId) {
        searchIndexRepository.deleteByCommunityIdAndModuleAndEntityId(communityId, module, entityId);
    }

    @Transactional(readOnly = true)
    public SearchResponse searchCommunity(Long communityId, String query, List<String> modules, int page, int size) {
        String cleanQuery = query.trim();
        if ("postgres".equalsIgnoreCase(searchEngine)) {
            int offset = page * size;
            String modulesFilter = (modules == null || modules.isEmpty()) ? null : String.join(",", modules);
            List<SearchResultDto> results = searchIndexRepository
                    .searchFts(communityId, cleanQuery, modulesFilter, size, offset)
                    .stream().map(this::mapRow).toList();
            Map<String, Long> facets = toFacetMap(searchIndexRepository.countFacets(communityId, cleanQuery));
            long total = facets.values().stream().mapToLong(Long::longValue).sum();
            return new SearchResponse(results, facets, total, page, size);
        }

        List<SearchIndex> candidates = searchIndexRepository.findByCommunityIdAndActiveTrueAndVisibilityIn(
                communityId, COMMUNITY_VISIBILITIES);
        return executePortableSearch(candidates, cleanQuery, modules, page, size);
    }

    /**
     * Searches across all communities for items marked {@code PUBLIC} visibility.
     */
    @Transactional(readOnly = true)
    public SearchResponse discoverPublic(String query, List<String> modules, int page, int size) {
        String cleanQuery = query.trim();
        Instant now = Instant.now();
        if ("postgres".equalsIgnoreCase(searchEngine)) {
            int offset = page * size;
            String modulesFilter = (modules == null || modules.isEmpty()) ? null : String.join(",", modules);
            List<SearchResultDto> results = searchIndexRepository
                    .searchPublicFts(cleanQuery, modulesFilter, size, offset)
                    .stream()
                    .map(this::mapRow)
                    .filter(dto -> isMetadataPubliclyDiscoverable(dto.metadata(), now))
                    .toList();
            Map<String, Long> facets = toFacetMap(searchIndexRepository.countPublicFacets(cleanQuery));
            long total = facets.values().stream().mapToLong(Long::longValue).sum();
            return new SearchResponse(results, facets, total, page, size);
        }

        List<SearchIndex> candidates = searchIndexRepository.findByActiveTrueAndVisibility(SearchVisibility.PUBLIC)
                .stream()
                .filter(si -> isPubliclyDiscoverable(si, now))
                .toList();
        return executePortableSearch(candidates, cleanQuery, modules, page, size);
    }

    @Transactional(readOnly = true)
    public List<String> suggestions(Long communityId, String prefix, int limit) {
        if (prefix == null || prefix.isBlank()) return List.of();
        int clamped = Math.min(Math.max(limit, 1), 20);
        return searchIndexRepository.findTitleSuggestions(
                        communityId, COMMUNITY_VISIBILITIES, prefix.trim(), PageRequest.of(0, clamped))
                .stream()
                .distinct()
                .toList();
    }

    /**
     * Unauthenticated explore across strictly {@code PUBLIC} records with optional
     * city/area/module filtering. Never exposes {@code COMMUNITY} or private items.
     */
    @Transactional(readOnly = true)
    public SearchResponse explorePublic(
            String query, String city, String area, List<String> modules, int page, int size) {
        return explorePublicGeo(query, city, area, modules, null, null, null, page, size);
    }

    /**
     * Geo-aware public discovery supporting optional Haversine radius filtering when
     * {@code lat} and {@code lng} are supplied alongside explicit {@code city}/{@code area} columns.
     */
    @Transactional(readOnly = true)
    public SearchResponse explorePublicGeo(
            String query, String city, String area, List<String> modules,
            Double lat, Double lng, Double radiusKm, int page, int size) {
        Instant now = Instant.now();
        List<SearchIndex> candidates = searchIndexRepository.findByActiveTrueAndVisibility(SearchVisibility.PUBLIC);
        String cleanQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String cleanCity = city == null ? "" : city.trim().toLowerCase(Locale.ROOT);
        String cleanArea = area == null ? "" : area.trim().toLowerCase(Locale.ROOT);
        boolean useRadius = lat != null && lng != null;
        double maxRadiusKm = (radiusKm == null || radiusKm <= 0) ? 15.0 : Math.min(radiusKm, 200.0);
        Set<String> moduleFilter = modules == null || modules.isEmpty()
                ? Set.of()
                : modules.stream().filter(m -> m != null && !m.isBlank())
                        .map(m -> m.trim().toUpperCase(Locale.ROOT))
                        .collect(Collectors.toSet());

        List<SearchResultDto> matched = new ArrayList<>();
        Map<String, Long> facets = new TreeMap<>();
        String[] tokens = cleanQuery.isEmpty() ? new String[0] : cleanQuery.split("\\s+");

        for (SearchIndex si : candidates) {
            if (!isPubliclyDiscoverable(si, now)) continue;
            if (!cleanCity.isEmpty() && !matchesLocation(si, cleanCity, true)) continue;
            if (!cleanArea.isEmpty() && !matchesLocation(si, cleanArea, false)) continue;
            double distanceScore = 0.0;
            if (useRadius) {
                if (si.getLatitude() == null || si.getLongitude() == null) continue;
                double km = haversineKm(lat, lng, si.getLatitude().doubleValue(), si.getLongitude().doubleValue());
                if (km > maxRadiusKm) continue;
                distanceScore = Math.max(0.0, (maxRadiusKm - km) / maxRadiusKm);
            }
            double score = tokens.length == 0 ? 1.0 + distanceScore : scoreCandidate(si, cleanQuery, tokens) + distanceScore;
            if (tokens.length > 0 && score <= distanceScore) continue;
            String mod = si.getModule().name();
            facets.merge(mod, 1L, Long::sum);
            if (!moduleFilter.isEmpty() && !moduleFilter.contains(mod)) continue;
            matched.add(toDto(si, score));
        }

        matched.sort(Comparator.comparingDouble(SearchResultDto::rank).reversed()
                .thenComparing(SearchResultDto::title));
        long total = moduleFilter.isEmpty()
                ? facets.values().stream().mapToLong(Long::longValue).sum()
                : matched.size();
        int from = Math.min(page * size, matched.size());
        int to = Math.min(from + size, matched.size());
        return new SearchResponse(matched.subList(from, to), facets, total, page, size);
    }

    @Transactional(readOnly = true)
    public List<String> publicSuggestions(String prefix, int limit) {
        if (prefix == null || prefix.isBlank()) return List.of();
        int clamped = Math.min(Math.max(limit, 1), 20);
        String cleanPrefix = prefix.trim().toLowerCase(Locale.ROOT);
        Instant now = Instant.now();
        return searchIndexRepository.findByActiveTrueAndVisibility(SearchVisibility.PUBLIC).stream()
                .filter(si -> isPubliclyDiscoverable(si, now))
                .sorted(Comparator.comparing(SearchIndex::getUpdatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(SearchIndex::getTitle)
                .filter(t -> t != null && t.toLowerCase(Locale.ROOT).startsWith(cleanPrefix))
                .distinct()
                .limit(clamped)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<SearchResultDto> findPublicById(Long id) {
        if (id == null) return Optional.empty();
        Instant now = Instant.now();
        return searchIndexRepository.findByIdAndActiveTrueAndVisibility(id, SearchVisibility.PUBLIC)
                .filter(si -> isPubliclyDiscoverable(si, now))
                .map(si -> toDto(si, 1.0));
    }

    @Transactional(readOnly = true)
    public List<SearchIndex> listPublicActive() {
        Instant now = Instant.now();
        return searchIndexRepository.findByActiveTrueAndVisibility(SearchVisibility.PUBLIC).stream()
                .filter(si -> isPubliclyDiscoverable(si, now))
                .toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Long> publicCategoryCounts() {
        Instant now = Instant.now();
        return searchIndexRepository.findByActiveTrueAndVisibility(SearchVisibility.PUBLIC).stream()
                .filter(si -> isPubliclyDiscoverable(si, now))
                .collect(Collectors.groupingBy(si -> si.getModule().name(), TreeMap::new, Collectors.counting()));
    }

    private boolean isPubliclyDiscoverable(SearchIndex si, Instant now) {
        if (si == null || !si.isActive() || si.getVisibility() != SearchVisibility.PUBLIC) {
            return false;
        }
        return isMetadataPubliclyDiscoverable(parseJson(si.getMetadata()), now);
    }

    private boolean isMetadataPubliclyDiscoverable(Map<String, Object> meta, Instant now) {
        if (meta == null || meta.isEmpty()) {
            return true;
        }
        Object published = meta.get("published");
        if (Boolean.FALSE.equals(published) || (published instanceof String s && "false".equalsIgnoreCase(s.trim()))) {
            return false;
        }
        for (String key : List.of("status", "publicationStatus", "visibility")) {
            Object raw = meta.get(key);
            if (raw != null) {
                String upper = String.valueOf(raw).trim().toUpperCase(Locale.ROOT);
                if (EXCLUDED_PUBLIC_STATUSES.contains(upper)) {
                    return false;
                }
            }
        }
        for (String key : List.of("expiresAt", "endDate", "validUntil", "expiryDate")) {
            Instant expiry = parseExpiryInstant(meta.get(key));
            if (expiry != null && !expiry.isAfter(now)) {
                return false;
            }
        }
        return true;
    }

    private static Instant parseExpiryInstant(Object raw) {
        if (raw == null) return null;
        String value = String.valueOf(raw).trim();
        if (value.isEmpty()) return null;
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignored) {
            try {
                return LocalDate.parse(value).plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
            } catch (DateTimeParseException ignoredAgain) {
                return null;
            }
        }
    }

    private boolean matchesLocation(SearchIndex si, String termLower, boolean isCity) {
        String explicit = isCity ? si.getCity() : si.getArea();
        if (explicit != null && !explicit.isBlank()) {
            return explicit.toLowerCase(Locale.ROOT).contains(termLower);
        }
        return safeLower(si.getSubtitle()).contains(termLower)
                || safeLower(si.getDescription()).contains(termLower)
                || safeLower(si.getTags()).contains(termLower)
                || safeLower(si.getMetadata()).contains(termLower);
    }

    private static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    @Transactional(readOnly = true)
    public Map<String, Long> discoveryBreakdown(Long communityId) {
        List<SearchIndex> items = searchIndexRepository.findByCommunityIdAndActiveTrueAndVisibilityIn(
                communityId, COMMUNITY_VISIBILITIES);
        return items.stream()
                .collect(Collectors.groupingBy(si -> si.getModule().name(), TreeMap::new, Collectors.counting()));
    }

    private SearchResponse executePortableSearch(
            List<SearchIndex> candidates, String query, List<String> modules, int page, int size) {
        String lower = query.toLowerCase(Locale.ROOT);
        String[] tokens = lower.split("\\s+");
        Set<String> moduleFilter = modules == null || modules.isEmpty()
                ? Set.of()
                : modules.stream().map(m -> m.toUpperCase(Locale.ROOT)).collect(Collectors.toSet());

        List<SearchResultDto> allMatched = new ArrayList<>();
        Map<String, Long> facets = new TreeMap<>();

        for (SearchIndex si : candidates) {
            double score = scoreCandidate(si, lower, tokens);
            if (score <= 0) continue;
            String mod = si.getModule().name();
            facets.merge(mod, 1L, Long::sum);
            if (!moduleFilter.isEmpty() && !moduleFilter.contains(mod)) continue;
            allMatched.add(toDto(si, score));
        }

        allMatched.sort(Comparator.comparingDouble(SearchResultDto::rank).reversed()
                .thenComparing(SearchResultDto::title));

        long total = moduleFilter.isEmpty()
                ? facets.values().stream().mapToLong(Long::longValue).sum()
                : allMatched.size();
        int from = Math.min(page * size, allMatched.size());
        int to = Math.min(from + size, allMatched.size());
        return new SearchResponse(allMatched.subList(from, to), facets, total, page, size);
    }

    private double scoreCandidate(SearchIndex si, String fullQuery, String[] tokens) {
        String title = safeLower(si.getTitle());
        String subtitle = safeLower(si.getSubtitle());
        String tags = safeLower(si.getTags());
        String description = safeLower(si.getDescription());

        double score = 0.0;
        for (String token : tokens) {
            if (token.isBlank()) continue;
            boolean hit = false;
            if (title.contains(token)) { score += 3.0; hit = true; }
            if (subtitle.contains(token)) { score += 2.0; hit = true; }
            if (tags.contains(token)) { score += 2.0; hit = true; }
            if (description.contains(token)) { score += 1.0; hit = true; }
            if (!hit) return 0.0;
        }
        if (title.startsWith(fullQuery)) score += 2.0;
        return score;
    }

    private static String safeLower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    private SearchResultDto toDto(SearchIndex si, double rank) {
        List<String> tags = (si.getTags() == null || si.getTags().isBlank())
                ? List.of()
                : Arrays.asList(si.getTags().split(","));
        return new SearchResultDto(
                String.valueOf(si.getId()),
                si.getCommunityId(),
                si.getModule().name(),
                si.getTitle(),
                si.getSubtitle(),
                si.getDescription(),
                si.getImageUrl(),
                tags,
                si.getDeepLinkType(),
                si.getDeepLinkId(),
                rank,
                parseJson(si.getMetadata())
        );
    }

    private SearchResultDto mapRow(Object[] row) {
        String tagsStr = row[7] != null ? (String) row[7] : "";
        List<String> tags = tagsStr.isBlank() ? List.of() : Arrays.asList(tagsStr.split(","));
        String metadataStr = row[13] != null ? (String) row[13] : "{}";
        double rank = row[17] != null ? ((Number) row[17]).doubleValue() : 0.0;
        return new SearchResultDto(
                String.valueOf(row[0]),
                row[1] != null ? ((Number) row[1]).longValue() : null,
                (String) row[2],
                (String) row[4],
                (String) row[5],
                (String) row[6],
                (String) row[8],
                tags,
                (String) row[9],
                (String) row[10],
                rank,
                parseJson(metadataStr)
        );
    }

    private Map<String, Long> toFacetMap(List<Object[]> rows) {
        Map<String, Long> facets = new TreeMap<>();
        for (Object[] row : rows) {
            facets.put(String.valueOf(row[0]), ((Number) row[1]).longValue());
        }
        return facets;
    }

    private String toJson(Map<String, Object> map) {
        if (map == null || map.isEmpty()) return "{}";
        try {
            return objectMapper.writeValueAsString(map);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJson(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }
}
