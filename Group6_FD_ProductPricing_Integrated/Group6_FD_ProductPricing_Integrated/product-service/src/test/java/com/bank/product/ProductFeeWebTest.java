package com.bank.product;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.LocalDate;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The lab-manual fee rows (V12) and the fee list filter the FD service reads premature withdrawal charges with. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProductFeeWebTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;

    private void activeFd(String code, String id, String currency) throws Exception {
        mvc.perform(post("/api/product").with(user("admin").roles("ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"PRODUCT_CODE":"%s","PRODUCT_ID":"%s","PRODUCT_NAME":"Test %s","PRODUCT_TYPE":"FD",
                         "CURRENCY":"%s","MIN_AMOUNT":1000,"MAX_AMOUNT":1000000,"MIN_RATE":5,"MAX_RATE":9,
                         "EFFECTIVE_DATE":"%s","STATUS":"DRAFT"}
                        """.formatted(code, id, code, currency, LocalDate.now()))).andExpect(status().isCreated());
        jdbc.update("UPDATE prd_mstr SET PRDMS_STATUS = 'ACTIVE' WHERE PRDMS_PRODUCT_CODE = ?", code);
    }

    private void runV12() throws Exception {
        Connection connection = DataSourceUtils.getConnection(dataSource);
        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V12__seed_product_fees.sql"));
    }

    private String fee(String id, String column) {
        return jdbc.queryForObject("SELECT CAST(" + column + " AS VARCHAR(40)) FROM prd_fee WHERE PRDFE_FEE_RATE_ID = ?",
                String.class, id);
    }

    @Test
    void v12GivesEveryActiveFdTheLabManualChargesOnceAndOnlyRupeeProductsTheFlatFee() throws Exception {
        activeFd("FDLAB1", "LAB100", "INR");
        activeFd("FDUSD", "USD100", "USD");
        // the FDLAB1 penalty as it is on the live database: GENERAL, only PRDFE_PENALTY_PERCENT set
        jdbc.update("""
                INSERT INTO prd_fee (PRDFE_FEE_RATE_ID,PRDFE_PRODUCT_CODE,PRDFE_CATEGORY_CODE,PRDFE_FEE_TYPE,PRDFE_FEE_NAME,
                 PRDFE_TRIGGER_EVENT,PRDFE_PENALTY_PERCENT,PRDFE_EFFECTIVE_DATE,EFCTV_DT,CRUD_VALUE,USER_ID,WS_ID,PRGM_ID,
                 HOST_TS,LOCAL_TS,ACPT_TS,ACPT_TS_UTC_OFST,UUID)
                VALUES ('FEELABPEN','FDLAB1','GENERAL','PREMATURE_PENALTY','Premature withdrawal penalty',
                 'PREMATURE_WITHDRAWAL',1.0,DATE '2026-01-01',CURRENT_DATE,'I','SYSTEM','API','product-service',
                 CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,RANDOM_UUID())
                """);

        runV12();
        runV12(); // idempotent

        // the existing penalty row is kept (same id), now visible to the fee API and for every customer
        assertEquals("1.000000", fee("FEELABPEN", "PRDFE_FEE_PERCENT"));
        assertEquals(null, fee("FEELABPEN", "PRDFE_CATEGORY_CODE"));
        mvc.perform(get("/api/product-fee").param("PRODUCT_CODE", "fdlab1").param("AS_OF", "2026-10-27")
                        .with(user("fd-service").roles("SERVICE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].FEE_RATE_ID").value("FDLAB1-TDS"))
                .andExpect(jsonPath("$.items[0].FEE_PERCENT").value(10.0))
                .andExpect(jsonPath("$.items[0].TRIGGER_EVENT").value("INTEREST_CREDIT"))
                .andExpect(jsonPath("$.items[1].FEE_RATE_ID").value("FDLAB1-WDC"))
                .andExpect(jsonPath("$.items[1].FEE_TYPE").value("WITHDRAWAL_CHARGE"))
                .andExpect(jsonPath("$.items[1].FEE_AMOUNT").value(200.0))
                .andExpect(jsonPath("$.items[2].FEE_RATE_ID").value("FEELABPEN"))
                .andExpect(jsonPath("$.items[2].FEE_PERCENT").value(1.0))
                .andExpect(jsonPath("$.items[2].CATEGORY_CODE").value(nullValue()));

        // a USD product gets the penalty and TDS but no rupee flat fee
        mvc.perform(get("/api/product-fee").param("PRODUCT_CODE", "FDUSD").with(user("officer").roles("BANK_OFFICER")))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].FEE_RATE_ID").value("FDUSD-PEN"))
                .andExpect(jsonPath("$.items[1].FEE_RATE_ID").value("FDUSD-TDS"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM prd_fee WHERE PRDFE_PRODUCT_CODE = 'FDLAB1'"
                + " AND PRDFE_FEE_TYPE = 'PREMATURE_PENALTY'", Integer.class));
    }

    @Test
    void savingsClosureChargeIsSeededAndTheDateFilterHidesFeesNotYetInEffect() throws Exception {
        var service = user("fd-service").roles("SERVICE");
        mvc.perform(get("/api/product-fee").param("PRODUCT_CODE", "SAV-INR").with(service))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].FEE_TYPE").value("CLOSURE_CHARGE"))
                .andExpect(jsonPath("$.items[0].FEE_AMOUNT").value(500.0))
                .andExpect(jsonPath("$.items[0].TRIGGER_EVENT").value("EARLY_CLOSURE"));
        mvc.perform(get("/api/product-fee").param("PRODUCT_CODE", "SAV-INR").param("AS_OF", "2025-12-31").with(service))
                .andExpect(jsonPath("$.items", hasSize(0)));
        // customers still can't list fees
        mvc.perform(get("/api/product-fee").param("PRODUCT_CODE", "SAV-INR").with(user("c").roles("CUSTOMER")))
                .andExpect(status().isForbidden());
    }
}
