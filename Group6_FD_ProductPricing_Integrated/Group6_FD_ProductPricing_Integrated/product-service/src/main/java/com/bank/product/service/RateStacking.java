package com.bank.product.service;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The one copy of the category-rate rule, used for FD quotes (fd-rate) and savings rates:
 * <pre>rate = GENERAL rate + the extra of EVERY category the customer qualifies for and the product prices</pre>
 * <ul>
 *   <li>Extras stack with no limit on their total.</li>
 *   <li>Super Senior replaces Senior: with a SUPER_SENIOR extra priced, the SENIOR_CITIZEN extra is not added.
 *       Without one, the customer keeps the SENIOR_CITIZEN extra.</li>
 *   <li>A category the product doesn't price is skipped.</li>
 *   <li>The total is capped at the product's MAX_RATE; no extra is ever dropped to fit under it.</li>
 * </ul>
 * Who qualifies (eligibility) is decided by the caller from the customer's profile, not here.
 */
public final class RateStacking {
    public static final String GENERAL = "GENERAL";
    public static final String SENIOR = "SENIOR_CITIZEN";
    public static final String SUPER_SENIOR = "SUPER_SENIOR";

    private RateStacking() {}

    /** extras: the applied extras in the order given; capped: whether MAX_RATE lowered the total. */
    public record Result(Map<String, BigDecimal> extras, BigDecimal uncappedRate, BigDecimal effectiveRate, boolean capped) {}

    /**
     * @param baseRate        the GENERAL rate
     * @param eligible        categories the customer qualifies for (GENERAL / REGULAR / blanks are ignored)
     * @param pricedExtras    category -> extra the product prices (for the tenure, amount and date in question)
     * @param maxRate         the product's MAX_RATE, or null for no cap
     */
    public static Result stack(BigDecimal baseRate, Collection<String> eligible, Map<String, BigDecimal> pricedExtras,
                               BigDecimal maxRate) {
        Set<String> wanted = new LinkedHashSet<>();
        for (String c : eligible == null ? Set.<String>of() : eligible) {
            if (c == null || c.isBlank()) continue;
            String code = c.trim().toUpperCase(Locale.ROOT);
            if (!GENERAL.equals(code) && !"REGULAR".equals(code)) wanted.add(code);
        }
        boolean superSeniorPriced = wanted.contains(SUPER_SENIOR) && pricedExtras.get(SUPER_SENIOR) != null;

        Map<String, BigDecimal> extras = new LinkedHashMap<>();
        BigDecimal total = baseRate;
        for (String code : wanted) {
            if (SENIOR.equals(code) && superSeniorPriced) continue;
            BigDecimal extra = pricedExtras.get(code);
            if (extra == null) continue;
            extras.put(code, extra);
            total = total.add(extra);
        }
        boolean capped = maxRate != null && total.compareTo(maxRate) > 0;
        return new Result(extras, total, capped ? maxRate : total, capped);
    }
}
