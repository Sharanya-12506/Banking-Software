package com.bank.product;

import com.bank.product.dto.ProductRateDtos.ProductRateRequest;
import com.bank.product.model.ProductStatus;
import com.bank.product.service.ProductLifecycleService;
import com.bank.product.service.ProductRateService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Staff product management and the public (anonymous) catalogue used by the FD calculator. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProductAccessWebTest {
    @Autowired MockMvc mvc;
    @Autowired ProductRateService rates;
    @Autowired ProductLifecycleService lifecycle;

    private static String draft(String code, String id, String type) {
        return """
                {"PRODUCT_CODE":"%s","PRODUCT_ID":"%s","PRODUCT_NAME":"Test %s","PRODUCT_TYPE":"%s",
                 "CURRENCY":"INR","MIN_AMOUNT":1000,"MAX_AMOUNT":1000000,"MIN_RATE":5,"MAX_RATE":9,
                 "EFFECTIVE_DATE":"%s","STATUS":"DRAFT"}
                """.formatted(code, id, type, type, LocalDate.now());
    }

    @Test
    void bothStaffRolesAddAndRemoveDraftsOfEitherTypeAndOthersCannot() throws Exception {
        mvc.perform(post("/api/product").with(user("officer").roles("BANK_OFFICER"))
                        .contentType(MediaType.APPLICATION_JSON).content(draft("SVTEST", "SVT100", "SAVINGS")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.STATUS").value("DRAFT"));
        mvc.perform(post("/api/product").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(draft("FDTEST", "FDT100", "FD")))
                .andExpect(status().isCreated());

        // no token -> 401, customer -> 403, for both create and delete
        mvc.perform(post("/api/product").contentType(MediaType.APPLICATION_JSON).content(draft("FDANON", "FDA100", "FD")))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/product/SVTEST")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/product/SVTEST").with(user("cust").roles("CUSTOMER"))).andExpect(status().isForbidden());

        mvc.perform(delete("/api/product/SVTEST").with(user("officer").roles("BANK_OFFICER"))).andExpect(status().isNoContent());
        mvc.perform(delete("/api/product/FDTEST").with(user("admin").roles("ADMIN"))).andExpect(status().isNoContent());
        // the legacy controller follows the same staff rule
        mvc.perform(delete("/legacy/api/product/NOPE").with(user("cust").roles("CUSTOMER"))).andExpect(status().isForbidden());
    }

    @Test
    void publicCatalogueShowsOnlyActiveProductsAndActiveOnesAreWithdrawnNotDeleted() throws Exception {
        mvc.perform(post("/api/product").with(user("officer").roles("BANK_OFFICER"))
                .contentType(MediaType.APPLICATION_JSON).content(draft("FDPUB", "FDP100", "FD"))).andExpect(status().isCreated());

        // a draft is invisible to anonymous callers, rows included
        mvc.perform(get("/products").param("limit", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.PRODUCT_CODE=='FDPUB')]").isEmpty());
        mvc.perform(get("/api/product-rate/product/FDPUB")).andExpect(status().isNotFound());
        // ...but staff see it
        mvc.perform(get("/products").param("limit", "500").with(user("officer").roles("BANK_OFFICER")))
                .andExpect(jsonPath("$.items[?(@.PRODUCT_CODE=='FDPUB')]").isNotEmpty());

        // only an admin publishes: an officer is refused, and an admin needs a rate row first; once ACTIVE it is public
        mvc.perform(patch("/api/product/FDPUB/status").param("STATUS", "ACTIVE").with(user("officer").roles("BANK_OFFICER")))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/product/FDPUB/status").param("STATUS", "ACTIVE").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest());
        rates.create(new ProductRateRequest("RATE_FDPUB", "FDPUB", null, 1, 120, null, null,
                new BigDecimal("6.50"), null, null, LocalDate.now(), null), "officer");
        lifecycle.transition("FDPUB", ProductStatus.ACTIVE, "officer", "Rates set");
        mvc.perform(get("/products").param("limit", "500"))
                .andExpect(jsonPath("$.items[?(@.PRODUCT_CODE=='FDPUB')]").isNotEmpty());
        mvc.perform(get("/api/product-rate/product/FDPUB"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].RATE_ID").value("RATE_FDPUB"));

        // an ACTIVE product cannot be hard-deleted; it is withdrawn and drops out of the public catalogue
        mvc.perform(delete("/api/product/FDPUB").with(user("officer").roles("BANK_OFFICER"))).andExpect(status().isConflict());
        mvc.perform(patch("/api/product/FDPUB/status").param("STATUS", "WITHDRAWN").with(user("officer").roles("BANK_OFFICER")))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/product/FDPUB/status").param("STATUS", "WITHDRAWN").param("REMARKS", "Withdrawn")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.STATUS").value("WITHDRAWN"));
        mvc.perform(get("/products").param("limit", "500"))
                .andExpect(jsonPath("$.items[?(@.PRODUCT_CODE=='FDPUB')]").isEmpty());
        mvc.perform(get("/api/product-rate/product/FDPUB")).andExpect(status().isNotFound());
        // other reads stay behind authentication
        mvc.perform(get("/products/FDPUB")).andExpect(status().isUnauthorized());
    }

    @Test
    void productAndRateRowsNeedTheirAmountAndRateLimits() throws Exception {
        mvc.perform(post("/api/product").with(user("admin").roles("ADMIN")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"PRODUCT_CODE":"FD_NOLIM","PRODUCT_ID":"NOLIM1","PRODUCT_NAME":"No limits","PRODUCT_TYPE":"FD",
                                 "CURRENCY":"INR","EFFECTIVE_DATE":"%s","STATUS":"DRAFT"}
                                """.formatted(LocalDate.now())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details", org.hamcrest.Matchers.hasItems(
                        "minAmount: is required", "maxAmount: is required", "minRate: is required", "maxRate: is required")));

        mvc.perform(post("/api/product").with(user("admin").roles("ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content(draft("FD_LIM", "LIM1", "FD"))).andExpect(status().isCreated());
        mvc.perform(post("/api/product-rate").with(user("admin").roles("ADMIN")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"RATE_ID":"RATE_NOLIM","PRODUCT_CODE":"FD_LIM","BASE_RATE":5.25,"EFFECTIVE_DATE":"%s"}
                                """.formatted(LocalDate.now())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details", org.hamcrest.Matchers.hasItems("minAmount: is required", "maxAmount: is required")));
    }

    private static String rateBody(String rateId, String code, int minMonths, int maxMonths) {
        return """
                {"RATE_ID":"%s","PRODUCT_CODE":"%s","MIN_TENURE_MONTHS":%d,"MAX_TENURE_MONTHS":%d,"BASE_RATE":5.25,
                 "MIN_AMOUNT":1000,"MAX_AMOUNT":1000000,"EFFECTIVE_DATE":"%s"}
                """.formatted(rateId, code, minMonths, maxMonths, LocalDate.now());
    }

    @Test
    void customersSeeOnlyTheActiveCatalogueThroughEveryRead() throws Exception {
        mvc.perform(post("/api/product").with(user("officer").roles("BANK_OFFICER"))
                .contentType(MediaType.APPLICATION_JSON).content(draft("FDCAT", "FDC100", "FD"))).andExpect(status().isCreated());
        rates.create(new ProductRateRequest("RATE_FDCAT", "FDCAT", null, 1, 120, null, null,
                new BigDecimal("6.50"), null, null, LocalDate.now(), null), "officer");
        var customer = user("cust").roles("CUSTOMER");

        // list: never a draft, even when the customer asks for one
        mvc.perform(get("/api/product").param("limit", "500").param("STATUS", "DRAFT").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.PRODUCT_CODE=='FDCAT')]").isEmpty());
        // get, rates, one rate, pricing, savings rate: 404 as if it did not exist
        mvc.perform(get("/api/product/FDCAT").with(customer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/product-rate/product/FDCAT").with(customer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/product-rate/RATE_FDCAT").with(customer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/product/FDCAT/pricing").param("AMOUNT", "10000").param("TENURE_MONTHS", "12").with(customer))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/product/FDCAT/savings-rate").with(customer)).andExpect(status().isNotFound());
        // the full lists and the audit trail are staff only
        mvc.perform(get("/api/product-rate").with(customer)).andExpect(status().isForbidden());
        mvc.perform(get("/api/product-fee").with(customer)).andExpect(status().isForbidden());
        mvc.perform(get("/api/product/FDCAT/status-history").with(customer)).andExpect(status().isForbidden());

        // officers and the internal service account still see the draft
        for (var staff : java.util.List.of(user("officer").roles("BANK_OFFICER"), user("admin").roles("ADMIN"), user("fd-service").roles("SERVICE"))) {
            mvc.perform(get("/api/product/FDCAT").with(staff)).andExpect(status().isOk());
            mvc.perform(get("/api/product-rate/product/FDCAT").with(staff)).andExpect(status().isOk());
            mvc.perform(get("/api/product-rate/RATE_FDCAT").with(staff)).andExpect(status().isOk());
        }
    }

    @Test
    void officersPriceDraftsOnlyAndMasterDataIsAdminOnly() throws Exception {
        var officer = user("officer").roles("BANK_OFFICER");
        var admin = user("admin").roles("ADMIN");
        mvc.perform(post("/api/product").with(officer).contentType(MediaType.APPLICATION_JSON).content(draft("FDPRC", "FDR100", "FD")))
                .andExpect(status().isCreated());

        // an officer prices a draft, but cannot edit rows or product details
        mvc.perform(post("/api/product-rate").with(officer).contentType(MediaType.APPLICATION_JSON).content(rateBody("RATE_PRC1", "FDPRC", 1, 60)))
                .andExpect(status().isCreated());
        mvc.perform(put("/api/product-rate/RATE_PRC1").with(officer).contentType(MediaType.APPLICATION_JSON).content(rateBody("RATE_PRC1", "FDPRC", 1, 60)))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/product/FDPRC").with(officer).contentType(MediaType.APPLICATION_JSON).content(draft("FDPRC", "FDR100", "FD")))
                .andExpect(status().isForbidden());

        // once the admin has activated it, only the admin can add rows
        mvc.perform(patch("/api/product/FDPRC/status").param("STATUS", "ACTIVE").with(admin)).andExpect(status().isOk());
        mvc.perform(post("/api/product-rate").with(officer).contentType(MediaType.APPLICATION_JSON).content(rateBody("RATE_PRC2", "FDPRC", 61, 120)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/product-rate").with(admin).contentType(MediaType.APPLICATION_JSON).content(rateBody("RATE_PRC2", "FDPRC", 61, 120)))
                .andExpect(status().isCreated());

        // currencies and customer categories are bank-wide master data: admin only
        mvc.perform(post("/currencies").with(officer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"CURRENCY_CODE\":\"XTS\",\"CURRENCY_NAME\":\"Test\",\"DECIMAL_PLACES\":2}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/customer-category").with(officer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"CATEGORY_CODE\":\"XTEST\",\"CATEGORY_NAME\":\"Test\"}"))
                .andExpect(status().isForbidden());
    }
}
