package com.manacommunity.search.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.manacommunity.common.model.Community;
import com.manacommunity.common.user.model.AppUser;
import com.manacommunity.common.user.security.UserPrincipal;
import com.manacommunity.search.domain.SearchModule;
import com.manacommunity.search.domain.SearchVisibility;
import com.manacommunity.search.dto.SearchableItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("SearchController integration tests")
class SearchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private UsernamePasswordAuthenticationToken authFor(Long userId, Long communityId, String role) {
        List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role));
        AppUser user = AppUser.builder().id(userId).role(role)
                .community(Community.builder().id(communityId).build()).build();
        UserPrincipal principal = new UserPrincipal(userId, "user" + userId + "@mana.test", null, authorities, user);
        return new UsernamePasswordAuthenticationToken(principal, null, authorities);
    }

    @Test
    @DisplayName("Indexes, searches within community isolation, suggests, and discovers public items")
    void indexSearchAndDiscoverWorkflow() throws Exception {
        SearchableItem communityEvent = new SearchableItem(
                999L, SearchModule.EVENT, "ev-101", "Annual Tennis Open",
                "Clubhouse Courts", "Inter-block tennis tournament",
                List.of("tennis", "sports"), null, "EVENT", "101",
                SearchVisibility.COMMUNITY, 1L, Map.of("fee", 0));

        SearchableItem publicFresh = new SearchableItem(
                999L, SearchModule.FRESH_PRODUCT, "fr-202", "Organic Alphonso Mangoes",
                "Mana Fresh Farm", "Direct harvest box",
                List.of("mangoes", "fresh"), null, "FRESH", "202",
                SearchVisibility.PUBLIC, 1L, Map.of());

        mockMvc.perform(post("/api/v1/search/index")
                        .with(authentication(authFor(10L, 100L, "COMMUNITY_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(communityEvent)))
                .andExpect(status().isAccepted());

        mockMvc.perform(post("/api/v1/search/index")
                        .with(authentication(authFor(20L, 200L, "COMMUNITY_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(publicFresh)))
                .andExpect(status().isAccepted());

        // Community 100 sees its own event
        mockMvc.perform(get("/api/v1/search")
                        .param("q", "Tennis")
                        .with(authentication(authFor(11L, 100L, "RESIDENT"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.results[0].title").value("Annual Tennis Open"));

        // Community 200 does NOT see community 100's COMMUNITY-scoped event
        mockMvc.perform(get("/api/v1/search")
                        .param("q", "Tennis")
                        .with(authentication(authFor(21L, 200L, "RESIDENT"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));

        // Cross-community public discovery finds PUBLIC items from any community
        mockMvc.perform(get("/api/v1/search/discover")
                        .param("q", "Mangoes")
                        .with(authentication(authFor(11L, 100L, "RESIDENT"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.results[0].communityId").value(200));

        // Autocomplete suggestions
        mockMvc.perform(get("/api/v1/search/suggestions")
                        .param("q", "Annual")
                        .with(authentication(authFor(11L, 100L, "RESIDENT"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("Annual Tennis Open"));

        // Unauthenticated public explore exposes ONLY PUBLIC records (never COMMUNITY-scoped)
        String publicExploreJson = mockMvc.perform(get("/api/public/v1/explore").param("q", "Mangoes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.results[0].title").value("Organic Alphonso Mangoes"))
                .andReturn().getResponse().getContentAsString();
        String publicId = objectMapper.readTree(publicExploreJson).path("results").get(0).path("id").asText();

        String communitySearchJson = mockMvc.perform(get("/api/v1/search")
                        .param("q", "Tennis")
                        .with(authentication(authFor(11L, 100L, "RESIDENT"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String communityItemId = objectMapper.readTree(communitySearchJson).path("results").get(0).path("id").asText();

        // Single public listing detail succeeds for PUBLIC and returns 404 for COMMUNITY-scoped
        mockMvc.perform(get("/api/public/v1/explore/listings/" + publicId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Organic Alphonso Mangoes"));

        mockMvc.perform(get("/api/public/v1/explore/listings/" + communityItemId))
                .andExpect(status().isNotFound());

        // Public categories count returns strictly PUBLIC modules (excludes COMMUNITY-only EVENT)
        mockMvc.perform(get("/api/public/v1/explore/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.FRESH_PRODUCT").value(1))
                .andExpect(jsonPath("$.EVENT").doesNotExist());

        // Dynamic XML sitemap lists PUBLIC item URLs and NEVER COMMUNITY-scoped URLs
        mockMvc.perform(get("/api/public/v1/explore/sitemap.xml"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_XML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/explore/listing/" + publicId)))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("/explore/listing/" + communityItemId))));

        mockMvc.perform(get("/api/public/v1/explore").param("q", "Tennis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));

        // Unauthenticated public discover endpoint works
        mockMvc.perform(get("/api/v1/search/discover").param("q", "Mangoes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));

        // Unauthenticated private search remains blocked (401)
        mockMvc.perform(get("/api/v1/search").param("q", "Tennis"))
                .andExpect(status().isUnauthorized());
    }
}
