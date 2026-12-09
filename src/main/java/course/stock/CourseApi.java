package course.stock;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.http.HttpComponent;

final class CourseApi {
    private static final int PAGE_SIZE = 10;
    private static final int PAGE_LIMIT = 10_000;
    private static final ObjectMapper JSON = new ObjectMapper();
    private final ProducerTemplate requests;
    private final String base;
    private final String username;
    private final String password;

    CourseApi(ProducerTemplate requests, String base, String username, String password) {
        URI address = URI.create(base);
        if (!("http".equals(address.getScheme()) || "https".equals(address.getScheme()))
                || address.getHost() == null || address.getUserInfo() != null
                || address.getQuery() != null || address.getFragment() != null) {
            throw new IllegalArgumentException("WAREHOUSE_API_URL должен быть адресом HTTP или HTTPS.");
        }
        var http = requests.getCamelContext().getComponent(address.getScheme(), HttpComponent.class);
        http.setUseSystemProperties(true);
        http.setConnectTimeout(10_000);
        http.setResponseTimeout(15_000);
        http.setRedirectHandlingDisabled(true);
        this.requests = requests;
        this.base = base.replaceFirst("/+$", "");
        this.username = username;
        this.password = password;
    }

    List<Part> readParts() throws Exception {
        String basic = "Basic " + Base64.getEncoder().encodeToString((username + ":" + password)
                .getBytes(StandardCharsets.UTF_8));
        List<Part> parts = new ArrayList<>();
        var codes = new HashSet<String>();
        for (int page = 0; page < PAGE_LIMIT; page++) {
            JsonNode batch = JSON.readTree(call("GET", "/cms/spares", "page=" + page + "&size=" + PAGE_SIZE,
                    basic, null, null));
            if (batch == null || !batch.isArray() || batch.size() > PAGE_SIZE) {
                throw new IllegalStateException("CMS вернула неожиданный формат страницы " + page + ".");
            }
            for (var entry : batch) {
                var part = Part.from(entry);
                if (!codes.add(part.spareCode())) throw new IllegalStateException("CMS повторила код детали.");
                parts.add(part);
            }
            if (batch.size() < PAGE_SIZE) {
                if (parts.isEmpty()) throw new IllegalStateException("CMS не вернула ни одной детали.");
                return parts;
            }
        }
        throw new IllegalStateException("CMS не завершила постраничную выдачу.");
    }

    String submit(String csv) throws Exception {
        byte[] login = JSON.writeValueAsBytes(Map.of("username", username, "password", password));
        JsonNode token = JSON.readTree(call("POST", "/auth/token", null, null, "application/json", login));
        String value = token == null ? "" : token.path("token").asText("");
        if (value.isBlank()) throw new IllegalStateException("Сервер не вернул токен отчётности.");
        byte[] response = call("POST", "/report/csv", null, "Bearer " + value, "text/csv",
                csv.getBytes(StandardCharsets.UTF_8));
        JsonNode result = JSON.readTree(response);
        if (result == null || !result.isObject()) {
            throw new IllegalStateException("Сервер принял запрос, но вернул ответ неожиданного формата.");
        }
        return result.toPrettyString();
    }

    private byte[] call(String method, String path, String query, String authorization,
                        String contentType, byte[] payload) {
        var response = requests.request(base + path + "?throwExceptionOnFailure=false", exchange -> {
            var message = exchange.getMessage();
            message.setHeader(Exchange.HTTP_METHOD, method);
            message.setHeader("Accept", "application/json");
            if (query != null) message.setHeader(Exchange.HTTP_QUERY, query);
            if (authorization != null) message.setHeader("Authorization", authorization);
            if (contentType != null) message.setHeader(Exchange.CONTENT_TYPE, contentType);
            if (payload != null) message.setBody(payload);
        });
        if (response.getException() != null) {
            throw new IllegalStateException(method + " " + path + " не ответил.");
        }
        int status = response.getMessage().getHeader(Exchange.HTTP_RESPONSE_CODE, 0, Integer.class);
        if (status < 200 || status >= 300) {
            throw new IllegalStateException(method + " " + path + " вернул HTTP " + status + ".");
        }
        return response.getMessage().getBody(byte[].class);
    }
}
