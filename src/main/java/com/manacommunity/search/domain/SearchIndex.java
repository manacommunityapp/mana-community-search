package com.manacommunity.search.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * Indexed entity snapshot used for full-text search and discovery.
 */
@Entity
@Table(name = "search_index", uniqueConstraints = {
        @UniqueConstraint(name = "uq_search_community_module_entity", columnNames = {"community_id", "module", "entity_id"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SearchIndex {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "community_id", nullable = false)
    private Long communityId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 60)
    private SearchModule module;

    @Column(name = "entity_id", nullable = false, length = 100)
    private String entityId;

    @Column(nullable = false, length = 500)
    private String title;

    @Column(length = 500)
    private String subtitle;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(columnDefinition = "TEXT")
    private String tags;

    @Column(name = "image_url", length = 1000)
    private String imageUrl;

    @Column(name = "deep_link_type", nullable = false, length = 60)
    private String deepLinkType;

    @Column(name = "deep_link_id", nullable = false, length = 100)
    private String deepLinkId;

    @Enumerated(EnumType.STRING)
    @Column(length = 30, nullable = false)
    @Builder.Default
    private SearchVisibility visibility = SearchVisibility.COMMUNITY;

    @Column(name = "owner_user_id")
    private Long ownerUserId;

    @Column(length = 100)
    private String city;

    @Column(length = 120)
    private String area;

    @Column(precision = 10, scale = 7)
    private java.math.BigDecimal latitude;

    @Column(precision = 10, scale = 7)
    private java.math.BigDecimal longitude;

    @Column(columnDefinition = "TEXT")
    private String metadata;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private boolean active = true;

    @Column(name = "indexed_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant indexedAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    @Builder.Default
    private Instant updatedAt = Instant.now();
}
