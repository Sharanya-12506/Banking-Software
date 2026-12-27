package com.example.demo.service;

import com.example.demo.dto.CustomerNameDto;
import com.example.demo.dto.CustomerNameRequest;
import com.example.demo.entity.CustomerName;
import com.example.demo.entity.CustomerClassification;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.CustomerNameRepository;
import com.example.demo.time.BusinessTime;
import com.example.demo.util.ValueValidator;
import com.example.demo.util.VersionedRecords;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/** Customer name records. Insert-only: add/update insert a new row, delete inserts a tombstone row. */
@Service
public class CustomerNameService {

    private static final String CLASSIFICATION_TYPE = "NAME_TYPE";

    private final CustomerNameRepository repository;
    private final CustomerAccessService access;
    private final ClassificationService classifications;

    public CustomerNameService(CustomerNameRepository repository, CustomerAccessService access, ClassificationService classifications) {
        this.repository = repository;
        this.access = access;
        this.classifications = classifications;
    }

    /** Current rows for a customer. No access check: callers must already have authorised the customer. */
    @Transactional(readOnly = true)
    public List<CustomerNameDto> currentFor(String custId, boolean maskPii) {
        Map<Long, CustomerClassification> lookup = classifications.lookupById();
        return VersionedRecords.current(repository.findByCustIdOrderByCnmIdAsc(custId)).stream()
                .map(e -> toDto(e, lookup, maskPii))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CustomerNameDto> list(String custId, boolean unmask) {
        access.requireAccess(custId);
        access.auditUnmask(custId, unmask);
        return currentFor(custId, false);
    }

    @Transactional
    public CustomerNameDto add(String custId, CustomerNameRequest request) {
        access.requireAccess(custId);
        return save(custId, request, null);
    }

    @Transactional
    public CustomerNameDto update(String custId, Long id, CustomerNameRequest request) {
        access.requireAccess(custId);
        return save(custId, request, find(custId, id));
    }

    @Transactional
    public void delete(String custId, Long id) {
        access.requireAccess(custId);
        CustomerName existing = find(custId, id);
        boolean active = VersionedRecords.current(repository.findByCustIdOrderByCnmIdAsc(custId)).stream()
                .anyMatch(e -> e.getCstclId().equals(existing.getCstclId()));
        if (!active) {
            throw new ResourceNotFoundException("Customer name record not found: " + id, "RECORD_NOT_FOUND");
        }
        CustomerName tombstone = new CustomerName();
        tombstone.setCustId(custId);
        tombstone.setCstclId(existing.getCstclId());
        tombstone.setCnmValue(existing.getCnmValue());
        tombstone.setCnmEfctvDt(BusinessTime.today());
        tombstone.stamp(access.actor(), "D");
        repository.save(tombstone);
    }

    private CustomerName find(String custId, Long id) {
        return repository.findById(id)
                .filter(e -> custId.equals(e.getCustId()))
                .orElseThrow(() -> new ResourceNotFoundException("Customer name record not found: " + id, "RECORD_NOT_FOUND"));
    }

    private CustomerNameDto save(String custId, CustomerNameRequest request, CustomerName replaces) {
        CustomerClassification classification = classifications.requireOfType(request.getClassificationId(), CLASSIFICATION_TYPE);
        String value = request.getValue().trim();
        ValueValidator.validate(classification.getCstclTypValue(), value);
        boolean hasCurrent = VersionedRecords.current(repository.findByCustIdOrderByCnmIdAsc(custId)).stream()
                .anyMatch(e -> e.getCstclId().equals(classification.getCstclId()));

        CustomerName row = new CustomerName();
        row.setCustId(custId);
        row.setCstclId(classification.getCstclId());
        row.setCnmValue(value);
        row.setCnmEfctvDt(request.getEffectiveDate() != null ? request.getEffectiveDate() : BusinessTime.today());
        row.stamp(access.actor(), (replaces != null || hasCurrent) ? "U" : "C");
        CustomerName saved = repository.save(row);
        return toDto(saved, classifications.lookupById(), false);
    }

    private CustomerNameDto toDto(CustomerName e, Map<Long, CustomerClassification> lookup, boolean mask) {
        CustomerNameDto d = new CustomerNameDto();
        d.setId(e.getCnmId());
        d.setCustId(e.getCustId());
        d.setClassificationId(e.getCstclId());
        CustomerClassification c = lookup.get(e.getCstclId());
        if (c != null) {
            d.setClassificationType(c.getCstclTyp());
            d.setClassificationValue(c.getCstclTypValue());
        }
        d.setValue(e.getCnmValue());
        d.setEffectiveDate(e.getCnmEfctvDt());
        return d;
    }
}
