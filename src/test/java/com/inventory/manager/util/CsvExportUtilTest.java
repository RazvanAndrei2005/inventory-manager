package com.inventory.manager.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CsvExportUtilTest {

    @Test
    void toCsv_escapesCommasQuotesNewlinesAndFormulaPrefixes() {
        String csv = CsvExportUtil.toCsv(
                List.of("ID", "Name", "Delta", "Note"),
                List.of(
                        Arrays.asList(1L, "Laptop, Pro \"16\"", -5, null),
                        Arrays.asList(2L, "=SUM(A1:A2)", 10, "line1\nline2"),
                        Arrays.asList(3L, "  @HYPERLINK(\"http://x\")", 1, "\t=cmd|' /C calc'!A0")
                )
        );

        assertThat(csv).isEqualTo(
                "ID,Name,Delta,Note\r\n" +
                "1,\"Laptop, Pro \"\"16\"\"\",-5,\r\n" +
                "2,'=SUM(A1:A2),10,\"line1\nline2\"\r\n" +
                "3,\"'  @HYPERLINK(\"\"http://x\"\")\",1,'\t=cmd|' /C calc'!A0\r\n"
        );
    }
}
