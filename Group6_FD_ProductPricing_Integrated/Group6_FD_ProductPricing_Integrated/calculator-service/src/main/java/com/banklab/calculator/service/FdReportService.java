package com.banklab.calculator.service;

import com.banklab.calculator.config.CalculatorProperties;
import com.banklab.calculator.dto.FdCalculationResponse;
import com.banklab.calculator.dto.ReportResult;
import com.banklab.calculator.exception.CalculationException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Lab L11: "Report generation through Python script (executed via Spring Boot)".
 * Each calculation is appended as one row to reports/fd_report_<username>.csv by
 * scripts/generate_fd_report.py, which Java starts as a separate process.
 */
@Service
public class FdReportService {

    private final CalculatorProperties.Report config;
    private final ObjectMapper mapper;

    public FdReportService(CalculatorProperties properties, ObjectMapper mapper) {
        this.config = properties.report();
        this.mapper = mapper;
    }

    public ReportResult append(String username, FdCalculationResponse calc) {
        Path output = reportFile(username);
        Path script = Path.of(config.scriptPath()).toAbsolutePath();
        List<String> command = List.of(
                config.pythonCommand(),
                script.toString(),
                "--output", output.toString(),
                "--username", username,
                "--principal", calc.principal().toPlainString(),
                "--term", FdMath.termText(calc.termValue(), calc.termUnit()),
                "--base-rate", calc.baseRate().toPlainString(),
                "--addon", calc.appliedAddOn().toPlainString(),
                "--final-rate", calc.effectiveRate().toPlainString(),
                "--maturity", calc.maturityAmount().toPlainString(),
                "--currency", calc.currencyCode() == null ? "INR" : calc.currencyCode());

        String out;
        int exit;
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            exit = process.waitFor();
        } catch (IOException ex) {
            throw CalculationException.badGateway("REPORT_PYTHON_MISSING",
                    "Could not start Python using the command '" + config.pythonCommand()
                            + "'. Install Python with 'Add to PATH' and restart the calculator.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw CalculationException.badGateway("REPORT_INTERRUPTED", "The report was interrupted. Try again.");
        }

        if (exit != 0) {
            throw new CalculationException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,
                    "REPORT_FAILED", "The report script failed.", List.of(out.strip()));
        }
        String last = out.lines().filter(l -> !l.isBlank()).reduce((a, b) -> b).orElse("{}");
        try {
            JsonNode json = mapper.readTree(last);
            return new ReportResult(output.getFileName().toString(), json.path("row").asText(),
                    json.path("rowsInFile").asInt());
        } catch (IOException ex) {
            throw CalculationException.badGateway("REPORT_BAD_OUTPUT",
                    "The report script returned an unexpected answer: " + last);
        }
    }

    /** The CSV file of one user. */
    public Path reportFile(String username) {
        Path dir = Path.of(config.outputDir()).toAbsolutePath();
        try {
            Files.createDirectories(dir);
        } catch (IOException ex) {
            throw CalculationException.badGateway("REPORT_FOLDER", "Cannot create the report folder " + dir);
        }
        String safe = username.replaceAll("[^A-Za-z0-9_.-]", "_");
        return dir.resolve("fd_report_" + safe + ".csv");
    }

    public byte[] download(String username) {
        Path file = reportFile(username);
        if (!Files.exists(file)) {
            throw CalculationException.notFound("NO_REPORT",
                    "No report yet. Calculate first, then click 'Add to report'.");
        }
        try {
            return Files.readAllBytes(file);
        } catch (IOException ex) {
            throw CalculationException.badGateway("REPORT_READ", "Cannot read the report file.");
        }
    }
}
