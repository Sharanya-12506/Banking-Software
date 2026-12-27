package com.example.demo.service;

import com.example.demo.dto.CustomerIdentificationDto;
import com.example.demo.dto.CustomerIdentificationRequest;
import com.example.demo.entity.CustomerIdentification;
import com.example.demo.entity.CustomerClassification;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.CustomerIdentificationRepository;
import com.example.demo.time.BusinessTime;
import com.example.demo.util.PiiMasker;
import com.example.demo.util.ValueValidator;
import com.example.demo.util.VersionedRecords;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Identification records. Insert-only: add/update insert a new row, delete inserts a tombstone row. */
@Service
public class CustomerIdentificationService {

    private static final String CLASSIFICATION_TYPE = "IDENTIFICATION_TYPE";

    private final CustomerIdentificationRepository repository;
    private final CustomerAccessService access;
    private final ClassificationService classifications;

    public CustomerIdentificationService(CustomerIdentificationRepository repository, CustomerAccessService access, ClassificationService classifications) {
        this.repository = repository;
        this.access = access;
        this.classifications = classifications;
    }

    /** Current rows for a customer. No access check: callers must already have authorised the customer. */
    @Transactional(readOnly = true)
    public List<CustomerIdentificationDto> currentFor(String custId, boolean maskPii) {
        Map<Long, CustomerClassification> lookup = classifications.lookupById();
        return VersionedRecords.current(repository.findByCustIdOrderByCstidIdAsc(custId)).stream()
                .map(e -> toDto(e, lookup, maskPii))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CustomerIdentificationDto> list(String custId, boolean unmask) {
        access.requireAccess(custId);
        access.auditUnmask(custId, unmask);
        return currentFor(custId, access.maskIds(unmask));
    }

    @Transactional
    public CustomerIdentificationDto add(String custId, CustomerIdentificationRequest request) {
        access.requireAccess(custId);
        return save(custId, request, null);
    }

    @Transactional
    public CustomerIdentificationDto update(String custId, Long id, CustomerIdentificationRequest request) {
        access.requireAccess(custId);
        return save(custId, request, find(custId, id));
    }

    @Transactional
    public void delete(String custId, Long id) {
        access.requireAccess(custId);
        CustomerIdentification existing = find(custId, id);
        boolean active = VersionedRecords.current(repository.findByCustIdOrderByCstidIdAsc(custId)).stream()
                .anyMatch(e -> e.getCstclId().equals(existing.getCstclId()));
        if (!active) {
            throw new ResourceNotFoundException("Identification record not found: " + id, "RECORD_NOT_FOUND");
        }
        CustomerIdentification tombstone = new CustomerIdentification();
        tombstone.setCustId(custId);
        tombstone.setCstclId(existing.getCstclId());
        tombstone.setCstidIdItem(existing.getCstidIdItem());
        tombstone.setCstidEfctvDt(BusinessTime.today());
        tombstone.stamp(access.actor(), "D");
        repository.save(tombstone);
    }

    private CustomerIdentification find(String custId, Long id) {
        return repository.findById(id)
                .filter(e -> custId.equals(e.getCustId()))
                .orElseThrow(() -> new ResourceNotFoundException("Identification record not found: " + id, "RECORD_NOT_FOUND"));
    }

    private CustomerIdentificationDto save(String custId, CustomerIdentificationRequest request, CustomerIdentification replaces) {
        CustomerClassification classification = classifications.requireOfType(request.getClassificationId(), CLASSIFICATION_TYPE);
        String value = request.getIdItem().trim();
        ValueValidator.validate(classification.getCstclTypValue(), value);
        rejectDuplicate(custId, classification.getCstclId(), value);
        boolean hasCurrent = VersionedRecords.current(repository.findByCustIdOrderByCstidIdAsc(custId)).stream()
                .anyMatch(e -> e.getCstclId().equals(classification.getCstclId()));

        CustomerIdentification row = new CustomerIdentification();
        row.setCustId(custId);
        row.setCstclId(classification.getCstclId());
        row.setCstidIdItem(value);
        row.setCstidEfctvDt(request.getEffectiveDate() != null ? request.getEffectiveDate() : BusinessTime.today());
        row.stamp(access.actor(), (replaces != null || hasCurrent) ? "U" : "C");
        CustomerIdentification saved = repository.save(row);
        return toDto(saved, classifications.lookupById(), access.maskIds(false));
    }

    /** An identification type + item must be unique across customers (same rule as proof of ID; no dates on this table). */
    private void rejectDuplicate(String custId, Long classificationId, String value) {
        String key = value.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (!repository.findInForceElsewhere(custId, classificationId, key).isEmpty()) {
            throw new ConflictException("This identification is already registered to another customer", "DUPLICATE_IDENTIFICATION");
        }
    }

    private CustomerIdentificationDto toDto(CustomerIdentification e, Map<Long, CustomerClassification> lookup, boolean mask) {
        CustomerIdentificationDto d = new CustomerIdentificationDto();
        d.setId(e.getCstidId());
        d.setCustId(e.getCustId());
        d.setClassificationId(e.getCstclId());
        CustomerClassification c = lookup.get(e.getCstclId());
        if (c != null) {
            d.setClassificationType(c.getCstclTyp());
            d.setClassificationValue(c.getCstclTypValue());
        }
        d.setIdItem(mask ? PiiMasker.maskId(e.getCstidIdItem()) : e.getCstidIdItem());
        d.setEffectiveDate(e.getCstidEfctvDt());
        return d;
    }
}
