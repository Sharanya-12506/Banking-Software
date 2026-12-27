package com.example.demo.config;

import com.example.demo.entity.CustomerCategory;
import com.example.demo.entity.CustomerClassification;
import com.example.demo.repository.CustomerCategoryRepository;
import com.example.demo.repository.CustomerClassificationRepository;
import com.example.demo.time.BusinessTime;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/** Seeds reference data on first start: classification values and customer categories. Only runs against empty tables. */
@Component
public class DataSeeder implements ApplicationRunner {

    private final CustomerClassificationRepository classificationRepository;
    private final CustomerCategoryRepository categoryRepository;

    public DataSeeder(CustomerClassificationRepository classificationRepository, CustomerCategoryRepository categoryRepository) {
        this.classificationRepository = classificationRepository;
        this.categoryRepository = categoryRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (classificationRepository.count() == 0) {
            seed("NAME_TYPE", "FIRST", "MIDDLE", "LAST");
            seed("ADDRESS_TYPE", "PERMANENT", "CURRENT");
            seed("CONTACT_TYPE", "MOBILE", "EMAIL");
            seed("ID_DOC_TYPE", "AADHAAR", "PAN", "PASSPORT", "DRIVING_LICENSE");
            seed("IDENTIFICATION_TYPE", "INTERNAL_REF", "KYC_REF");
        }
        if (categoryRepository.count() == 0) {
            categoryRepository.save(new CustomerCategory("REGULAR", "Regular", new BigDecimal("0.0000")));
            categoryRepository.save(new CustomerCategory("SENIOR_CITIZEN", "Senior Citizen", new BigDecimal("1.0000")));
            categoryRepository.save(new CustomerCategory("EMPLOYEE", "Employee", new BigDecimal("0.5000")));
            categoryRepository.save(new CustomerCategory("PREMIUM_USER", "Premium User", new BigDecimal("1.0000")));
        }
        // Added after the first seed, so it is inserted on its own into existing databases too.
        if (!categoryRepository.existsById("MILITARY")) {
            categoryRepository.save(new CustomerCategory("MILITARY", "Military", new BigDecimal("0.2500")));
        }
    }

    private void seed(String type, String... values) {
        for (String value : values) {
            CustomerClassification row = new CustomerClassification();
            row.setCstclTyp(type);
            row.setCstclTypValue(value);
            row.setCstclEfctvDt(BusinessTime.today());
            row.stamp("SYSTEM", "C");
            classificationRepository.save(row);
        }
    }
}
