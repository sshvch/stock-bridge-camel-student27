package course.stock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

final class DemoServer implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final int period;
    private final HttpServer server;
    private final List<Part> source;
    private final List<Part> history;

    DemoServer(String period) throws IOException {
        if (!"1".equals(period) && !"2".equals(period)) {
            throw new IllegalArgumentException("WAREHOUSE_DEMO_PERIOD должен быть 1 или 2.");
        }
        this.period = Integer.parseInt(period);
        var initial = IntStream.rangeClosed(1, 12).mapToObj(index -> part(index, index)).toList();
        var next = new ArrayList<>(initial.subList(2, initial.size()));
        next.add(part(2, 75));
        next.add(part(13, 13));
        source = this.period == 1 ? initial : next;
        var all = new ArrayList<>(source);
        if (this.period == 2) all.add(part(1, 1));
        history = all.stream().sorted(Comparator.comparing(Part::spareCode)).toList();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String route = exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            switch (route) {
                case "GET /cms/spares" -> {
                    if (!"Basic ZGVtbzpkZW1v".equals(auth)) {
                        respond(exchange, 403, Map.of());
                        return;
                    }
                    String query = exchange.getRequestURI().getQuery();
                    var match = java.util.regex.Pattern.compile("page=(\\d+)&size=10").matcher(query == null ? "" : query);
                    if (!match.matches()) {
                        respond(exchange, 400, Map.of("error", "Expected page and size=10"));
                        return;
                    }
                    long offset = 10L * Integer.parseInt(match.group(1));
                    int start = (int) Math.min(source.size(), offset);
                    respond(exchange, 200, source.subList(start, Math.min(start + 10, source.size())));
                }
                case "POST /auth/token" -> {
                    var login = JSON.readTree(exchange.getRequestBody());
                    if (login == null || !"demo".equals(login.path("username").asText())
                            || !"demo".equals(login.path("password").asText())) {
                        respond(exchange, 403, Map.of());
                        return;
                    }
                    respond(exchange, 200, Map.of("token", "local-demo-token"));
                }
                case "POST /report/csv" -> {
                    if (!"Bearer local-demo-token".equals(auth)) {
                        respond(exchange, 403, Map.of());
                        return;
                    }
                    String type = exchange.getRequestHeaders().getFirst("Content-Type");
                    String csv = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    if (type == null || !type.startsWith("text/csv") || !Inventory.csv(history).equals(csv)) {
                        respond(exchange, 422, Map.of("error", "The demo CSV did not match the stored history."));
                        return;
                    }
                    respond(exchange, 200, Map.of("period", period, "reportedParts", history.size(), "demo", true));
                }
                default -> respond(exchange, 404, Map.of());
            }
        }
    }

    private static void respond(HttpExchange exchange, int code, Object data) throws IOException {
        byte[] response = JSON.writeValueAsBytes(data);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(code, response.length);
        exchange.getResponseBody().write(response);
    }

    private static Part part(int id, int quantity) {
        String description = id == 5 ? "Муфта; серия \"А\"\nСо склада" : "Демонстрационная позиция " + id;
        return new Part("DEMO-%02d".formatted(id), "Деталь " + id, description, "CLUTCH", "AVAILABLE",
                "12.50", quantity, "2026-12-03T08:30:00.123456");
    }

    @Override public void close() {
        server.stop(0);
    }
}
