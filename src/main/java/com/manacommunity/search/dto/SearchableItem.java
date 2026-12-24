package com.manacommunity.search.dto;

import com.manacommunity.search.domain.SearchModule;
import com.manacommunity.search.domain.SearchVisibility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

/**
 * Payload used to index or update a searchable item.
 */
public record SearchableItem(
        Long communityId,
        @NotNull SearchModule module,
        @NotBlank String entityId,
        @NotBlank String title,
        String subtitle,
        String description,
        List<String> tags,
        String imageUrl,
        @NotBlank String deepLinkType,
        @NotBlank String deepLinkId,
        SearchVisibility visibility,
        Long ownerUserId,
        Map<String, Object> metadata
) {}
