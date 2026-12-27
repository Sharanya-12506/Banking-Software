package com.example.demo.service;

import com.example.demo.dto.CustomerContactDto;
import com.example.demo.dto.CustomerContactRequest;
import com.example.demo.entity.CustomerContactInfo;
import com.example.demo.entity.CustomerClassification;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.CustomerContactInfoRepository;
import com.example.demo.time.BusinessTime;
import com.example.demo.util.PiiMasker;
import com.example.demo.util.ValueValidator;
import com.example.demo.util.VersionedRecords;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Customer contact records. Insert-only: add/update insert a new row, delete inserts a tombstone row. */
@Service
public class CustomerContactInfoService {

    private static final String CLASSIFICATION_TYPE = "CONTACT_TYPE";

    private final CustomerContactInfoRepository repository;
    private final CustomerAccessService access;
    private final ClassificationService classifications;

    public CustomerContactInfoService(CustomerContactInfoRepository repository, CustomerAccessService access, ClassificationService classifications) {
        this.repository = repository;
        this.access = access;
        this.classifications = classifications;
    }

    /** Current rows for a customer. No access check: callers must already have authorised the customer. */
    @Transactional(readOnly = true)
    public List<CustomerContactDto> currentFor(String custId, boolean maskPii) {
        Map<Long, CustomerClassification> lookup = classifications.lookupById();
        return VersionedRecords.current(repository.findByCustIdOrderByCconIdAsc(custId)).stream()
                .map(e -> toDto(e, lookup, maskPii))
                .toList();
    }

