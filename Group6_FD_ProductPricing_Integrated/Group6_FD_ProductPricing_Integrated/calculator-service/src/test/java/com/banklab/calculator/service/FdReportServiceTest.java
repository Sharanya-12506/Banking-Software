package com.banklab.calculator.service;

import com.banklab.calculator.TestSettings;
import com.banklab.calculator.config.CalculatorProperties;
import com.banklab.calculator.dto.FdCalculationResponse;
import com.banklab.calculator.dto.ReportResult;
import com.banklab.calculator.exception.CalculationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lab L11: the Python script writes the CSV row; Java runs it. */
class FdReportServiceTest {

    @TempDir
    Path tempDir;

    private FdReportService reports(String outputDir) {
        CalculatorProperties base = TestSettings.local("REQUEST");
        CalculatorProperties props = new CalculatorProperties(base.rates(), base.jwt(), base.categories(),
                base.customer(), base.devAuth(), base.product(),
                new CalculatorProperties.Report("python", "scripts/generate_fd_report.py", outputDir));
        return new FdReportService(props, new ObjectMapper());
    }

    private static FdCalculationResponse alice() {
        return new FdCalculationResponse(new BigDecimal("100000"), 12, "MONTHS", "SIMPLE", null, "SIMPLE",
                null, new BigDecimal("6.50"), List.of("SENIOR", "EMPLOYEE"),
                java.util.Map.of("SENIOR", new BigDecimal("1.00"), "EMPLOYEE", new BigDecimal("1.00")),
                new BigDecimal("2.00"), null, false,
                new BigDecimal("8.50"), new BigDecimal("8500.00"), new BigDecimal("108500.00"), null,
                LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), "INR", "LOCAL");
    }

    @Test
    void appending_writes_the_lab_csv_header_and_row() throws Exception {
        FdReportService service = reports(tempDir.toString());
        ReportResult result = service.append("alice123", alice());

        assertEquals("fd_report_alice123.csv", result.fileName());
        assertEquals("alice123,100000,12M,6.5,2.0,8.5,108500,INR", result.csvRow());
        assertEquals(1, result.rowsInFile());

        List<String> lines = Files.readAllLines(tempDir.resolve("fd_report_alice123.csv"));
        assertEquals("Username,Principal,Term,BaseRate,CategoryAddOn,FinalRate,Maturity,Currency", lines.get(0));
        assertEquals("alice123,100000,12M,6.5,2.0,8.5,108500,INR", lines.get(1));
    }

    @Test
    void a_dinar_row_keeps_its_third_decimal_and_its_currency() {
        FdCalculationResponse kwd = new FdCalculationResponse(new BigDecimal("1000.125"), 12, "MONTHS", "SIMPLE", null,
                "SIMPLE", "FD-KWD", new BigDecimal("3.25"), List.of(), java.util.Map.of(), new BigDecimal("0.00"),
                new BigDecimal("5.00"), false, new BigDecimal("3.25"), new BigDecimal("32.504"),
                new BigDecimal("1032.629"), null, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), "KWD",
                "PRODUCT:FD-KWD");
        ReportResult result = reports(tempDir.toString()).append("alice123", kwd);
        assertEquals("alice123,1000.125,12M,3.25,0.0,3.25,1032.629,KWD", result.csvRow());
    }

    @Test
    void a_report_from_before_the_currency_column_gets_it_added() throws Exception {
        Files.write(tempDir.resolve("fd_report_alice123.csv"), List.of(
                "Username,Principal,Term,BaseRate,CategoryAddOn,FinalRate,Maturity",
                "alice123,50000,6M,6.5,0.0,6.5,51625"));
        ReportResult result = reports(tempDir.toString()).append("alice123", alice());

        assertEquals(2, result.rowsInFile());
        List<String> lines = Files.readAllLines(tempDir.resolve("fd_report_alice123.csv"));
        assertEquals("Username,Principal,Term,BaseRate,CategoryAddOn,FinalRate,Maturity,Currency", lines.get(0));
        assertEquals("alice123,50000,6M,6.5,0.0,6.5,51625,INR", lines.get(1));
        assertEquals("alice123,100000,12M,6.5,2.0,8.5,108500,INR", lines.get(2));
    }

    @Test
    void download_of_a_missing_report_says_so() {
        FdReportService service = reports(tempDir.resolve("empty").toString());
        CalculationException ex = assertThrows(CalculationException.class, () -> service.download("nobody"));
        assertEquals("NO_REPORT", ex.getCode());
        assertTrue(ex.getMessage().contains("Calculate first"));
    }
}
