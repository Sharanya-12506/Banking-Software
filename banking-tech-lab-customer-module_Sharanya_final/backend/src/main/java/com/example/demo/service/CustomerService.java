package com.example.demo.service;

import com.example.demo.dto.CreateCustomerRequest;
import com.example.demo.dto.CustomerAddressRequest;
import com.example.demo.dto.CustomerContactRequest;
import com.example.demo.dto.CustomerNameRequest;
import com.example.demo.dto.CustomerPage;
import com.example.demo.dto.LinkCustomerRequest;
import com.example.demo.dto.CustomerProfile;
import com.example.demo.dto.CustomerProofOfIdRequest;
import com.example.demo.dto.SelfOnboardingRequest;
import com.example.demo.dto.UpdateCustomerRequest;
import com.example.demo.entity.AuthUser;
import com.example.demo.entity.CustomerDetails;
import com.example.demo.entity.CustomerDetailsHistory;
import com.example.demo.entity.CustomerIdSequence;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.AuthUserRepository;
import com.example.demo.repository.CustomerCategoryRepository;
import com.example.demo.time.BusinessTime;
import com.example.demo.util.CountryCatalog;
import com.example.demo.repository.CustomerDetailsHistoryRepository;
import com.example.demo.repository.CustomerDetailsRepository;
import com.example.demo.repository.CustomerIdSequenceRepository;
import com.example.demo.security.CurrentUserContext;
import com.example.demo.security.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Core of the Customer module (CUSTOMER_DETAILS + aggregation of the typed child records).
 *
 * <p>CUSTOMER_DETAILS has CUST_ID as its primary key (per the ER diagram) and holds the current state. To stay
 * insert-only for audit, every create/update/delete also inserts a snapshot row into CUSTOMER_DETAILS_HIST, so
 * no version is ever lost. A row with crud value "D" is a logical delete; nothing is physically removed.
 *
 * <p>Other modules (FD, Reports, Calculator) should reference customers by CUST_ID only and resolve the
 * logged-in user with {@link #resolveCustId(String)} / {@link #resolveCategoryCode(String)}.
 */
@Service
public class CustomerService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_ACTIVE = "ACTIVE";
    private static final Set<String> STATUSES = Set.of("PENDING", "ACTIVE", "SUSPENDED", "CLOSED");
    private static final Set<String> GENDERS = Set.of("MALE", "FEMALE", "OTHER");
    private static final String DEFAULT_CATEGORY = "REGULAR";

    private final CustomerDetailsRepository detailsRepository;
    private final CustomerDetailsHistoryRepository historyRepository;
    private final CustomerIdSequenceRepository idSequenceRepository;
    private final LinkAttemptLimiter linkLimiter;
    private final AuthUserRepository authUserRepository;
    private final CustomerCategoryRepository categoryRepository;
    private final CustomerAccessService access;
    private final CurrentUserContext currentUserContext;
    private final CustomerNameService nameService;
    private final CustomerAddressService addressService;
    private final CustomerContactInfoService contactService;
    private final CustomerProofOfIdService proofService;
    private final CustomerIdentificationService identificationService;
    private final CustomerEmails emails;

    public CustomerService(CustomerDetailsRepository detailsRepository,
                           CustomerDetailsHistoryRepository historyRepository,
                           CustomerIdSequenceRepository idSequenceRepository,
                           LinkAttemptLimiter linkLimiter,
                           AuthUserRepository authUserRepository,
                           CustomerCategoryRepository categoryRepository,
                           CustomerAccessService access,
                           CurrentUserContext currentUserContext,
                           CustomerNameService nameService,
                           CustomerAddressService addressService,
                           CustomerContactInfoService contactService,
                           CustomerProofOfIdService proofService,
                           CustomerIdentificationService identificationService,
                           CustomerEmails emails) {
        this.detailsRepository = detailsRepository;
        this.historyRepository = historyRepository;
        this.idSequenceRepository = idSequenceRepository;
        this.linkLimiter = linkLimiter;
        this.authUserRepository = authUserRepository;
        this.categoryRepository = categoryRepository;
        this.access = access;
        this.currentUserContext = currentUserContext;
        this.nameService = nameService;
        this.addressService = addressService;
        this.contactService = contactService;
        this.proofService = proofService;
        this.identificationService = identificationService;
        this.emails = emails;
    }

    // ------------------------------------------------------------------ reads

    /** GET /api/customer/profile: the caller's own profile, resolved from the JWT, never from a parameter. */
    @Transactional(readOnly = true)
    public CustomerProfile getOwnProfile() {
        AuthUser user = currentAuthUser();
        CustomerDetails customer = currentFor(user.getUsrId())
                .orElseThrow(() -> new ResourceNotFoundException("No customer profile exists for this login yet", "PROFILE_NOT_FOUND"));
        return toProfile(customer, true, false);
    }

    /** GET /api/customer/{custId} (staff). */
    @Transactional(readOnly = true)
    public CustomerProfile getById(String custId, boolean unmask) {
        CustomerDetails customer = access.requireAccess(custId);
        access.auditUnmask(custId, unmask);
        return toProfile(customer, true, unmask);
    }

    /**
     * GET /api/internal/customers/{custId}: another module's read with no user behind it (the FD
     * batch pricing an automatic renewal). Authenticated by X-Internal-Key; identifiers stay masked.
     */
    @Transactional(readOnly = true)
    public CustomerProfile getForInternal(String custId) {
        CustomerDetails customer = access.findCurrent(custId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found: " + custId, "CUSTOMER_NOT_FOUND"));
        return toProfile(customer, true, false);
    }

    /** GET /api/customer (staff): paginated search by name / customer id and status. */
    @Transactional(readOnly = true)
    public CustomerPage search(String q, String status, int page, int size) {
        return search(q, status, page, size, null, null);
    }

    /**
     * sortBy: id, name or dob (one column at a time); direction asc or desc. Without a sortBy the newest
     * customers come first, as before. Ties are broken by customer ID so paging is stable.
     */
    public CustomerPage search(String q, String status, int page, int size, String sortBy, String direction) {
        String query = q == null ? "" : q.trim();
        String st = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<CustomerDetails> result = detailsRepository.searchCurrent(query, st,
                PageRequest.of(safePage, safeSize, searchSort(sortBy, direction)));

        CustomerPage out = new CustomerPage();
        out.setContent(result.getContent().stream().map(c -> toProfile(c, false, false)).toList());
        out.setPage(result.getNumber());
        out.setSize(result.getSize());
        out.setTotalElements(result.getTotalElements());
        out.setTotalPages(result.getTotalPages());
        return out;
    }

    private static Sort searchSort(String sortBy, String direction) {
        String key = sortBy == null ? "" : sortBy.trim().toLowerCase(Locale.ROOT);
        String field = switch (key) {
            case "" -> null;
            case "id" -> "custId";
            case "name" -> "custFullName";
            case "dob" -> "custBirthDt";
            default -> throw new IllegalArgumentException("sortBy must be id, name or dob");
        };
        if (field == null) {
            return Sort.by(Sort.Order.desc("custLocalTs"), Sort.Order.asc("custId"));
        }
        Sort.Direction dir = "desc".equalsIgnoreCase(direction) ? Sort.Direction.DESC : Sort.Direction.ASC;
        Sort sort = Sort.by(new Sort.Order(dir, field));
        return "custId".equals(field) ? sort : sort.and(Sort.by(Sort.Order.asc("custId")));
    }

    // ----------------------------------------------------------------- writes

    /**
     * POST /api/customer/profile (CUSTOMER): self-onboarding. Creates the customer as PENDING, linked to the
     * caller's login, with all KYC data in one all-or-nothing transaction. A BANK_OFFICER must verify it
     * (PUT status=ACTIVE) before the customer can open products.
     */
    @Transactional
    public CustomerProfile selfOnboard(SelfOnboardingRequest request) {
        AuthUser user = currentAuthUser();
        ensureNoProfile(user.getUsrId());
        validateKycContacts(user, request.getContacts());
        rejectDuplicate(request.getFullName(), request.getDateOfBirth());
        String gender = normaliseGender(request.getGender());
        String country = CountryCatalog.requireKnown(request.getCountryOfOrigin());

        CustomerDetails row = newRow(nextCustId(), user.getUsrId(), "INDIVIDUAL", request.getFullName().trim(),
                request.getDateOfBirth(), gender, request.getPreferredLanguage(), country,
                STATUS_PENDING, DEFAULT_CATEGORY, BusinessTime.today());
        row.stamp(access.actor(), "C");
        CustomerDetails saved = persist(row, "C");
        String custId = saved.getCustId();

        if (request.getNames() != null) {
            for (CustomerNameRequest r : request.getNames()) {
                nameService.add(custId, r);
            }
        }
        for (CustomerAddressRequest r : request.getAddresses()) {
            addressService.add(custId, r);
        }
        for (CustomerContactRequest r : request.getContacts()) {
            contactService.add(custId, r);
        }
        for (CustomerProofOfIdRequest r : request.getProofOfIds()) {
            proofService.add(custId, r);
        }
        return toProfile(saved, true, false);
    }

    /** The EMAIL or MOBILE value the officer typed for the new customer (what is stored, never the login's). */
    private String typedContact(CreateCustomerRequest request, String type) {
        if (request.getContacts() == null) {
            return null;
        }
        return request.getContacts().stream()
                .filter(c -> type.equals(contactService.classificationFor(c.getClassificationId()).getCstclTypValue()))
                .map(CustomerContactRequest::getValue)
                .findFirst().orElse(null);
    }

    private void validateKycContacts(AuthUser user, List<CustomerContactRequest> contacts) {
        String email = null;
        String mobile = null;
        for (CustomerContactRequest contact : contacts) {
            var classification = contactService.classificationFor(contact.getClassificationId());
            if ("EMAIL".equals(classification.getCstclTypValue())) email = contact.getValue();
            if ("MOBILE".equals(classification.getCstclTypValue())) mobile = contact.getValue();
        }
        if (email == null || !email.trim().equalsIgnoreCase(user.getUsrEmail())
                || mobile == null || !mobile.trim().equals(user.getUsrPhone())) {
            throw new IllegalArgumentException("KYC email and phone number must match the details used to register");
        }
    }

    /**
     * POST /api/customer (staff): onboard a walk-in customer, optionally linked to an existing login. The KYC records
     * (addresses, mobile + email, proof of ID) are saved in the same all-or-nothing transaction and the customer is
     * created PENDING: an officer must verify the KYC (PUT status=ACTIVE) before the customer is active.
     */
    @Transactional
    public CustomerProfile createByStaff(CreateCustomerRequest request) {
        Long userId = request.getUserId();
        if (userId != null) {
            AuthUser user = authUserRepository.findById(userId)
                    .orElseThrow(() -> new IllegalArgumentException("userId does not exist: " + userId));
            if (!Role.CUSTOMER.name().equals(user.getUsrRole())) {
                throw new IllegalArgumentException("Only CUSTOMER logins can be linked to a customer profile");
            }
            if ("CLOSED".equalsIgnoreCase(String.valueOf(user.getUsrSts()).trim())) {
                throw new IllegalArgumentException("This login is closed and can't be linked to a customer.");
            }
            ensureNoProfile(userId);
            // the same check the screen shows: the login's registered email and phone must both match the customer's
            String mismatch = LoginMatch.of(user, typedContact(request, "EMAIL"), typedContact(request, "MOBILE")).problem();
            if (mismatch != null) {
                throw new IllegalArgumentException(mismatch);
            }
        }
        String category = request.getCustCategoryCode() == null || request.getCustCategoryCode().isBlank()
                ? DEFAULT_CATEGORY : request.getCustCategoryCode().trim().toUpperCase(Locale.ROOT);
        requireCategory(category);
        rejectDuplicate(request.getFullName(), request.getDateOfBirth());
        // date of birth and gender are mandatory for a staff-created customer (also enforced by the request's validation)
        if (request.getDateOfBirth() == null) {
            throw new IllegalArgumentException("Date of birth is required");
        }
        if (request.getGender() == null || request.getGender().isBlank()) {
            throw new IllegalArgumentException("Gender is required: MALE, FEMALE or OTHER");
        }
        String gender = normaliseGender(request.getGender());
        String country = CountryCatalog.requireKnown(request.getCountryOfOrigin());
        requireKycLists(request);

        CustomerDetails row = newRow(nextCustId(), userId, request.getCustType().trim().toUpperCase(Locale.ROOT),
                request.getFullName().trim(), request.getDateOfBirth(), gender, request.getPreferredLanguage(),
                country, STATUS_PENDING, category,
                request.getEffectiveDate() != null ? request.getEffectiveDate() : BusinessTime.today());
        row.stamp(access.actor(), "C");
        CustomerDetails saved = persist(row, "C");
        String custId = saved.getCustId();

        if (request.getNames() != null) {
            for (CustomerNameRequest r : request.getNames()) {
                nameService.add(custId, r);
            }
        }
        for (CustomerAddressRequest r : request.getAddresses()) {
            addressService.add(custId, r);
        }
        for (CustomerContactRequest r : request.getContacts()) {
            contactService.add(custId, r);
        }
        for (CustomerProofOfIdRequest r : request.getProofOfIds()) {
            proofService.add(custId, r);
        }
        emails.welcome(custId, saved.getCustFullName());
        return toProfile(saved, true, false);
    }

    /** The KYC a staff-created customer must arrive with: an address, a mobile number, an email address and a proof of ID. */
    private void requireKycLists(CreateCustomerRequest request) {
        if (request.getAddresses() == null || request.getAddresses().isEmpty()) {
            throw new IllegalArgumentException("At least one address is required for KYC");
        }
        if (request.getProofOfIds() == null || request.getProofOfIds().isEmpty()) {
            throw new IllegalArgumentException("At least one proof of ID is required for KYC");
        }
        boolean mobile = false;
        boolean email = false;
        for (CustomerContactRequest contact : request.getContacts() == null ? List.<CustomerContactRequest>of() : request.getContacts()) {
            String type = contactService.classificationFor(contact.getClassificationId()).getCstclTypValue();
            mobile |= "MOBILE".equals(type);
            email |= "EMAIL".equals(type);
        }
        if (!mobile || !email) {
            throw new IllegalArgumentException("The customer's mobile number and email address are both required for KYC");
        }
        // no other customer may already hold this mobile number, email address or ID; checked before anything is saved
        for (CustomerContactRequest contact : request.getContacts()) {
            contactService.requireAvailable("", contact);
        }
        for (CustomerProofOfIdRequest proof : request.getProofOfIds()) {
            proofService.requireAvailable("", proof);
        }
    }

    /** Activation needs the KYC to be complete on file: an address, a mobile number, an email address and a proof of ID. */
    private void requireCompleteKyc(String custId) {
        List<String> missing = new ArrayList<>();
        if (addressService.currentFor(custId, false).isEmpty()) {
            missing.add("an address");
        }
        var contacts = contactService.currentFor(custId, false);
        if (contacts.stream().noneMatch(c -> "MOBILE".equals(c.getClassificationValue()))) {
            missing.add("a mobile number");
        }
        if (contacts.stream().noneMatch(c -> "EMAIL".equals(c.getClassificationValue()))) {
            missing.add("an email address");
        }
        if (proofService.currentFor(custId, false).isEmpty()) {
            missing.add("a proof of ID");
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("A customer cannot be activated until their KYC is complete. Missing: "
                    + String.join(", ", missing));
        }
    }

    /** PUT /api/customer/{custId} (staff): changes the current row and snapshots the new version into history. */
    @Transactional
    public CustomerProfile update(String custId, UpdateCustomerRequest request) {
        CustomerDetails current = access.requireAccess(custId);

        // validate everything before touching the row
        String category = null;
        if (request.getCustCategoryCode() != null && !request.getCustCategoryCode().isBlank()) {
            category = request.getCustCategoryCode().trim().toUpperCase(Locale.ROOT);
            requireCategory(category);
        }
        String country = CountryCatalog.requireKnown(request.getCountryOfOrigin());
        String newStatus = null;
        if (request.getStatus() != null && !request.getStatus().isBlank()) {
            newStatus = request.getStatus().trim().toUpperCase(Locale.ROOT);
            if (!STATUSES.contains(newStatus)) {
                throw new IllegalArgumentException("status must be one of " + STATUSES);
            }
            if (STATUS_ACTIVE.equals(newStatus)) {
                requireCompleteKyc(custId);
            }
        }
        boolean statusChanges = newStatus != null && !newStatus.equals(current.getCustSts());

        if (request.getFullName() != null && !request.getFullName().isBlank()) {
            current.setCustFullName(request.getFullName().trim());
        }
        if (request.getPreferredLanguage() != null) {
            current.setCustPreferredLang(request.getPreferredLanguage());
        }
        if (country != null) {
            current.setCustCtryOfOrigin(country);
        }
        if (category != null) {
            current.setCustCategoryCode(category);
        }
        if (newStatus != null) {
            current.setCustSts(newStatus);
        }
        current.setCustEfctvDt(request.getEffectiveDate() != null ? request.getEffectiveDate() : BusinessTime.today());
        current.stamp(access.actor(), "U");
        CustomerDetails saved = persist(current, "U");
        if (statusChanges) {
            emails.statusChanged(custId, saved.getCustFullName(), newStatus);
        }
        return toProfile(saved, true, false);
    }

    /** DELETE /api/customer/{custId} (ADMIN): logical delete. The row stays (crud "D") and a snapshot is logged. */
    @Transactional
    public void delete(String custId) {
        CustomerDetails current = access.requireAccess(custId);
        current.setCustSts("DELETED");
        current.setCustEfctvDt(BusinessTime.today());
        current.stamp(access.actor(), "D");
        persist(current, "D");
    }

    /**
     * POST /api/customer/profile/link (CUSTOMER): attaches the caller's login to a profile an officer created earlier,
     * so the officer-created record and the online customer are the same customer (same CUST_ID).
     * Requires customer id + date of birth + a value already on file (mobile, email or ID-document number).
     * Every failure returns the same message, so ids and details cannot be probed, and repeated failures lock the login out.
     * Once those details are proven, the email address and phone number the login registered with must BOTH match the
     * ones the bank has on record; that check names the mismatching detail, so the customer knows what to correct.
     */
    @Transactional
    public CustomerProfile linkExisting(LinkCustomerRequest request) {
        AuthUser user = currentAuthUser();
        ensureNoProfile(user.getUsrId());
        String limiterKey = user.getUsrUsername();
        linkLimiter.checkAllowed(limiterKey);

        String custId = request.getCustId().trim().toUpperCase(Locale.ROOT);
        Optional<CustomerDetails> found = access.findCurrent(custId);
        boolean verified = found.isPresent()
                && found.get().getUsrId() == null
                && request.getDateOfBirth().equals(found.get().getCustBirthDt())
                && matchesOnRecord(custId, request.getVerification());
        if (!verified) {
            linkLimiter.recordFailure(limiterKey);
            throw new IllegalArgumentException("The details do not match our records. Please check them or ask your branch for help.");
        }
        String mismatch = registrationMismatch(user, custId);
        if (mismatch != null) {
            linkLimiter.recordFailure(limiterKey);
            throw new IllegalArgumentException(mismatch);
        }
        linkLimiter.reset(limiterKey);

        CustomerDetails customer = found.get();
        customer.setUsrId(user.getUsrId());
        customer.stamp(access.actor(), "U");
        return toProfile(persist(customer, "U"), true, false);
    }

    private boolean matchesOnRecord(String custId, String supplied) {
        String wanted = normaliseKey(supplied);
        if (wanted.isEmpty()) {
            return false;
        }
        return contactService.currentFor(custId, false).stream().anyMatch(r -> wanted.equals(normaliseKey(r.getValue())))
                || proofService.currentFor(custId, false).stream().anyMatch(r -> wanted.equals(normaliseKey(r.getValue())));
    }

    /**
     * Pre-registration gate (used before an email OTP is sent, and again at registration): the email address and the
     * phone number being registered must BOTH be on record at the bank, as the current EMAIL and MOBILE contacts of
     * the same, non-deleted customer. Throws an error that names the detail that does not match.
     */
    @Transactional(readOnly = true)
    public void requireRegistrationMatchesBankRecord(String rawEmail, String rawPhone) {
        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        String phone = normaliseKey(rawPhone);
        Set<String> emailOwners = new java.util.HashSet<>(contactService.custIdsWithCurrentContact("EMAIL", email));
        Set<String> phoneOwners = new java.util.HashSet<>(contactService.custIdsWithCurrentContact("MOBILE", phone));
        emailOwners.removeIf(id -> access.findCurrent(id).isEmpty());
        phoneOwners.removeIf(id -> access.findCurrent(id).isEmpty());
        boolean sameCustomer = emailOwners.stream().anyMatch(phoneOwners::contains);
        if (sameCustomer) {
            return;
        }
        String fix = " Use the details the bank holds for you, or ask your branch to update them.";
        if (emailOwners.isEmpty() && phoneOwners.isEmpty() || !emailOwners.isEmpty() && !phoneOwners.isEmpty()) {
            throw new IllegalArgumentException("The email address and phone number do not match the ones the bank has on record." + fix);
        }
        if (emailOwners.isEmpty()) {
            throw new IllegalArgumentException("The email address does not match the one the bank has on record." + fix);
        }
        throw new IllegalArgumentException("The phone number does not match the one the bank has on record." + fix);
    }

    /** Null when the login's registered email and phone both match the bank's EMAIL and MOBILE records, else the error to show. */
    private String registrationMismatch(AuthUser user, String custId) {
        var contacts = contactService.currentFor(custId, false);
        String email = user.getUsrEmail() == null ? "" : user.getUsrEmail().trim();
        String phone = normaliseKey(user.getUsrPhone());
        boolean emailMatches = !email.isEmpty() && contacts.stream()
                .anyMatch(c -> "EMAIL".equals(c.getClassificationValue()) && c.getValue() != null && email.equalsIgnoreCase(c.getValue().trim()));
        boolean phoneMatches = !phone.isEmpty() && contacts.stream()
                .anyMatch(c -> "MOBILE".equals(c.getClassificationValue()) && phone.equals(normaliseKey(c.getValue())));
        String fix = " Register with the details the bank holds for you, or ask your branch to update them.";
        if (!emailMatches && !phoneMatches) {
            return "The email address and phone number you registered with do not match the ones the bank has on record for this customer ID." + fix;
        }
        if (!emailMatches) {
            return "The email address you registered with does not match the one the bank has on record for this customer ID." + fix;
        }
        if (!phoneMatches) {
            return "The phone number you registered with does not match the one the bank has on record for this customer ID." + fix;
        }
        return null;
    }

    private static String normaliseKey(String value) {
        return value == null ? "" : value.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    /** Sign-in with a customer ID: the login linked to that (non-deleted) customer, if any. */
    @Transactional(readOnly = true)
    public Optional<Long> loginIdFor(String custId) {
        return access.findCurrent(custId).map(CustomerDetails::getUsrId);
    }

    /** True when any customer record (any version) is linked to this login. */
    @Transactional(readOnly = true)
    public boolean isLoginLinked(Long usrId) {
        return !detailsRepository.findByUsrId(usrId).isEmpty();
    }

    // ------------------------------------------- API for other modules (FD, Reports, Calculator)

    /** Resolves a login username to the CUST_ID other modules must reference (never the user id). */
    @Transactional(readOnly = true)
    public Optional<String> resolveCustId(String username) {
        return authUserRepository.findByUsrUsername(username)
                .flatMap(u -> currentFor(u.getUsrId()))
                .map(CustomerDetails::getCustId);
    }

    /** The customer category code for a login (drives the rate add-on in pricing / FD calculator). */
    @Transactional(readOnly = true)
    public Optional<String> resolveCategoryCode(String username) {
        return authUserRepository.findByUsrUsername(username)
                .flatMap(u -> currentFor(u.getUsrId()))
                .map(CustomerDetails::getCustCategoryCode);
    }

    // ---------------------------------------------------------------- helpers

    private AuthUser currentAuthUser() {
        return currentUserContext.getCurrentUsername()
                .flatMap(authUserRepository::findByUsrUsername)
                .orElseThrow(() -> new AccessDeniedException("No authenticated user"));
    }

    private Optional<CustomerDetails> currentFor(Long usrId) {
        return detailsRepository.findByUsrId(usrId).stream()
                .filter(c -> !"D".equals(c.getCustCrudVal()))
                .findFirst();
    }

    private void ensureNoProfile(Long usrId) {
        if (currentFor(usrId).isPresent()) {
            throw new ConflictException("This login already has a customer profile", "PROFILE_EXISTS");
        }
    }

    private void requireCategory(String code) {
        if (!categoryRepository.existsById(code)) {
            throw new IllegalArgumentException("Unknown custCategoryCode: " + code);
        }
    }

    private static String normaliseGender(String gender) {
        String g = gender.trim().toUpperCase(Locale.ROOT);
        if (!GENDERS.contains(g)) {
            throw new IllegalArgumentException("gender must be one of " + GENDERS);
        }
        return g;
    }

    /** CUST00000001, CUST00000002, ...: the number comes from the database's auto-increment, never from app memory. */
    private String nextCustId() {
        Long next = idSequenceRepository.save(new CustomerIdSequence()).getSeqId();
        return String.format("CUST%08d", next);
    }

    private void rejectDuplicate(String fullName, LocalDate dateOfBirth) {
        if (dateOfBirth == null || fullName == null) {
            return;
        }
        boolean exists = detailsRepository.findByCustFullNameIgnoreCaseAndCustBirthDt(fullName.trim(), dateOfBirth).stream()
                .anyMatch(c -> !"D".equals(c.getCustCrudVal()));
        if (exists) {
            throw new ConflictException("A customer with the same name and date of birth already exists. "
                    + "If the bank has already created your profile, link it with your customer ID instead.", "POSSIBLE_DUPLICATE");
        }
    }

    private CustomerDetails newRow(String custId, Long usrId, String type, String fullName, LocalDate dob, String gender,
                                   String language, String country, String status, String category, LocalDate effective) {
        CustomerDetails row = new CustomerDetails();
        row.setCustId(custId);
        row.setUsrId(usrId);
        row.setCustTyp(type);
        row.setCustFullName(fullName);
        row.setCustBirthDt(dob);
        row.setCustGender(gender);
        row.setCustPreferredLang(language);
        row.setCustSts(status);
        row.setCustCtryOfOrigin(country);
        row.setCustCategoryCode(category);
        row.setCustEfctvDt(effective);
        return row;
    }

    /** Saves the current-state row and inserts a matching snapshot into CUSTOMER_DETAILS_HIST (insert-only). */
    private CustomerDetails persist(CustomerDetails row, String crud) {
        CustomerDetails saved = detailsRepository.save(row);
        CustomerDetailsHistory h = new CustomerDetailsHistory();
        h.setCustId(saved.getCustId());
        h.setUsrId(saved.getUsrId());
        h.setCustTyp(saved.getCustTyp());
        h.setCustFullName(saved.getCustFullName());
        h.setCustBirthDt(saved.getCustBirthDt());
        h.setCustGender(saved.getCustGender());
        h.setCustPreferredLang(saved.getCustPreferredLang());
        h.setCustSts(saved.getCustSts());
        h.setCustStsRsn(saved.getCustStsRsn());
        h.setCustCtryOfOrigin(saved.getCustCtryOfOrigin());
        h.setCustCategoryCode(saved.getCustCategoryCode());
        h.setCustEfctvDt(saved.getCustEfctvDt());
        h.stamp(access.actor(), crud);
        historyRepository.save(h);
        return saved;
    }

    private CustomerProfile toProfile(CustomerDetails c, boolean withChildren, boolean unmaskRequested) {
        CustomerProfile p = new CustomerProfile();
        p.setCustId(c.getCustId());
        p.setCustType(c.getCustTyp());
        p.setFullName(c.getCustFullName());
        p.setDateOfBirth(c.getCustBirthDt());
        p.setGender(c.getCustGender());
        p.setPreferredLanguage(c.getCustPreferredLang());
        p.setStatus(c.getCustSts());
        p.setStatusReason(c.getCustStsRsn());
        p.setCountryOfOrigin(c.getCustCtryOfOrigin());
        p.setCurrencyCode(CountryCatalog.currencyOf(c.getCustCtryOfOrigin()).orElse(null));
        p.setCustCategoryCode(c.getCustCategoryCode());
        p.setEffectiveDate(c.getCustEfctvDt());
        p.setLoginLinked(c.getUsrId() != null);
        if (withChildren) {
            boolean maskIds = access.maskIds(unmaskRequested);
            boolean maskContacts = access.maskContacts(unmaskRequested);
            p.setNames(nameService.currentFor(c.getCustId(), false));
            p.setAddresses(addressService.currentFor(c.getCustId(), false));
            p.setContacts(contactService.currentFor(c.getCustId(), maskContacts));
            p.setProofOfIds(proofService.currentFor(c.getCustId(), maskIds));
            p.setIdentifications(access.isStaff()
                    ? identificationService.currentFor(c.getCustId(), maskIds)
                    : List.of());
        }
        return p;
    }
}
