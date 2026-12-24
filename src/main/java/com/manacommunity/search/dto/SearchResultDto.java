package com.manacommunity.search.dto;

import java.util.List;
import java.util.Map;

/**
 * Single ranked search hit.
 */
public record SearchResultDto(
        String id,
        Long communityId,
        String module,
        String title,
        String subtitle,
        String description,
        String imageUrl,
        List<String> tags,
        String deepLinkType,
        String deepLinkId,
        double rank,
        Map<String, Object> metadata
) {}
