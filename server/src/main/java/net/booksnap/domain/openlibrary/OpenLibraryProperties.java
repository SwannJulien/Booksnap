package net.booksnap.domain.openlibrary;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("booksnap.open-library")
public record OpenLibraryProperties(URI url, Duration timeout) {
}
