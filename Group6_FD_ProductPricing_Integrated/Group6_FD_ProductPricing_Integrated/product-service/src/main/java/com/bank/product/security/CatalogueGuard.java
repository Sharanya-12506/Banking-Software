package com.bank.product.security;

import com.bank.product.model.Product;
import com.bank.product.model.ProductStatus;
import com.bank.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;

/**
 * Who sees which products, and who may change a product's rate rows and fees.
 * <ul>
 *   <li>Staff (ADMIN, BANK_OFFICER) and internal services (role SERVICE, e.g. fd-service booking an FD) see every
 *       product. Guests and customers see only ACTIVE products: a draft or withdrawn one answers 404 for them.</li>
 *   <li>A bank officer adds rate rows and fees to draft products only. Once a product is past draft, its pricing is
 *       the admin's job.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class CatalogueGuard {
    private static final Set<String> FULL_VIEW = Set.of("ROLE_ADMIN", "ROLE_BANK_OFFICER", "ROLE_SERVICE");
    private static final Set<ProductStatus> DRAFTS = Set.of(ProductStatus.DRAFT, ProductStatus.UNDER_ESTABLISHMENT);

    private final ProductRepository products;

    /** True for guests and customers: they only ever see the public (ACTIVE) catalogue. */
    public static boolean catalogueOnly(Authentication authentication) {
        return PublicAccess.isAnonymous(authentication) || authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).noneMatch(FULL_VIEW::contains);
    }

    public static boolean isAdmin(Authentication authentication) {
        return !PublicAccess.isAnonymous(authentication) && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    /** Whether the caller may see this product (and its rates, fees and pricing). */
    @Transactional(readOnly = true)
    public boolean visible(String productCode, Authentication authentication) {
        return !catalogueOnly(authentication) || status(productCode) == ProductStatus.ACTIVE;
    }

    /** Bank officers change rate rows and fees only while the product is a draft; admins always may. */
    @Transactional(readOnly = true)
    public void requireDraftUnlessAdmin(String productCode, Authentication authentication) {
        if (isAdmin(authentication)) return;
        ProductStatus status = status(productCode);
        if (status != null && !DRAFTS.contains(status))
            throw new AccessDeniedException("Only an admin can change the rates or fees of a product that is " + status);
    }

    private ProductStatus status(String productCode) {
        if (productCode == null) return null;
        return products.findById(productCode.trim().toUpperCase(Locale.ROOT)).map(Product::getStatus).orElse(null);
    }
}
