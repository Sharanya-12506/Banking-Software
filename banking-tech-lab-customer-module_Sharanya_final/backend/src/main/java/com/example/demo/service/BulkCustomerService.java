package com.example.demo.service;

import com.example.demo.dto.BulkGenerateResult;
import com.example.demo.dto.ClassificationDto;
import com.example.demo.dto.CreateCustomerRequest;
import com.example.demo.dto.CustomerAddressRequest;
import com.example.demo.dto.CustomerContactRequest;
import com.example.demo.dto.CustomerNameRequest;
import com.example.demo.dto.CustomerProfile;
import com.example.demo.dto.CustomerProofOfIdRequest;
import com.example.demo.dto.UpdateCustomerRequest;
import com.example.demo.time.BusinessTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Bulk customer generation (Fintech Lab 9, CO5): creates N synthetic, fully populated customers for testing the
 * FD / Reports / Calculator modules with realistic volume.
 *
 * <p>Every customer goes through the normal services (createByStaff with its KYC, then activation), so all the
 * module's rules apply: CUST_ID sequence, format validation, unique proof-of-ID, history rows, audit columns.
 * Each customer is committed in its own transaction, so one failure never rolls back the others.
 * Generated customers are ACTIVE and rotate through the customer categories to exercise the rate add-ons.
 */
@Service
public class BulkCustomerService {

    public static final int MAX_COUNT = 5000;
    private static final int MAX_ERRORS_REPORTED = 20;
    private static final String[] CATEGORIES = {"REGULAR", "SENIOR_CITIZEN", "EMPLOYEE", "PREMIUM_USER"};
    private static final String[] GENDERS = {"MALE", "FEMALE", "OTHER"};
    private static final String[] FIRST_NAMES = {"Aarav", "Diya", "Rohan", "Ananya", "Kabir", "Meera", "Vihaan", "Isha"};
    private static final String[] LAST_NAMES = {"Sharma", "Rao", "Nair", "Shetty", "Iyer", "Kamath", "Patel", "Menon"};

    private final CustomerService customerService;
    private final ClassificationService classifications;
    private final TransactionTemplate tx;

