package com.manacommunity.search;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.manacommunity.search.domain.SearchIndex;
import com.manacommunity.search.domain.SearchModule;
import com.manacommunity.search.domain.SearchVisibility;
import com.manacommunity.search.dto.SearchResponse;
import com.manacommunity.search.repository.SearchIndexRepository;
import com.manacommunity.search.service.SearchService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("Public explore geo-column and Haversine radius tests")
class PublicExploreGeoTest {

    @Test
    @DisplayName("explorePublicGeo filters by explicit city/area and Haversine radius km")
    void geoAndRadiusFiltering_worksStrictlyOnPublicItems() {
        SearchIndexRepository repo = mock(SearchIndexRepository.class);
        SearchService service = new SearchService(repo, new ObjectMapper());

        SearchIndex miyapur = SearchIndex.builder()
                .id(1L).communityId(10L).module(SearchModule.SPORTS_EVENT).entityId("s1")
                .title("Miyapur Badminton").city("Hyderabad").area("Miyapur")
                .latitude(new BigDecimal("17.4969")).longitude(new BigDecimal("78.3548"))
                .deepLinkType("SPORTS").deepLinkId("s1")
                .visibility(SearchVisibility.PUBLIC).active(true).build();

        SearchIndex whitefield = SearchIndex.builder()
                .id(2L).communityId(20L).module(SearchModule.SPORTS_EVENT).entityId("s2")
                .title("Whitefield Cricket").city("Bengaluru").area("Whitefield")
                .latitude(new BigDecimal("12.9698")).longitude(new BigDecimal("77.7500"))
                .deepLinkType("SPORTS").deepLinkId("s2")
                .visibility(SearchVisibility.PUBLIC).active(true).build();

        when(repo.findByActiveTrueAndVisibility(SearchVisibility.PUBLIC))
                .thenReturn(List.of(miyapur, whitefield));

        // Explicit city filter
        SearchResponse hyd = service.explorePublicGeo(null, "hyderabad", null, null, null, null, null, 0, 20);
        assertEquals(1, hyd.total());
        assertEquals("Miyapur Badminton", hyd.results().get(0).title());

        // Radius filter centered near Miyapur (10km) includes Miyapur, excludes Bengaluru
        SearchResponse near = service.explorePublicGeo(null, null, null, null, 17.4950, 78.3600, 10.0, 0, 20);
        assertEquals(1, near.total());
        assertEquals("Miyapur Badminton", near.results().get(0).title());
    }
}
