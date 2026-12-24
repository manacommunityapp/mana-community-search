package com.manacommunity.search;

import com.manacommunity.common.exception.GlobalExceptionHandler;
import com.manacommunity.common.security.JwtKeyStore;
import com.manacommunity.common.security.JwtTokenProvider;
import com.manacommunity.common.security.RestAccessDeniedHandler;
import com.manacommunity.common.security.RestAuthenticationEntryPoint;
import com.manacommunity.common.util.SecurityErrorWriter;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Import;

/**
 * Mana Community Search &amp; Discovery Service.
 *
 * <p>Provides independently scalable full-text indexing, faceted search,
 * autocomplete suggestions, and public inter-community discovery.
 */
@SpringBootApplication
@EnableCaching
@ConfigurationPropertiesScan
@Import({
        GlobalExceptionHandler.class,
        JwtKeyStore.class,
        JwtTokenProvider.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        SecurityErrorWriter.class
})
public class SearchServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(SearchServiceApplication.class, args);
    }
}
