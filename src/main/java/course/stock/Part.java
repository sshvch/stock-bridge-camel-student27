package course.stock;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

record Part(String spareCode, String spareName, String spareDescription, String spareType,
            String spareStatus, String price, int quantity, String updatedAt) {
    static Part from(JsonNode node) {
        var quantity = node.path("quantity");
        if (!quantity.isIntegralNumber() || !quantity.canConvertToInt()) {
            throw new IllegalArgumentException("Поле quantity должно быть целым числом.");
        }
        String code = text(node, "spareCode");
        if (code.isBlank()) throw new IllegalArgumentException("CMS вернула пустой spareCode.");
        return new Part(code, text(node, "spareName"), text(node, "spareDescription"),
                text(node, "spareType"), text(node, "spareStatus"), text(node, "price"),
                quantity.intValue(), text(node, "updatedAt"));
    }

    private static String text(JsonNode node, String field) {
        var value = node.path(field);
        if (!value.isTextual()) throw new IllegalArgumentException("Поле " + field + " должно быть строкой.");
        return value.textValue();
    }

    List<String> fields() {
        return List.of(spareCode, spareName, spareDescription, spareType, spareStatus,
                price, Integer.toString(quantity), updatedAt);
    }
}
