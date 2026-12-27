package com.example.demo.service;

import com.example.demo.dto.ClassificationDto;
import com.example.demo.dto.ClassificationRequest;
import com.example.demo.entity.CustomerClassification;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.CustomerClassificationRepository;
import com.example.demo.time.BusinessTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** CUSTOMER_CLASSIFICATION lookup. Insert-only: edits and deletes insert new rows (type+value is the logical key). */
@Service
public class ClassificationService {

    private final CustomerClassificationRepository repository;
    private final CustomerAccessService access;

    public ClassificationService(CustomerClassificationRepository repository, CustomerAccessService access) {
        this.repository = repository;
        this.access = access;
    }

    /** The row in force for each (type, value), minus logically deleted ones. */
    private List<CustomerClassification> currentRows() {
        Map<String, CustomerClassification> latest = new LinkedHashMap<>();
        for (CustomerClassification row : repository.findAllByOrderByCstclIdAsc()) {
            latest.put(key(row.getCstclTyp(), row.getCstclTypValue()), row);
        }
        List<CustomerClassification> result = new ArrayList<>();
        for (CustomerClassification row : latest.values()) {
            if (!"D".equals(row.getCstclCrudVal())) {
                result.add(row);
            }
        }
        return result;
    }

    private static String key(String type, String value) {
        return type + "|" + value;
    }

    @Transactional(readOnly = true)
    public List<ClassificationDto> list(String type) {
        String wanted = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        return currentRows().stream()
                .filter(c -> wanted.isEmpty() || wanted.equals(c.getCstclTyp()))
                .sorted(Comparator.comparing(CustomerClassification::getCstclTyp)
                        .thenComparing(CustomerClassification::getCstclId))
                .map(ClassificationService::toDto)
                .toList();
    }

    /** Every classification row ever inserted, by id, so historical child rows still resolve their type/value. */
    @Transactional(readOnly = true)
    public Map<Long, CustomerClassification> lookupById() {
        Map<Long, CustomerClassification> map = new HashMap<>();
        for (CustomerClassification row : repository.findAllByOrderByCstclIdAsc()) {
            map.put(row.getCstclId(), row);
        }
        return map;
    }

    /** Validates that the id exists, is of the expected type, and has not been deleted. */
    @Transactional(readOnly = true)
    public CustomerClassification requireOfType(Long id, String type) {
        CustomerClassification row = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Unknown classificationId: " + id));
        if (!type.equals(row.getCstclTyp())) {
            throw new IllegalArgumentException("classificationId " + id + " is not a " + type + " value");
        }
        boolean active = currentRows().stream()
                .anyMatch(c -> key(c.getCstclTyp(), c.getCstclTypValue()).equals(key(row.getCstclTyp(), row.getCstclTypValue())));
        if (!active) {
            throw new IllegalArgumentException("classificationId " + id + " is no longer available");
        }
        return row;
    }

    @Transactional
    public ClassificationDto add(ClassificationRequest request) {
        String type = normalise(request.getType());
        String value = normalise(request.getValue());
        if (isActive(type, value)) {
            throw new ConflictException("Classification " + type + "/" + value + " already exists", "CLASSIFICATION_EXISTS");
        }
        return toDto(insert(type, value, request.getEffectiveDate(), "C"));
    }

    @Transactional
    public ClassificationDto update(Long id, ClassificationRequest request) {
        CustomerClassification old = requireActive(id);
        String type = normalise(request.getType());
        String value = normalise(request.getValue());
        boolean sameKey = key(type, value).equals(key(old.getCstclTyp(), old.getCstclTypValue()));
        if (!sameKey) {
            if (isActive(type, value)) {
                throw new ConflictException("Classification " + type + "/" + value + " already exists", "CLASSIFICATION_EXISTS");
            }
            // The old type/value is retired with a tombstone row; the new one is a fresh row. Nothing is overwritten.
            insert(old.getCstclTyp(), old.getCstclTypValue(), null, "D");
        }
        return toDto(insert(type, value, request.getEffectiveDate(), "U"));
    }

    @Transactional
    public void delete(Long id) {
        CustomerClassification old = requireActive(id);
        insert(old.getCstclTyp(), old.getCstclTypValue(), null, "D");
    }

    private CustomerClassification requireActive(Long id) {
        CustomerClassification row = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Classification value not found: " + id, "CLASSIFICATION_NOT_FOUND"));
        if (!isActive(row.getCstclTyp(), row.getCstclTypValue())) {
            throw new ResourceNotFoundException("Classification value not found: " + id, "CLASSIFICATION_NOT_FOUND");
        }
        return row;
    }

    private boolean isActive(String type, String value) {
        return currentRows().stream().anyMatch(c -> key(c.getCstclTyp(), c.getCstclTypValue()).equals(key(type, value)));
    }

    private CustomerClassification insert(String type, String value, LocalDate effectiveDate, String crud) {
        CustomerClassification row = new CustomerClassification();
        row.setCstclTyp(type);
        row.setCstclTypValue(value);
        row.setCstclEfctvDt(effectiveDate != null ? effectiveDate : BusinessTime.today());
        row.stamp(access.actor(), crud);
        return repository.save(row);
    }

    private static String normalise(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }

    private static ClassificationDto toDto(CustomerClassification c) {
        ClassificationDto d = new ClassificationDto();
        d.setId(c.getCstclId());
        d.setType(c.getCstclTyp());
        d.setValue(c.getCstclTypValue());
        d.setEffectiveDate(c.getCstclEfctvDt());
        return d;
    }
}
