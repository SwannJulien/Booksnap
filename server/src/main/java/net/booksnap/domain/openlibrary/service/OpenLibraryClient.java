package net.booksnap.domain.openlibrary.service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.util.Map;
import java.util.Optional;

import net.booksnap.domain.openlibrary.OpenLibraryProperties;
import net.booksnap.exception.openlibrary.OpenLibraryUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class OpenLibraryClient {

    private static final ParameterizedTypeReference<Map<String, OpenLibraryEdition>> BOOKS_ANSWER =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient restClient;
    private final URI baseUrl;
    private final int maxCoverBytes;

    public OpenLibraryClient(RestClient.Builder builder,
                             OpenLibraryProperties properties,
                             @Value("${booksnap.cover.max-size-bytes:2097152}") int maxCoverBytes) {
        // The JDK client follows no redirect by default, and every real cover URL redirects
        // to archive.org.
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.timeout())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.timeout());

        this.restClient = builder
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.USER_AGENT, "BookSnap")
                .build();
        this.baseUrl = properties.url();
        this.maxCoverBytes = maxCoverBytes;
    }

    public Optional<OpenLibraryEdition> findByIsbn(String isbn) {
        URI uri = UriComponentsBuilder.fromUri(baseUrl)
                .path("/api/books")
                .queryParam("bibkeys", "ISBN:" + isbn)
                .queryParam("jscmd", "data")
                .queryParam("format", "json")
                .build()
                .toUri();
        try {
            Map<String, OpenLibraryEdition> answer = restClient.get()
                    .uri(uri)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(BOOKS_ANSWER);
            return answer == null ? Optional.empty() : answer.values().stream().findFirst();
        } catch (RestClientException e) {
            throw new OpenLibraryUnavailableException(e);
        }
    }

    /**
     * Reads at most one byte past the cover size limit: enough for the caller to refuse an
     * oversized image without ever holding an unbounded one in memory.
     */
    public Optional<CoverImage> fetchCover(URI coverUrl) {
        try {
            return restClient.get()
                    .uri(coverUrl)
                    .exchange((request, response) -> {
                        if (response.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                            return Optional.<CoverImage>empty();
                        }
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            throw new RestClientException("Cover answered " + response.getStatusCode());
                        }
                        MediaType contentType = response.getHeaders().getContentType();
                        return Optional.of(new CoverImage(
                                readBounded(response.getBody()),
                                contentType == null ? null : contentType.toString()));
                    });
        } catch (RestClientException e) {
            throw new OpenLibraryUnavailableException(e);
        }
    }

    private byte[] readBounded(InputStream body) throws IOException {
        try (body) {
            return body.readNBytes(maxCoverBytes + 1);
        }
    }
}
