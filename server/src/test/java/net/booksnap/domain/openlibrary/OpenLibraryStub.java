package net.booksnap.domain.openlibrary;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stands in for openlibrary.org and covers.openlibrary.org: the Books API
 * ({@code /api/books?bibkeys=ISBN:…&jscmd=data&format=json}) and cover images, both under
 * {@code /b/id/{id}-{S|M|L}.jpg}, which the record's {@code cover} URLs point at, and
 * {@code /b/isbn/{isbn}-{S|M|L}.jpg}. A book without a cover has a 404 there.
 */
public final class OpenLibraryStub {

    public static final String AUTHOR = "Roald Dahl";
    public static final String PUBLISH_DATE = "1988";
    public static final String PUBLISHER = "Puffin";
    public static final int NUMBER_OF_PAGES = 96;

    private static final Pattern COVER_BY_ID = Pattern.compile("^/b/id/(\\d+)-[SML]\\.jpg$");
    private static final Pattern COVER_BY_ISBN = Pattern.compile("^/b/isbn/(\\d+)-[SML]\\.jpg$");

    private record Book(int id, String isbn, String title, byte[] cover) {}

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, Book> books = new ConcurrentHashMap<>();
    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicInteger nextId = new AtomicInteger(1000);
    private volatile boolean unreachable;
    private volatile Duration delay = Duration.ZERO;
    private HttpServer server;

    public static OpenLibraryStub start() {
        OpenLibraryStub stub = new OpenLibraryStub();
        try {
            stub.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        stub.server.createContext("/", stub::handle);
        // A delayed response must not hold up the next request.
        stub.server.setExecutor(Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "open-library-stub");
            thread.setDaemon(true);
            return thread;
        }));
        stub.server.start();
        return stub;
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void reset() {
        books.clear();
        requestCount.set(0);
        unreachable = false;
        delay = Duration.ZERO;
    }

    public void knows(String isbn, String title, byte[] coverOrNull) {
        books.put(isbn, new Book(nextId.getAndIncrement(), isbn, title, coverOrNull));
    }

    /** Every connection is closed without a response. */
    public void unreachable() {
        unreachable = true;
    }

    public void respondAfter(Duration delay) {
        this.delay = delay;
    }

    public int requestCount() {
        return requestCount.get();
    }

    /** A real JPEG, as Open Library serves covers. */
    public static byte[] jpeg() {
        try (var in = OpenLibraryStub.class.getResourceAsStream("/open-library/cover.jpg")) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A decodable JPEG padded past its end-of-image marker to {@code size} bytes. */
    public static byte[] jpegOfSize(int size) {
        return Arrays.copyOf(jpeg(), size);
    }

    /** The ISBN-10 of a 978 ISBN-13, as Open Library lists it beside the ISBN-13. */
    public static String isbn10Of(String isbn13) {
        String body = isbn13.substring(3, 12);
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            sum += (10 - i) * (body.charAt(i) - '0');
        }
        int check = (11 - sum % 11) % 11;
        return body + (check == 10 ? "X" : String.valueOf(check));
    }

    private void handle(HttpExchange exchange) throws IOException {
        requestCount.incrementAndGet();
        try (exchange) {
            if (unreachable) {
                return;
            }
            pause();
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/api/books")) {
                sendBooks(exchange);
            } else {
                sendCover(exchange, path);
            }
        }
    }

    private void pause() {
        if (delay.isZero()) {
            return;
        }
        try {
            Thread.sleep(delay.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void sendBooks(HttpExchange exchange) throws IOException {
        String origin = url();
        Map<String, Object> body = new LinkedHashMap<>();
        for (String bibkey : bibkeys(exchange.getRequestURI().getRawQuery())) {
            Book book = books.get(bibkey.replaceFirst("(?i)^ISBN:", ""));
            if (book != null) {
                body.put(bibkey, record(origin, book));
            }
        }
        byte[] json = objectMapper.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        send(exchange, 200, json);
    }

    private Map<String, Object> record(String origin, Book book) {
        Map<String, Object> identifiers = new LinkedHashMap<>();
        identifiers.put("isbn_10", List.of(isbn10Of(book.isbn())));
        identifiers.put("isbn_13", List.of(book.isbn()));

        Map<String, Object> record = new LinkedHashMap<>();
        record.put("url", origin + "/books/OL" + book.id() + "M");
        record.put("key", "/books/OL" + book.id() + "M");
        record.put("title", book.title());
        record.put("authors", List.of(Map.of("url", origin + "/authors/OL1A", "name", AUTHOR)));
        record.put("number_of_pages", NUMBER_OF_PAGES);
        record.put("identifiers", identifiers);
        record.put("publishers", List.of(Map.of("name", PUBLISHER)));
        record.put("publish_date", PUBLISH_DATE);
        if (book.cover() != null) {
            String prefix = origin + "/b/id/" + book.id();
            record.put("cover", Map.of(
                    "small", prefix + "-S.jpg",
                    "medium", prefix + "-M.jpg",
                    "large", prefix + "-L.jpg"));
        }
        return record;
    }

    private void sendCover(HttpExchange exchange, String path) throws IOException {
        Optional<Book> book = Optional.empty();
        Matcher byId = COVER_BY_ID.matcher(path);
        Matcher byIsbn = COVER_BY_ISBN.matcher(path);
        if (byId.matches()) {
            int id = Integer.parseInt(byId.group(1));
            book = books.values().stream().filter(candidate -> candidate.id() == id).findFirst();
        } else if (byIsbn.matches()) {
            book = Optional.ofNullable(books.get(byIsbn.group(1)));
        }
        byte[] cover = book.map(Book::cover).orElse(null);
        if (cover == null) {
            send(exchange, 404, "Not Found".getBytes(StandardCharsets.UTF_8));
            return;
        }
        exchange.getResponseHeaders().set("Content-Type", "image/jpeg");
        send(exchange, 200, cover);
    }

    private static List<String> bibkeys(String rawQuery) {
        List<String> keys = new ArrayList<>();
        if (rawQuery == null) {
            return keys;
        }
        for (String parameter : rawQuery.split("&")) {
            String[] pair = parameter.split("=", 2);
            if (pair.length == 2 && pair[0].equals("bibkeys")) {
                for (String key : URLDecoder.decode(pair[1], StandardCharsets.UTF_8).split(",")) {
                    if (!key.isBlank()) {
                        keys.add(key.trim());
                    }
                }
            }
        }
        return keys;
    }

    private static void send(HttpExchange exchange, int status, byte[] body) throws IOException {
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
