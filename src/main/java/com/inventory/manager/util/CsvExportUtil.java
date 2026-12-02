package com.inventory.manager.util;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Utility for building RFC-4180 compliant CSV output with OWASP formula-injection neutralization.
 */
public final class CsvExportUtil {

    private CsvExportUtil() {
    }

    public static String toCsv(List<String> headers, List<List<Object>> rows) {
        StringBuilder sb = new StringBuilder();
        appendHeader(sb, headers);
        for (List<Object> row : rows) {
            appendRow(sb, row);
        }
        return sb.toString();
    }

    public static void appendHeader(StringBuilder sb, List<String> headers) {
        appendRow(sb, headers.stream().map(h -> (Object) h).toList());
    }

    public static void appendRow(StringBuilder sb, List<Object> values) {
        sb.append(formatRow(values)).append("\r\n");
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
        // Prevent CSV formula injection in spreadsheet apps (including tab/CR and whitespace-prefixed formulas)
        if (!(value instanceof Number) && !raw.isEmpty() && startsWithFormulaTrigger(raw)) {
            raw = "'" + raw;
        }
        boolean needsQuotes = raw.contains(",") || raw.contains("\"") || raw.contains("\n") || raw.contains("\r");
        if (!needsQuotes) {
            return raw;
        }
        return "\"" + raw.replace("\"", "\"\"") + "\"";
    }

    private static boolean startsWithFormulaTrigger(String raw) {
        char first = raw.charAt(0);
        if (first == '\t' || first == '\r') {
            return true;
        }
        String trimmed = raw.stripLeading();
        if (trimmed.isEmpty()) {
            return false;
        }
        char lead = trimmed.charAt(0);
        return lead == '=' || lead == '+' || lead == '-' || lead == '@';
    }
}
