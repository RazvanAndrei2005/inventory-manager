package com.inventory.manager.util;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.Collectors;

/**
 * Utility for building RFC-4180 compliant CSV output with OWASP formula-injection neutralization.
 */
public final class CsvExportUtil {

    public static final int DEFAULT_BATCH_SIZE = 500;
    public static final int DEFAULT_MAX_ROWS = 10_000;

    private CsvExportUtil() {
    }

    public static <T> String exportBatched(
            List<String> headers,
            IntFunction<Page<T>> pageLoader,
            Function<T, List<Object>> rowMapper) {
        return exportBatched(headers, DEFAULT_MAX_ROWS, pageLoader, rowMapper);
    }

    public static <T> String exportBatched(
            List<String> headers,
            int maxRows,
            IntFunction<Page<T>> pageLoader,
            Function<T, List<Object>> rowMapper) {
        StringBuilder sb = new StringBuilder();
        appendHeader(sb, headers);
        int exported = 0;
        int pageIndex = 0;
        while (exported < maxRows) {
            Page<T> page = pageLoader.apply(pageIndex++);
            for (T item : page.getContent()) {
                if (exported >= maxRows) {
                    break;
                }
                appendRow(sb, rowMapper.apply(item));
                exported++;
            }
            if (!page.hasNext()) {
                break;
            }
        }
        return sb.toString();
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
