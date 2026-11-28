package com.inventory.manager.util;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Utility for building RFC-4180 compliant CSV output.
 */
public final class CsvExportUtil {

    private CsvExportUtil() {
    }

    public static String toCsv(List<String> headers, List<List<Object>> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(formatRow(headers.stream().map(h -> (Object) h).toList())).append("\r\n");
        for (List<Object> row : rows) {
            sb.append(formatRow(row)).append("\r\n");
        }
        return sb.toString();
    }

    private static String formatRow(List<Object> values) {
        return values.stream()
                .map(CsvExportUtil::escapeCell)
                .collect(Collectors.joining(","));
    }

    static String escapeCell(Object value) {
        if (value == null) {
            return "";
        }
        String raw = String.valueOf(value);
        // Prevent CSV formula injection in spreadsheet apps for non-numeric text values
        if (!(value instanceof Number) && !raw.isEmpty()) {
            char first = raw.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@') {
                raw = "'" + raw;
            }
        }
        boolean needsQuotes = raw.contains(",") || raw.contains("\"") || raw.contains("\n") || raw.contains("\r");
        if (!needsQuotes) {
            return raw;
        }
        return "\"" + raw.replace("\"", "\"\"") + "\"";
    }
}