    /**
     * Customers whose CURRENT contact of the given type (EMAIL or MOBILE) equals {@code value}. Email is compared
     * case-insensitively; a mobile number is compared with spaces and dashes removed. No access check: used before
     * login, so it only reports ids to a caller that already supplied the matching value.
     */
    @Transactional(readOnly = true)
    public Set<String> custIdsWithCurrentContact(String type, String value) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }
        boolean email = "EMAIL".equals(type);
        List<String> candidates = email ? repository.findCustIdsByLowerValue(value) : repository.findCustIdsByCompactValue(value);
        Map<Long, CustomerClassification> lookup = classifications.lookupById();
        Set<String> owners = new java.util.HashSet<>();
        for (String custId : candidates) {
            for (CustomerContactInfo row : VersionedRecords.current(repository.findByCustIdOrderByCconIdAsc(custId))) {
                CustomerClassification c = lookup.get(row.getCstclId());
                if (c == null || !type.equals(c.getCstclTypValue()) || row.getCconValue() == null) {
                    continue;
                }
                String stored = row.getCconValue().trim();
                boolean same = email ? stored.equalsIgnoreCase(value) : stored.replaceAll("[\\s-]", "").equals(value);
                if (same) {
                    owners.add(custId);
                }
            }
        }
        return owners;
    }

    public CustomerClassification classificationFor(Long id) {
        return classifications.requireOfType(id, CLASSIFICATION_TYPE);
    }

    @Transactional(readOnly = true)
    public List<CustomerContactDto> list(String custId, boolean unmask) {
        access.requireAccess(custId);
        access.auditUnmask(custId, unmask);
        return currentFor(custId, access.maskContacts(unmask));
    }

    @Transactional
    public CustomerContactDto add(String custId, CustomerContactRequest request) {
        access.requireAccess(custId);
        return save(custId, request, null);
    }

    @Transactional
    public CustomerContactDto update(String custId, Long id, CustomerContactRequest request) {
        access.requireAccess(custId);
        return save(custId, request, find(custId, id));
    }

    @Transactional
    public void delete(String custId, Long id) {
        access.requireAccess(custId);
        CustomerContactInfo existing = find(custId, id);
        boolean active = VersionedRecords.current(repository.findByCustIdOrderByCconIdAsc(custId)).stream()
                .anyMatch(e -> e.getCstclId().equals(existing.getCstclId()));
        if (!active) {
            throw new ResourceNotFoundException("Customer contact record not found: " + id, "RECORD_NOT_FOUND");
        }
        CustomerContactInfo tombstone = new CustomerContactInfo();
        tombstone.setCustId(custId);
        tombstone.setCstclId(existing.getCstclId());
        tombstone.setCconValue(existing.getCconValue());
        tombstone.setCconStartDt(existing.getCconStartDt());
        tombstone.setCconEndDt(existing.getCconEndDt());
        tombstone.setCconEfctvDt(BusinessTime.today());
        tombstone.stamp(access.actor(), "D");
        repository.save(tombstone);
    }

    private CustomerContactInfo find(String custId, Long id) {
        return repository.findById(id)
                .filter(e -> custId.equals(e.getCustId()))
                .orElseThrow(() -> new ResourceNotFoundException("Customer contact record not found: " + id, "RECORD_NOT_FOUND"));
    }

    private CustomerContactDto save(String custId, CustomerContactRequest request, CustomerContactInfo replaces) {
        CustomerClassification classification = classifications.requireOfType(request.getClassificationId(), CLASSIFICATION_TYPE);
        String value = request.getValue().trim();
        ValueValidator.validate(classification.getCstclTypValue(), value);
        rejectDuplicate(custId, classification.getCstclTypValue(), value);
        boolean hasCurrent = VersionedRecords.current(repository.findByCustIdOrderByCconIdAsc(custId)).stream()
                .anyMatch(e -> e.getCstclId().equals(classification.getCstclId()));

        CustomerContactInfo row = new CustomerContactInfo();
        row.setCustId(custId);
        row.setCstclId(classification.getCstclId());
        row.setCconValue(value);
        row.setCconStartDt(request.getStartDate());
        row.setCconEndDt(request.getEndDate());
        row.setCconEfctvDt(request.getEffectiveDate() != null ? request.getEffectiveDate() : BusinessTime.today());
        row.stamp(access.actor(), (replaces != null || hasCurrent) ? "U" : "C");
        CustomerContactInfo saved = repository.save(row);
        return toDto(saved, classifications.lookupById(), access.maskContacts(false));
    }

    /** Checks a contact before anything is saved (e.g. a customer about to be created, custId ""). */
    public void requireAvailable(String custId, CustomerContactRequest request) {
        CustomerClassification classification = classifications.requireOfType(request.getClassificationId(), CLASSIFICATION_TYPE);
        rejectDuplicate(custId, classification.getCstclTypValue(), request.getValue().trim());
    }

    /**
     * A mobile number or email address belongs to one customer only: it is refused when another (non-deleted)
     * customer has it as their current MOBILE / EMAIL. The customer's own earlier value is never a clash.
     * The message does not say whose it is.
     */
    private void rejectDuplicate(String custId, String type, String value) {
        String key;
        String label;
        if ("EMAIL".equals(type)) {
            key = value.toLowerCase(java.util.Locale.ROOT);
            label = "email address";
        } else if ("MOBILE".equals(type)) {
            key = value.replaceAll("[\\s-]", "");
            label = "mobile number";
        } else {
            return;
        }
        boolean clash = custIdsWithCurrentContact(type, key).stream()
                .anyMatch(other -> !other.equals(custId) && access.findCurrent(other).isPresent());
        if (clash) {
            throw new ConflictException("This " + label + " is already registered to another customer",
                    "DUPLICATE_" + type);
        }
    }

    private CustomerContactDto toDto(CustomerContactInfo e, Map<Long, CustomerClassification> lookup, boolean mask) {
        CustomerContactDto d = new CustomerContactDto();
        d.setId(e.getCconId());
        d.setCustId(e.getCustId());
        d.setClassificationId(e.getCstclId());
        CustomerClassification c = lookup.get(e.getCstclId());
        if (c != null) {
            d.setClassificationType(c.getCstclTyp());
            d.setClassificationValue(c.getCstclTypValue());
        }
        d.setValue(mask ? PiiMasker.maskContact(e.getCconValue()) : e.getCconValue());
        d.setStartDate(e.getCconStartDt());
        d.setEndDate(e.getCconEndDt());
        d.setEffectiveDate(e.getCconEfctvDt());
        return d;
    }
}
