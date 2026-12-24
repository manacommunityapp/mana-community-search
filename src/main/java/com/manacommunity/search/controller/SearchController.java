package com.manacommunity.search.controller;

import com.manacommunity.common.security.TenantAccessGuard;
import com.manacommunity.common.user.security.UserPrincipal;
import com.manacommunity.search.domain.SearchModule;
import com.manacommunity.search.dto.SearchResponse;
import com.manacommunity.search.dto.SearchableItem;
import com.manacommunity.search.service.SearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Unified Search &amp; Discovery REST controller.
 */
@Tag(name = "Search & Discovery", description = "Full-text search, autocomplete, and inter-community discovery")
@RestController
@RequestMapping({"/api/search", "/api/v1/search", "/api/v2/search", "/api/v3/search"})
@RequiredArgsConstructor
public class SearchController {

    private final SearchService searchService;

    @Operation(summary = "Search within the caller's active community")
    @GetMapping
    public ResponseEntity<SearchResponse> search(
            @RequestParam String q,
            @RequestParam(required = false) List<String> modules,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {
        if (q == null || q.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        Long communityId = TenantAccessGuard.ownCommunityId(principal);
        int clampedSize = Math.min(Math.max(size, 1), 50);
        return ResponseEntity.ok(searchService.searchCommunity(communityId, q, modules, Math.max(page, 0), clampedSize));
    }

    @Operation(summary = "Discover public items across all communities (inter-community discovery)")
    @GetMapping("/discover")
    public ResponseEntity<SearchResponse> discover(
            @RequestParam String q,
            @RequestParam(required = false) List<String> modules,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (q == null || q.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        int clampedSize = Math.min(Math.max(size, 1), 50);
        return ResponseEntity.ok(searchService.discoverPublic(q, modules, Math.max(page, 0), clampedSize));
    }

    @Operation(summary = "Autocomplete prefix suggestions within the active community")
    @GetMapping("/suggestions")
    public ResponseEntity<List<String>> suggestions(
            @RequestParam String q,
            @RequestParam(defaultValue = "8") int limit,
            @AuthenticationPrincipal UserPrincipal principal) {
        Long communityId = TenantAccessGuard.ownCommunityId(principal);
        return ResponseEntity.ok(searchService.suggestions(communityId, q, limit));
    }

    @Operation(summary = "Get active indexed module counts for community discovery")
    @GetMapping("/trending")
    public ResponseEntity<Map<String, Long>> trending(
            @AuthenticationPrincipal UserPrincipal principal) {
        Long communityId = TenantAccessGuard.ownCommunityId(principal);
        return ResponseEntity.ok(searchService.discoveryBreakdown(communityId));
    }

    @Operation(summary = "Index or update a searchable entity in the caller's community")
    @PostMapping("/index")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'COMMUNITY_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> indexItem(
            @Valid @RequestBody SearchableItem item,
            @AuthenticationPrincipal UserPrincipal principal) {
        Long communityId = TenantAccessGuard.ownCommunityId(principal);
        searchService.index(communityId, item);
        return ResponseEntity.accepted().build();
    }

    @Operation(summary = "Batch index items in the caller's community")
    @PostMapping("/index/batch")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'COMMUNITY_ADMIN', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> indexBatch(
            @Valid @RequestBody List<SearchableItem> items,
            @AuthenticationPrincipal UserPrincipal principal) {
        Long communityId = TenantAccessGuard.ownCommunityId(principal);
        int count = searchService.indexBatch(communityId, items);
        return ResponseEntity.accepted().body(Map.of("indexed", count, "communityId", communityId));
    }

    @Operation(summary = "Deactivate or remove an indexed entity")
    @DeleteMapping("/index/{module}/{entityId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'COMMUNITY_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> deleteIndexItem(
            @PathVariable SearchModule module,
            @PathVariable String entityId,
            @RequestParam(defaultValue = "false") boolean hard,
            @AuthenticationPrincipal UserPrincipal principal) {
        Long communityId = TenantAccessGuard.ownCommunityId(principal);
        if (hard) {
            searchService.remove(communityId, module, entityId);
        } else {
            searchService.deactivate(communityId, module, entityId);
        }
        return ResponseEntity.noContent().build();
    }
}
