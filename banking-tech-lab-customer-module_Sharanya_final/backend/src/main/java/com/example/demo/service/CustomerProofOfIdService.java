package com.example.demo.service;

import com.example.demo.dto.CustomerProofOfIdDto;
import com.example.demo.dto.CustomerProofOfIdRequest;
import com.example.demo.entity.CustomerProofOfId;
import com.example.demo.entity.CustomerClassification;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.CustomerProofOfIdRepository;
import com.example.demo.time.BusinessTime;
import com.example.demo.util.PiiMasker;
import com.example.demo.util.ValueValidator;
import com.example.demo.util.VersionedRecords;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Proof-of-ID records. Insert-only: add/update insert a new row, delete inserts a tombstone row. */
@Service
public class CustomerProofOfIdService {

    private static final String CLASSIFICATION_TYPE = "ID_DOC_TYPE";

    /** End date stored for an ID that never expires (Fintech Lab rule: the maximum date). */
    public static final LocalDate NO_EXPIRY = LocalDate.of(9999, 12, 31);

    private final CustomerProofOfIdRepository repository;
    private final CustomerAccessService access;
    private final ClassificationService classifications;

    public CustomerProofOfIdService(CustomerProofOfIdRepository repository, CustomerAccessService access, ClassificationService classifications) {
        this.repository = repository;
        this.access = access;
        this.classifications = classifications;
    }

    /** Current rows for a customer. No access check: callers must already have authorised the customer. */
    @Transactional(readOnly = true)
    public List<CustomerProofOfIdDto> currentFor(String custId, boolean maskPii) {
        Map<Long, CustomerClassification> lookup = classifications.lookupById();
        return VersionedRecords.current(repository.findByCustIdOrderByCpoiIdAsc(custId)).stream()
                .map(e -> toDto(e, lookup, maskPii))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CustomerProofOfIdDto> list(String custId, boolean unmask) {
        access.requireAccess(custId);
        access.auditUnmask(custId, unmask);
        return currentFor(custId, access.maskIds(unmask));
    }

    @Transactional
    public CustomerProofOfIdDto add(String custId, CustomerProofOfIdRequest request) {
        access.requireAccess(custId);
        return save(custId, request, null);
    }

    @Transactional
    public CustomerProofOfIdDto update(String custId, Long id, CustomerProofOfIdRequest request) {
        access.requireAccess(custId);
        return save(custId, request, find(custId, id));
    }

    @Transactional
    public void delete(String custId, Long id) {
        access.requireAccess(custId);
        CustomerProofOfId existing = find(custId, id);
        boolean active = VersionedRecords.current(repository.findByCustIdOrderByCpoiIdAsc(custId)).stream()
                .anyMatch(e -> e.getCstclId().equals(existing.getCstclId()));
        if (!active) {
            throw new ResourceNotFoundException("Proof-of-ID record not found: " + id, "RECORD_NOT_FOUND");
        }
        CustomerProofOfId tombstone = new CustomerProofOfId();
        tombstone.setCustId(custId);
        tombstone.setCstclId(existing.getCstclId());
        tombstone.setCpoiValue(existing.getCpoiValue());
        tombstone.setCpoiStartDt(existing.getCpoiStartDt());
        tombstone.setCpoiEndDt(existing.getCpoiEndDt());
        tombstone.setCpoiEfctvDt(BusinessTime.today());
        tombstone.stamp(access.actor(), "D");
        repository.save(tombstone);
    }

    private CustomerProofOfId find(String custId, Long id) {
        return repository.findById(id)
                .filter(e -> custId.equals(e.getCustId()))
                .orElseThrow(() -> new ResourceNotFoundException("Proof-of-ID record not found: " + id, "RECORD_NOT_FOUND"));
    }

    private CustomerProofOfIdDto save(String custId, CustomerProofOfIdRequest request, CustomerProofOfId replaces) {
        CustomerClassification classification = classifications.requireOfType(request.getClassificationId(), CLASSIFICATION_TYPE);
        String value = request.getValue().trim();
        ValueValidator.validate(classification.getCstclTypValue(), value);
        LocalDate start = request.getStartDate();
        LocalDate end = request.getEndDate() != null ? request.getEndDate() : NO_EXPIRY;
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("endDate cannot be before startDate");
        }
        rejectDuplicate(custId, classification.getCstclId(), value, start, end);
        boolean hasCurrent = VersionedRecords.current(repository.findByCustIdOrderByCpoiIdAsc(custId)).stream()
                .anyMatch(e -> e.getCstclId().equals(classification.getCstclId()));

        CustomerProofOfId row = new CustomerProofOfId();
        row.setCustId(custId);
        row.setCstclId(classification.getCstclId());
        row.setCpoiValue(value);
        row.setCpoiStartDt(start);
        row.setCpoiEndDt(end);
        row.setCpoiEfctvDt(request.getEffectiveDate() != null ? request.getEffectiveDate() : BusinessTime.today());
        row.stamp(access.actor(), (replaces != null || hasCurrent) ? "U" : "C");
        CustomerProofOfId saved = repository.save(row);
        return toDto(saved, classifications.lookupById(), access.maskIds(false));
    }

    /** Checks an ID before anything is saved (e.g. a customer about to be created, custId ""). */
    public void requireAvailable(String custId, CustomerProofOfIdRequest request) {
        CustomerClassification classification = classifications.requireOfType(request.getClassificationId(), CLASSIFICATION_TYPE);
        String value = request.getValue().trim();
        LocalDate start = request.getStartDate() != null ? request.getStartDate() : BusinessTime.today();
        LocalDate end = request.getEndDate() != null ? request.getEndDate() : NO_EXPIRY;
        rejectDuplicate(custId, classification.getCstclId(), value, start, end);
    }

    /**
     * Fintech Lab rule: an ID type + value must be unique at any point in time. Another customer holding the same
     * type and value is a clash only if their validity period overlaps the one being saved. The customer's own
     * earlier row is never a clash (that is simply an update). The message does not say whose ID it is.
     */
    private void rejectDuplicate(String custId, Long classificationId, String value, LocalDate start, LocalDate end) {
        String key = value.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        boolean clash = repository.findInForceElsewhere(custId, classificationId, key).stream()
                .anyMatch(o -> !start.isAfter(endOf(o)) && !o.getCpoiStartDt().isAfter(end));
        if (clash) {
            throw new ConflictException("This ID is already registered to another customer", "DUPLICATE_PROOF_OF_ID");
        }
    }

    private static LocalDate endOf(CustomerProofOfId row) {
        return row.getCpoiEndDt() != null ? row.getCpoiEndDt() : NO_EXPIRY;
    }

    private CustomerProofOfIdDto toDto(CustomerProofOfId e, Map<Long, CustomerClassification> lookup, boolean mask) {
        CustomerProofOfIdDto d = new CustomerProofOfIdDto();
        d.setId(e.getCpoiId());
        d.setCustId(e.getCustId());
        d.setClassificationId(e.getCstclId());
        CustomerClassification c = lookup.get(e.getCstclId());
        if (c != null) {
            d.setClassificationType(c.getCstclTyp());
            d.setClassificationValue(c.getCstclTypValue());
        }
        d.setValue(mask ? PiiMasker.maskId(e.getCpoiValue()) : e.getCpoiValue());
        d.setStartDate(e.getCpoiStartDt());
        d.setEndDate(e.getCpoiEndDt());
        d.setEffectiveDate(e.getCpoiEfctvDt());
        return d;
    }
}
