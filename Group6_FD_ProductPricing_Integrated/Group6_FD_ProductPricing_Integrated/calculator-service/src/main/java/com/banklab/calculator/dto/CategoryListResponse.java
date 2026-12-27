package com.banklab.calculator.dto;

import java.util.List;

/**
 * Answer of GET /api/fd/categories.
 * rateSource     : LOCAL (built-in table) or PRODUCT (product-service)
 * categorySource : REQUEST (user picks categories) or PROFILE (taken from the logged-in customer)
 * Category extras stack with no limit on their total; the product's MAX_RATE caps the final rate.
 */
public record CategoryListResponse(
        String rateSource,
        String categorySource,
        List<CategoryInfo> categories) {
}
