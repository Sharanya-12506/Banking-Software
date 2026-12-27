package com.banklab.fdservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import com.banklab.fdservice.entity.FdAccount;
import com.banklab.fdservice.repository.FdAccountRepository;
import com.banklab.fdservice.service.ReportService.PortfolioLine;
import com.banklab.fdservice.service.ReportService.ProductSummary;

/** Lab L21: the summary totals and the CSV layout. */
class ReportServiceTest {

    private static FdAccount fd(String acct, String cust, String prd, String sts, String bal, String accrued, LocalDate open) {
        FdAccount a = new FdAccount();
        a.setAcctNum(acct);
        a.setCustId(cust);
        a.setPrdCode(prd);
        a.setSts(sts);
        a.setCcyCd("INR");
        a.setPrincipalBal(new BigDecimal(bal));
        a.setAccruedIntAmt(new BigDecimal(accrued));
        a.setOpenDt(open);
        a.setMatDt(open.plusYears(1));
        return a;
    }

    @Test
    void summary_counts_every_status_but_totals_only_active_accounts() {
        FdAccountRepository repo = Mockito.mock(FdAccountRepository.class);
        Mockito.when(repo.findAllForReport()).thenReturn(List.of(
                fd("FD1", "C1", "FDLAB1", "ACTIVE", "10000.00", "100.50", LocalDate.of(2026, 1, 1)),
                fd("FD2", "C2", "FDLAB1", "ACTIVE", "5000.00", "20.00", LocalDate.of(2026, 2, 1)),
                fd("FD3", "C3", "FDLAB1", "MATURED_CLOSED", "7000.00", "0.00", LocalDate.of(2025, 1, 1)),
                fd("FD4", "C4", "RD001", "ACTIVE", "2000.00", "5.00", LocalDate.of(2026, 3, 1))));
        ReportService service = new ReportService(repo);

        List<ProductSummary> rows = service.fdSummary();

        assertEquals(2, rows.size());
        ProductSummary lab = rows.get(0);
        assertEquals("FDLAB1", lab.productCode());
        assertEquals(3, lab.totalAccounts());
        assertEquals(2, lab.activeAccounts());
        assertEquals(new BigDecimal("15000.00"), lab.activePrincipal());
        assertEquals(new BigDecimal("120.50"), lab.activeAccruedInterest());
    }

    @Test
    void summary_csv_has_the_header_and_one_row_per_product() {
        ReportService service = new ReportService(Mockito.mock(FdAccountRepository.class));
        String csv = service.summaryCsv(List.of(
                new ProductSummary("FDLAB1", 3, 2, new BigDecimal("15000.00"), new BigDecimal("120.50"))));

        assertEquals(ReportService.SUMMARY_CSV_HEADER + "\n" + "FDLAB1,3,2,15000.00,120.50\n", csv);
    }

    @Test
    void portfolio_csv_lists_each_line_with_dates() {
        ReportService service = new ReportService(Mockito.mock(FdAccountRepository.class));
        String csv = service.portfolioCsv(List.of(new PortfolioLine("FD001000005", "FDLAB1", "INR", "ACTIVE",
                new BigDecimal("25000.00"), new BigDecimal("312.40"), LocalDate.of(2026, 10, 1), LocalDate.of(2027, 10, 1))));

        assertEquals(ReportService.PORTFOLIO_CSV_HEADER + "\n"
                + "FD001000005,FDLAB1,INR,ACTIVE,25000.00,312.40,2026-10-01,2027-10-01\n", csv);
    }
}
