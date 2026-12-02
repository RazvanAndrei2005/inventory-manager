package com.inventory.manager.util;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CsvExportUtilTest {

    @Test
    void exportBatched_iteratesPagesAndEnforcesMaxRows() {
        String csv = CsvExportUtil.exportBatched(
                List.of("ID", "Code"),
                3,
                page -> {
                    if (page == 0) {
                        return new PageImpl<>(List.of("A", "B"), PageRequest.of(0, 2), 4);
                    }
                    return new PageImpl<>(List.of("C", "D"), PageRequest.of(1, 2), 4);
                },
                code -> List.of(1, code)
        );

        assertThat(csv).isEqualTo(
                "ID,Code\r\n" +
                "1,A\r\n" +
                "1,B\r\n" +
                "1,C\r\n"
        );
    }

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
