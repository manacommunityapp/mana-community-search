package com.manacommunity.search.dto;

import java.util.List;
import java.util.Map;

/**
 * Paginated search response with per-module facet counts.
 */
public record SearchResponse(
        List<SearchResultDto> results,
        Map<String, Long> facets,
        long total,
        int page,
        int size
) {}
