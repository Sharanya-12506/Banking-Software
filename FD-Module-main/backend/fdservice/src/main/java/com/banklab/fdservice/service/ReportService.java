package com.banklab.fdservice.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banklab.fdservice.entity.FdAccount;
import com.banklab.fdservice.repository.FdAccountRepository;

import lombok.RequiredArgsConstructor;

/**
 * Lab L21: the reporting module. Two reports, both read-only:
 *  - FD summary per product (staff)
 *  - customer portfolio (one customer's own FDs)
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    /** One row of the FD summary: a product's accounts by status and the amounts still held. */
    public record ProductSummary(String productCode, long totalAccounts, long activeAccounts,
            BigDecimal activePrincipal, BigDecimal activeAccruedInterest) {
    }

    /** One row of a customer's portfolio. */
    public record PortfolioLine(String acctNum, String productCode, String currency, String status,
            BigDecimal principal, BigDecimal accruedInterest, LocalDate openDate, LocalDate maturityDate) {
    }

    public static final String SUMMARY_CSV_HEADER =
            "ProductCode,TotalAccounts,ActiveAccounts,ActivePrincipal,ActiveAccruedInterest";
    public static final String PORTFOLIO_CSV_HEADER =
            "AccountNumber,ProductCode,Currency,Status,Principal,AccruedInterest,OpenDate,MaturityDate";

    private final FdAccountRepository accounts;

    @Transactional(readOnly = true)
    public List<ProductSummary> fdSummary() {
        Map<String, List<FdAccount>> byProduct = new TreeMap<>();
        for (FdAccount account : accounts.findAllForReport()) {
            byProduct.computeIfAbsent(account.getPrdCode(), k -> new java.util.ArrayList<>()).add(account);
        }
        return byProduct.entrySet().stream().map(entry -> {
            List<FdAccount> rows = entry.getValue();
            List<FdAccount> active = rows.stream().filter(a -> "ACTIVE".equals(a.getSts())).toList();
            return new ProductSummary(entry.getKey(), rows.size(), active.size(),
                    sum(active.stream().map(FdAccount::getPrincipalBal)),
                    sum(active.stream().map(FdAccount::getAccruedIntAmt)));
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<PortfolioLine> portfolio(String custId) {
        return accounts.findByCustIdOrderByOpenDtDesc(custId).stream()
                .sorted(Comparator.comparing(FdAccount::getOpenDt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(a -> new PortfolioLine(a.getAcctNum(), a.getPrdCode(), a.getCcyCd(), a.getSts(),
                        nz(a.getPrincipalBal()), nz(a.getAccruedIntAmt()), a.getOpenDt(), a.getMatDt()))
                .toList();
    }

    public String summaryCsv(List<ProductSummary> rows) {
        StringBuilder csv = new StringBuilder(SUMMARY_CSV_HEADER).append('\n');
        for (ProductSummary r : rows) {
            csv.append(String.join(",", r.productCode(), String.valueOf(r.totalAccounts()),
                    String.valueOf(r.activeAccounts()), r.activePrincipal().toPlainString(),
                    r.activeAccruedInterest().toPlainString())).append('\n');
        }
        return csv.toString();
    }

    public String portfolioCsv(List<PortfolioLine> rows) {
        StringBuilder csv = new StringBuilder(PORTFOLIO_CSV_HEADER).append('\n');
        for (PortfolioLine r : rows) {
            csv.append(String.join(",", r.acctNum(), r.productCode(), r.currency(), r.status(),
                    r.principal().toPlainString(), r.accruedInterest().toPlainString(),
                    String.valueOf(r.openDate()), String.valueOf(r.maturityDate()))).append('\n');
        }
        return csv.toString();
    }

    private static BigDecimal sum(java.util.stream.Stream<BigDecimal> values) {
        return values.map(ReportService::nz).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
