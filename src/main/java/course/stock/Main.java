package course.stock;

import java.nio.file.Path;
import java.util.Set;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.impl.DefaultCamelContext;

public final class Main {
    private static final Set<String> COMMANDS = Set.of("collect", "submit");

    public static void main(String[] args) {
        if (args.length != 1 || !COMMANDS.contains(args[0])) {
            System.err.println("Укажи команду collect или submit.");
            System.exit(2);
        }
        try {
            System.out.println(run(args[0]));
        } catch (Exception error) {
            Throwable cause = error.getCause() == null ? error : error.getCause();
            System.err.println("Ошибка: " + cause.getMessage());
            System.exit(1);
        }
    }

    private static Object run(String command) throws Exception {
        String demoPeriod = setting("WAREHOUSE_DEMO_PERIOD", "");
        try (DemoServer demo = demoPeriod.isBlank() ? null : new DemoServer(demoPeriod)) {
            String base = demo == null ? setting("WAREHOUSE_API_URL", "http://212.237.218.162:8080") : demo.baseUrl();
            String username = demo == null ? required("WAREHOUSE_API_USER") : "demo";
            String password = demo == null ? required("WAREHOUSE_API_PASSWORD") : "demo";
            Path report = Path.of(setting("WAREHOUSE_REPORT_PATH", "reports/warehouse.csv"));
            var inventory = new Inventory(
                    setting("WAREHOUSE_JDBC_URL", "jdbc:postgresql://localhost:5432/warehouse"),
                    setting("WAREHOUSE_DB_USER", "warehouse"),
                    required("WAREHOUSE_DB_PASSWORD"));

            var camel = new DefaultCamelContext();
            var requests = camel.createProducerTemplate();
            var api = new CourseApi(requests, base, username, password);
            camel.addRoutes(new RouteBuilder() {
                @Override public void configure() {
                    errorHandler(noErrorHandler());
                    from("direct:collect").routeId("collect-parts")
                        .process(exchange -> {
                            var parts = api.readParts();
                            inventory.save(parts);
                            var stored = inventory.read();
                            Inventory.writeReport(report, stored);
                            exchange.getMessage().setBody("Получено из CMS: %d. В истории: %d. CSV: %s"
                                    .formatted(parts.size(), stored.size(), report));
                        });
                    from("direct:submit").routeId("submit-report")
                        .process(exchange -> {
                            var stored = inventory.read();
                            String csv = Inventory.writeReport(report, stored);
                            exchange.getMessage().setBody(api.submit(csv));
                        });
                }
            });
            try {
                camel.start();
                requests.start();
                return requests.requestBody("direct:" + command, "", String.class);
            } finally {
                try {
                    requests.stop();
                } finally {
                    camel.stop();
                }
            }
        }
    }

    private static String setting(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String required(String name) {
        String value = setting(name, "");
        if (value.isBlank()) throw new IllegalArgumentException("Заполни " + name + " в локальных настройках.");
        return value;
    }
}
