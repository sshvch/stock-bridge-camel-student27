package course.stock;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

final class Inventory {
    private static final String SCHEMA = """
            CREATE TABLE IF NOT EXISTS warehouse_parts (
                code text PRIMARY KEY, name text NOT NULL, description text NOT NULL,
                type text NOT NULL, status text NOT NULL, price text NOT NULL,
                quantity integer NOT NULL, updated_at text NOT NULL
            )
            """;
    private static final String UPSERT = """
            INSERT INTO warehouse_parts (code, name, description, type, status, price, quantity, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (code) DO UPDATE SET
                name = EXCLUDED.name, description = EXCLUDED.description, type = EXCLUDED.type,
                status = EXCLUDED.status, price = EXCLUDED.price, quantity = EXCLUDED.quantity,
                updated_at = EXCLUDED.updated_at
            """;
    private static final String SELECT = """
            SELECT code, name, description, type, status, price, quantity, updated_at
            FROM warehouse_parts ORDER BY code COLLATE "C"
            """;
    private final String url;
    private final String username;
    private final String password;

    Inventory(String url, String username, String password) {
        this.url = url;
        this.username = username;
        this.password = password;
    }

    void save(List<Part> parts) throws SQLException {
        try (Connection db = open()) {
            db.setAutoCommit(false);
            try (var insert = db.prepareStatement(UPSERT)) {
                for (Part part : parts.stream().sorted(Comparator.comparing(Part::spareCode)).toList()) {
                    insert.setString(1, part.spareCode());
                    insert.setString(2, part.spareName());
                    insert.setString(3, part.spareDescription());
                    insert.setString(4, part.spareType());
                    insert.setString(5, part.spareStatus());
                    insert.setString(6, part.price());
                    insert.setInt(7, part.quantity());
                    insert.setString(8, part.updatedAt());
                    insert.addBatch();
                }
                insert.executeBatch();
                db.commit();
            } catch (SQLException failure) {
                try {
                    db.rollback();
                } catch (SQLException rollbackError) {
                    failure.addSuppressed(rollbackError);
                }
                throw failure;
            }
        }
    }

    List<Part> read() throws SQLException {
        var parts = new ArrayList<Part>();
        try (Connection db = open(); var select = db.prepareStatement(SELECT); var rows = select.executeQuery()) {
            while (rows.next()) {
                parts.add(new Part(rows.getString(1), rows.getString(2), rows.getString(3), rows.getString(4),
                        rows.getString(5), rows.getString(6), rows.getInt(7), rows.getString(8)));
            }
        }
        return parts;
    }

    private Connection open() throws SQLException {
        Connection connection = DriverManager.getConnection(url, username, password);
        try (var statement = connection.createStatement()) {
            statement.execute(SCHEMA);
        } catch (SQLException failure) {
            try {
                connection.close();
            } catch (SQLException closeError) {
                failure.addSuppressed(closeError);
            }
            throw failure;
        }
        return connection;
    }

    static String writeReport(Path path, List<Part> parts) throws IOException {
        if (parts.isEmpty()) throw new IllegalStateException("История пуста. Сначала выполни collect.");
        Path output = path.toAbsolutePath();
        Files.createDirectories(output.getParent());
        String csv = csv(parts);
        Path temporary = output.resolveSibling(".warehouse-" + UUID.randomUUID() + ".tmp");
        try {
            Files.writeString(temporary, csv, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
            try {
                Files.move(temporary, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, output, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
        return csv;
    }

    static String csv(List<Part> parts) {
        var output = new StringBuilder();
        for (Part part : parts) {
            output.append(String.join(";", part.fields().stream().map(Inventory::escape).toList())).append('\n');
        }
        return output.toString();
    }

    private static String escape(String text) {
        if (text.indexOf(';') < 0 && text.indexOf('"') < 0 && text.indexOf('\n') < 0 && text.indexOf('\r') < 0) {
            return text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }
}
