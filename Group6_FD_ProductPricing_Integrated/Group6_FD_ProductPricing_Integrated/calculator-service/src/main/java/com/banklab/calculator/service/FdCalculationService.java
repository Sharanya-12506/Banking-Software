package com.banklab.calculator.service;

import com.banklab.calculator.config.CalculatorProperties;
import com.banklab.calculator.dto.CategoryInfo;
import com.banklab.calculator.dto.CategoryListResponse;
import com.banklab.calculator.dto.FdCalculationRequest;
import com.banklab.calculator.dto.FdCalculationResponse;
import com.banklab.calculator.dto.ProductInfo;
import com.banklab.calculator.exception.CalculationException;
import com.banklab.calculator.time.BusinessTime;
import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The FD Calculator logic (Labs L6, L10, L11).
 *
 *  1. check the input (amount, term, interest type)
 *  2. find the categories (ticked on the page, or the logged-in customer's own)
 *  3. work out the rate: base + the extra of every category, stacked with no limit on their total;
 *     Super Senior replaces Senior; the total capped at the product's MAX_RATE. With rates from a product this is
 *     product-service's own fd-rate (the same rule and result as FD booking); in LOCAL mode the built-in table
 *  4. calculate maturity with the simple or compound formula
 */
@Service
public class FdCalculationService {

    private static final BigDecimal MIN_PRINCIPAL = new BigDecimal("1000");
    private static final BigDecimal MAX_PRINCIPAL = new BigDecimal("100000000");
    private static final BigDecimal MAX_LOCAL_BASE_RATE = new BigDecimal("15");
    private static final List<String> COMPOUNDING = List.of("MONTHLY", "QUARTERLY", "HALF_YEARLY", "ANNUALLY");

    /** Rates of one calculation: where they came from, the base rate, each APPLIED extra, the cap and the result. */
    record RateSet(String rateSource, String productCode, String currency, BigDecimal baseRate,
                   Map<String, BigDecimal> addOns, BigDecimal maxRate, boolean maxRateApplied, BigDecimal effectiveRate) {
    }

    private final CalculatorProperties properties;
    private final ProductClient products;
    private final CustomerProfileService customers;

    public FdCalculationService(CalculatorProperties properties, ProductClient products,
                                CustomerProfileService customers) {
        this.properties = properties;
        this.products = products;
        this.customers = customers;
    }

    public boolean productMode() {
        return "PRODUCT".equalsIgnoreCase(properties.rates().source());
    }

    public boolean profileMode() {
        return "PROFILE".equalsIgnoreCase(properties.categories().source());
    }

    // ------------------------------------------------------------------ pages

    /**
     * @param customerSession true when the caller is a signed-in CUSTOMER; only they get PROFILE mode
     *                        (guests, admins and officers have no customer profile, so they tick categories)
     */
    public CategoryListResponse categories(String productCode, String token, boolean customerSession) {
        Map<String, BigDecimal> productAddOns = (productMode() && hasText(productCode))
                ? productAddOns(productCode, BusinessTime.today(), 0, token)
                : Map.of();
        List<CategoryInfo> list = new ArrayList<>();
        for (CategoryCatalog.Category c : CategoryCatalog.local().values()) {
            BigDecimal addOn = !productMode() ? c.additionalRatePercent()
                    : productAddOns.get(c.code());
            list.add(new CategoryInfo(c.code(), c.name(), addOn));
        }
        return new CategoryListResponse(
                productMode() ? "PRODUCT" : "LOCAL",
                profileMode() && customerSession ? "PROFILE" : "REQUEST",
                list);
    }

    public List<ProductInfo> activeProducts(String token) {
        return products.activeFdProducts(token);
    }

    public List<String> myCategories(String username, String token) {
        return customers.categoriesOf(username, token);
    }

    // ------------------------------------------------------------- calculate

    /** @param username the signed-in customer, or null for guests / staff (their ticked categories are used) */
    public FdCalculationResponse calculate(FdCalculationRequest req, String username, String token) {
        BigDecimal principal = requirePrincipal(req.getPrincipal());
        String unit = checkUnit(req.getTerm().getUnit());
        int value = checkTerm(req.getTerm().getValue(), unit);
        String interestType = checkInterestType(req.getInterestType());
        String frequency = "COMPOUND".equals(interestType) ? checkFrequency(req.getCompoundingFrequency()) : null;

        List<String> categories = resolveCategories(req, username, token);
        RateSet rates = productMode()
                ? productRates(req, principal, value, unit, categories, token)
                : localRates(req, principal, categories);
        int decimals = CurrencyDecimals.forCurrency(rates.currency());

        BigDecimal applied = new BigDecimal("0.00");
        for (BigDecimal extra : rates.addOns().values()) {
            applied = applied.add(extra);
        }
        BigDecimal effective = rates.effectiveRate().setScale(2, java.math.RoundingMode.HALF_UP);
        boolean maxRateApplied = rates.maxRateApplied();

        BigDecimal years = FdMath.yearsOf(value, unit);
        BigDecimal maturity;
        BigDecimal apy = null;
        String method;
        if ("COMPOUND".equals(interestType)) {
            int periods = FdMath.periodsPerYear(frequency);
            maturity = FdMath.compoundMaturity(principal, effective, years, periods, decimals);
            apy = FdMath.apy(effective, periods);
            method = "COMPOUND_" + frequency;
        } else {
            maturity = FdMath.simpleMaturity(principal, effective, years, decimals);
            method = "SIMPLE";
        }

        LocalDate start = BusinessTime.today();
        return new FdCalculationResponse(
                principal,
                value,
                unit,
                interestType,
                frequency,
                method,
                rates.productCode(),
                rates.baseRate(),
                List.copyOf(rates.addOns().keySet()),
                rates.addOns(),
                applied,
                rates.maxRate(),
                maxRateApplied,
                effective,
                maturity.subtract(principal).setScale(decimals, java.math.RoundingMode.HALF_UP),
                maturity,
                apy,
                start,
                FdMath.maturityDate(start, value, unit),
                rates.currency(),
                rates.rateSource());
    }

    // ------------------------------------------------------------ rate lookup

    /** Without a product the calculator works in rupees, with its own INR deposit limits. */
    private RateSet localRates(FdCalculationRequest req, BigDecimal principal, List<String> categories) {
        checkLocalPrincipal(principal);
        BigDecimal base = req.getBaseRate();
        if (base == null) {
            throw CalculationException.badRequest("VALIDATION_ERROR", "Please check the values you entered.",
                    "Please enter the base rate.");
        }
        if (base.signum() <= 0 || base.compareTo(MAX_LOCAL_BASE_RATE) > 0) {
            throw CalculationException.badRequest("VALIDATION_ERROR", "Please check the values you entered.",
                    "Base rate must be greater than 0 and at most 15% per year.");
        }
        Map<String, BigDecimal> priced = new LinkedHashMap<>();
        for (CategoryCatalog.Category c : CategoryCatalog.local().values()) {
            priced.put(c.code(), c.additionalRatePercent());
        }
        Map<String, BigDecimal> addOns = stack(categories, priced);
        BigDecimal total = base;
        for (BigDecimal extra : addOns.values()) {
            total = total.add(extra);
        }
        return new RateSet("LOCAL", null, "INR", base, addOns, null, false, total);
    }

    /**
     * The extras that apply, in order: every category with a priced extra, except that SENIOR is dropped when
     * SUPER_SENIOR applies (Super Senior replaces Senior). GENERAL earns nothing. No limit on the total.
     */
    static Map<String, BigDecimal> stack(List<String> categories, Map<String, BigDecimal> priced) {
        boolean superSenior = categories.contains("SUPER_SENIOR") && priced.get("SUPER_SENIOR") != null;
        Map<String, BigDecimal> extras = new LinkedHashMap<>();
        for (String c : categories) {
            if ("GENERAL".equals(c) || ("SENIOR".equals(c) && superSenior)) {
                continue;
            }
            BigDecimal extra = priced.get(c);
            if (extra != null) {
                extras.put(c, extra);
            }
        }
        return extras;
    }

    private RateSet productRates(FdCalculationRequest req, BigDecimal principal, int value, String unit,
                                 List<String> categories, String token) {
        String code = CategoryCatalog.normalize(req.getProductCode());
        if (code.isEmpty()) {
            throw CalculationException.badRequest("VALIDATION_ERROR", "Please check the values you entered.",
                    "Please choose an FD product.");
        }
        ProductInfo product = products.activeFdProducts(token).stream()
                .filter(p -> p.code().equalsIgnoreCase(code))
                .findFirst()
                .orElseThrow(() -> CalculationException.badRequest("PRODUCT_NOT_ACTIVE",
                        "Product " + code + " is not an active FD product."));
        // the product's own currency and limits replace the calculator's INR ones
        String currency = product.currency();
        checkDecimals(principal, currency);
        if (product.minAmount() != null && principal.compareTo(product.minAmount()) < 0) {
            throw badInput("Minimum deposit for " + code + " is " + amount(product.minAmount(), currency) + ".");
        }
        if (product.maxAmount() != null && principal.compareTo(product.maxAmount()) > 0) {
            throw badInput("Maximum deposit for " + code + " is " + amount(product.maxAmount(), currency) + ".");
        }

        int tenure = FdMath.tenureMonthsOf(value, unit);
        List<String> productCategories = categories.stream().map(CategoryCatalog::toProductCode).toList();
        // product-service's fd-rate: the same stacking and MAX_RATE cap as FD booking, so the two can't differ
        JsonNode quote = products.fdRate(code, productCategories, principal, tenure, BusinessTime.today(), token);
        if (quote == null) {
            throw CalculationException.badRequest("NO_RATE",
                    "Product " + code + " has no rate for a term of " + value + " " + unit.toLowerCase() + ".");
        }
        Map<String, BigDecimal> addOns = new LinkedHashMap<>();
        quote.path("EXTRAS").fields().forEachRemaining(e ->
                addOns.put(CategoryCatalog.toCalculatorCode(e.getKey()), e.getValue().decimalValue()));
        JsonNode max = quote.path("MAX_RATE");
        return new RateSet("PRODUCT:" + code, code, currency, quote.path("BASE_RATE").decimalValue(), addOns,
                max.isNumber() ? max.decimalValue() : product.maxRate(), quote.path("MAX_RATE_APPLIED").asBoolean(false),
                quote.path("EFFECTIVE_RATE").decimalValue());
    }

    /** Add-ons of one product for every calculator category (used on the page, no term given). */
    private Map<String, BigDecimal> productAddOns(String productCode, LocalDate today, int tenure, String token) {
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        for (JsonNode row : activeRows(CategoryCatalog.normalize(productCode), today, tenure, token)) {
            String calc = CategoryCatalog.toCalculatorCode(row.path("CATEGORY_CODE").asText());
            result.putIfAbsent(calc, row.path("ADDITIONAL_RATE_PERCENT").decimalValue());
        }
        return result;
    }

    /** Rate rows that are valid today and cover the tenure (in whole months). */
    private List<JsonNode> activeRows(String productCode, LocalDate today, int tenureMonths, String token) {
        List<JsonNode> valid = new ArrayList<>();
        for (JsonNode r : products.rateRows(productCode, token)) {
            LocalDate from = r.path("EFFECTIVE_DATE").isTextual() ? LocalDate.parse(r.path("EFFECTIVE_DATE").asText()) : null;
            LocalDate to = r.path("EXPIRY_DATE").isTextual() ? LocalDate.parse(r.path("EXPIRY_DATE").asText()) : null;
            boolean started = from == null || !from.isAfter(today);
            boolean notExpired = to == null || !to.isBefore(today);
            int min = r.path("MIN_TENURE_MONTHS").asInt(0);
            int max = r.path("MAX_TENURE_MONTHS").asInt(Integer.MAX_VALUE);
            if (started && notExpired && tenureMonths >= min && tenureMonths <= max) {
                valid.add(r);
            }
        }
        return valid;
    }

    private List<String> resolveCategories(FdCalculationRequest req, String username, String token) {
        boolean fromProfile = profileMode() && username != null;
        List<String> raw = fromProfile
                ? customers.categoriesOf(username, token)
                : (req.getCategories() == null ? List.of() : req.getCategories());
        List<String> result = new ArrayList<>();
        for (String c : raw) {
            if (!hasText(c)) {
                continue;
            }
            String code = CategoryCatalog.requireKnown(c);
            if (!result.contains(code)) {
                result.add(code);
            }
        }
        if (!fromProfile) {
            requireSensibleCombination(result);
        }
        return result;
    }

    /**
     * Ticked categories must make sense together, as they would for one real person: Senior Citizen and Super
     * Senior Citizen are age bands (one or the other); Employee, Military and Premium User are the single category
     * the bank holds for a customer (one of them); General means none, so it can't be combined; Women goes with
     * anything. (A signed-in customer's own categories come from their profile, so they are never checked here.)
     */
    static void requireSensibleCombination(List<String> categories) {
        if (categories.contains("SENIOR") && categories.contains("SUPER_SENIOR")) {
            throw badCombination("Senior Citizen and Super Senior Citizen can't be chosen together: pick the one that matches the customer's age.");
        }
        long bankCategories = categories.stream().filter(c -> List.of("EMPLOYEE", "MILITARY", "PREMIUM_USER").contains(c)).count();
        if (bankCategories > 1) {
            throw badCombination("Employee, Military and Premium User can't be chosen together: a customer has only one of them.");
        }
        if (categories.contains("GENERAL") && categories.size() > 1) {
            throw badCombination("General can't be combined with another category.");
        }
    }

    private static CalculationException badCombination(String message) {
        return CalculationException.badRequest("INVALID_CATEGORY_COMBINATION", "Please check the categories you chose.", message);
    }

    // ------------------------------------------------------------ validation

    private static BigDecimal requirePrincipal(BigDecimal principal) {
        if (principal == null) {
            throw badInput("Please enter the deposit amount.");
        }
        if (principal.signum() <= 0) {
            throw badInput("Deposit amount must be greater than zero.");
        }
        return principal;
    }

    private static void checkLocalPrincipal(BigDecimal principal) {
        checkDecimals(principal, "INR");
        if (principal.compareTo(MIN_PRINCIPAL) < 0) {
            throw badInput("Minimum deposit amount is ₹1,000.");
        }
        if (principal.compareTo(MAX_PRINCIPAL) > 0) {
            throw badInput("Maximum deposit amount is ₹10,00,00,000 (10 crore).");
        }
    }

    /** An amount can't have more decimals than its currency's minor unit (1000.5 JPY is not an amount). */
    static void checkDecimals(BigDecimal principal, String currency) {
        int decimals = CurrencyDecimals.forCurrency(currency);
        if (principal.stripTrailingZeros().scale() > decimals) {
            throw badInput(decimals == 0
                    ? currency + " amounts can't have decimals."
                    : currency + " amounts can have at most " + decimals + " decimal places.");
        }
    }

    /** 100000 JPY, 100.000 KWD: the amount at its currency's decimals, then the code. */
    private static String amount(BigDecimal value, String currency) {
        return value.setScale(CurrencyDecimals.forCurrency(currency), java.math.RoundingMode.HALF_UP).toPlainString()
                + " " + currency;
    }

    private static String checkUnit(String unit) {
        String u = CategoryCatalog.normalize(unit);
        if (!List.of("DAYS", "MONTHS", "YEARS").contains(u)) {
            throw badInput("Term unit must be DAYS, MONTHS or YEARS.");
        }
        return u;
    }

    private static int checkTerm(Integer value, String unit) {
        int min = switch (unit) {
            case "DAYS" -> 7;
            case "MONTHS" -> 1;
            default -> 1;
        };
        int max = switch (unit) {
            case "DAYS" -> 3650;
            case "MONTHS" -> 120;
            default -> 10;
        };
        if (value == null || value < min || value > max) {
            throw badInput("For " + unit + ", the term must be between " + min + " and " + max + ".");
        }
        return value;
    }

    private static String checkInterestType(String type) {
        String t = hasText(type) ? CategoryCatalog.normalize(type) : "SIMPLE";
        if (!List.of("SIMPLE", "COMPOUND").contains(t)) {
            throw badInput("Interest type must be SIMPLE or COMPOUND.");
        }
        return t;
    }

    private static String checkFrequency(String frequency) {
        String f = hasText(frequency) ? CategoryCatalog.normalize(frequency) : "QUARTERLY";
        if (!COMPOUNDING.contains(f)) {
            throw badInput("Compounding frequency must be MONTHLY, QUARTERLY, HALF_YEARLY or ANNUALLY.");
        }
        return f;
    }

    private static CalculationException badInput(String message) {
        return CalculationException.badRequest("VALIDATION_ERROR", "Please check the values you entered.", message);
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