    public BulkCustomerService(CustomerService customerService,
                               ClassificationService classifications,
                               PlatformTransactionManager transactionManager) {
        this.customerService = customerService;
        this.classifications = classifications;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public BulkGenerateResult generate(int count) {
        if (count < 1 || count > MAX_COUNT) {
            throw new IllegalArgumentException("count must be between 1 and " + MAX_COUNT);
        }
        Long first = idOf("NAME_TYPE", "FIRST");
        Long last = idOf("NAME_TYPE", "LAST");
        Long permanent = idOf("ADDRESS_TYPE", "PERMANENT");
        Long mobile = idOf("CONTACT_TYPE", "MOBILE");
        Long email = idOf("CONTACT_TYPE", "EMAIL");
        Long aadhaar = idOf("ID_DOC_TYPE", "AADHAAR");
        Long pan = idOf("ID_DOC_TYPE", "PAN");

        // Random base per run keeps Aadhaar / mobile values unique across repeated runs; the tag keeps names unique.
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        long aadhaarBase = rnd.nextLong(100_000_000_000L, 990_000_000_000L - count);
        long mobileBase = rnd.nextLong(100_000_000L, 990_000_000L - count);
        String tag = randomLetters(rnd, 4);

        BulkGenerateResult result = new BulkGenerateResult();
        result.setRequested(count);
        List<String> errors = new ArrayList<>();
        LocalDate today = BusinessTime.today();

        for (int i = 0; i < count; i++) {
            final int n = i;
            try {
                String custId = tx.execute(status -> createOne(n, tag, aadhaarBase + n, mobileBase + n, today,
                        first, last, permanent, mobile, email, aadhaar, pan));
                if (result.getFirstCustId() == null) {
                    result.setFirstCustId(custId);
                }
                result.setLastCustId(custId);
                result.setCreated(result.getCreated() + 1);
            } catch (RuntimeException e) {
                result.setFailed(result.getFailed() + 1);
                if (errors.size() < MAX_ERRORS_REPORTED) {
                    errors.add("#" + n + ": " + e.getMessage());
                }
            }
        }
        result.setErrors(errors);
        return result;
    }

    private String createOne(int n, String tag, long aadhaarNo, long mobileNo, LocalDate today,
                             Long first, Long last, Long permanent, Long mobile, Long email, Long aadhaar, Long pan) {
        String firstName = FIRST_NAMES[n % FIRST_NAMES.length];
        String lastName = LAST_NAMES[(n / FIRST_NAMES.length) % LAST_NAMES.length] + " " + tag + n;
        String fullName = firstName + " " + lastName;

        CreateCustomerRequest create = new CreateCustomerRequest();
        create.setCustType("INDIVIDUAL");
        create.setFullName(fullName);
        create.setDateOfBirth(LocalDate.of(1955, 1, 1).plusDays((n * 37L) % 18000));
        create.setGender(GENDERS[n % GENDERS.length]);
        create.setPreferredLanguage("English");
        create.setCountryOfOrigin("India");
        create.setCustCategoryCode(CATEGORIES[n % CATEGORIES.length]);
        create.setEffectiveDate(today);
        create.setNames(List.of(name(first, firstName, today), name(last, lastName, today)));

        CustomerAddressRequest address = new CustomerAddressRequest();
        address.setClassificationId(permanent);
        address.setValue((n + 1) + ", Test Street, Manipal, Karnataka");
        address.setEffectiveDate(today);
        create.setAddresses(List.of(address));

        create.setContacts(List.of(
                contact(mobile, "9" + String.format("%09d", mobileNo), today),
                contact(email, "bulk." + tag.toLowerCase() + n + "@example.com", today)));
        create.setProofOfIds(List.of(
                proof(aadhaar, String.format("%012d", aadhaarNo), today),
                proof(pan, panFor(tag, n), today)));
        CustomerProfile profile = customerService.createByStaff(create);
        String custId = profile.getCustId();

        // created PENDING with full KYC; the generating admin verifies it through the normal activation rule
        UpdateCustomerRequest activate = new UpdateCustomerRequest();
        activate.setStatus(CustomerService.STATUS_ACTIVE);
        activate.setEffectiveDate(today);
        customerService.update(custId, activate);
        return custId;
    }

    /** PAN format AAAAA9999A: the run's random 4-letter tag + "P", then the customer index as 4 digits + a check letter. */
    private static String panFor(String tag, int n) {
        return tag + "P" + String.format("%04d", n % 10000) + (char) ('A' + n % 26);
    }

    private static CustomerNameRequest name(Long classificationId, String value, LocalDate today) {
        CustomerNameRequest r = new CustomerNameRequest();
        r.setClassificationId(classificationId);
        r.setValue(value);
        r.setEffectiveDate(today);
        return r;
    }

    private static CustomerContactRequest contact(Long classificationId, String value, LocalDate today) {
        CustomerContactRequest r = new CustomerContactRequest();
        r.setClassificationId(classificationId);
        r.setValue(value);
        r.setStartDate(today);
        r.setEffectiveDate(today);
        return r;
    }

    private static CustomerProofOfIdRequest proof(Long classificationId, String value, LocalDate today) {
        CustomerProofOfIdRequest r = new CustomerProofOfIdRequest();
        r.setClassificationId(classificationId);
        r.setValue(value);
        r.setStartDate(today);
        r.setEffectiveDate(today); // endDate left null: stored as the no-expiry max date
        return r;
    }

    private Long idOf(String type, String value) {
        return classifications.list(type).stream()
                .filter(c -> value.equals(c.getValue()))
                .map(ClassificationDto::getId)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Classification not configured: " + type + "/" + value));
    }

    private static String randomLetters(ThreadLocalRandom rnd, int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length; i++) {
            sb.append((char) ('A' + rnd.nextInt(26)));
        }
        return sb.toString();
    }
}
