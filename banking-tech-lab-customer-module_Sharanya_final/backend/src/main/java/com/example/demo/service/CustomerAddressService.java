package com.example.demo.service;

import com.example.demo.dto.CustomerAddressDto;
import com.example.demo.dto.CustomerAddressRequest;
import com.example.demo.entity.CustomerAddress;
import com.example.demo.entity.CustomerClassification;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.CustomerAddressRepository;
import com.example.demo.time.BusinessTime;
import com.example.demo.util.ValueValidator;
import com.example.demo.util.VersionedRecords;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/** Customer address records. Insert-only: add/update insert a new row, delete inserts a tombstone row. */
@Service
public class CustomerAddressService {

    private static final String CLASSIFICATION_TYPE = "ADDRESS_TYPE";

    private final CustomerAddressRepository repository;
    private final CustomerAccessService access;
    private final ClassificationService classifications;

    public CustomerAddressService(CustomerAddressRepository repository, CustomerAccessService access, ClassificationService classifications) {
        this.repository = repository;
        this.access = access;
        this.classifications = classifications;
    }

    /** Current rows for a customer. No access check: callers must already have authorised the customer. */
    @Transactional(readOnly = true)
    public List<CustomerAddressDto> currentFor(String custId, boolean maskPii) {
        Map<Long, CustomerClassification> lookup = classifications.lookupById();
        return VersionedRecords.current(repository.findByCustIdOrderByCadrIdAsc(custId)).stream()
                .map(e -> toDto(e, lookup, maskPii))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CustomerAddressDto> list(String custId, boolean unmask) {
        access.requireAccess(custId);
        access.auditUnmask(custId, unmask);
        return currentFor(custId, false);
    }

    @Transactional
    public CustomerAddressDto add(String custId, CustomerAddressRequest request) {
        access.requireAccess(custId);
        return save(custId, request, null);
    }

    @Transactional
    public CustomerAddressDto update(String custId, Long id, CustomerAddressRequest request) {
        access.requireAccess(custId);
        return save(custId, request, find(custId, id));
    }

    @Transactional
    public void delete(String custId, Long id) {
        access.requireAccess(custId);
        CustomerAddress existing = find(custId, id);
        boolean active = VersionedRecords.current(repository.findByCustIdOrderByCadrIdAsc(custId)).stream()
                .anyMatch(e -> e.getCstclId().equals(existing.getCstclId()));
        if (!active) {
            throw new ResourceNotFoundException("Customer address record not found: " + id, "RECORD_NOT_FOUND");
        }
        CustomerAddress tombstone = new CustomerAddress();
        tombstone.setCustId(custId);
        tombstone.setCstclId(existing.getCstclId());
        tombstone.setCadrValue(existing.getCadrValue());
        tombstone.setCadrEfctvDt(BusinessTime.today());
        tombstone.stamp(access.actor(), "D");
        repository.save(tombstone);
    }

    private CustomerAddress find(String custId, Long id) {
        return repository.findById(id)
                .filter(e -> custId.equals(e.getCustId()))
                .orElseThrow(() -> new ResourceNotFoundException("Customer address record not found: " + id, "RECORD_NOT_FOUND"));
    }

    private CustomerAddressDto save(String custId, CustomerAddressRequest request, CustomerAddress replaces) {
        CustomerClassification classification = classifications.requireOfType(request.getClassificationId(), CLASSIFICATION_TYPE);
        String value = request.getValue().trim();
        ValueValidator.validate(classification.getCstclTypValue(), value);
        boolean hasCurrent = VersionedRecords.current(repository.findByCustIdOrderByCadrIdAsc(custId)).stream()
                .anyMatch(e -> e.getCstclId().equals(classification.getCstclId()));

        CustomerAddress row = new CustomerAddress();
        row.setCustId(custId);
        row.setCstclId(classification.getCstclId());
        row.setCadrValue(value);
        row.setCadrEfctvDt(request.getEffectiveDate() != null ? request.getEffectiveDate() : BusinessTime.today());
        row.stamp(access.actor(), (replaces != null || hasCurrent) ? "U" : "C");
        CustomerAddress saved = repository.save(row);
        return toDto(saved, classifications.lookupById(), false);
    }

    private CustomerAddressDto toDto(CustomerAddress e, Map<Long, CustomerClassification> lookup, boolean mask) {
        CustomerAddressDto d = new CustomerAddressDto();
        d.setId(e.getCadrId());
        d.setCustId(e.getCustId());
        d.setClassificationId(e.getCstclId());
        CustomerClassification c = lookup.get(e.getCstclId());
        if (c != null) {
            d.setClassificationType(c.getCstclTyp());
            d.setClassificationValue(c.getCstclTypValue());
        }
        d.setValue(e.getCadrValue());
        d.setEffectiveDate(e.getCadrEfctvDt());
        return d;
    }
}
