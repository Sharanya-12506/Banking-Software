package com.example.demo.repository;

import com.example.demo.entity.CustomerContactInfo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CustomerContactInfoRepository extends JpaRepository<CustomerContactInfo, Long> {

    List<CustomerContactInfo> findByCustIdOrderByCconIdAsc(String custId);

    /** Candidate rows for the pre-registration check; callers must still confirm the row is the customer's current one. */
    @Query("select distinct c.custId from CustomerContactInfo c where lower(trim(c.cconValue)) = :value")
    List<String> findCustIdsByLowerValue(@Param("value") String value);

    @Query("select distinct c.custId from CustomerContactInfo c "
            + "where replace(replace(trim(c.cconValue), ' ', ''), '-', '') = :value")
    List<String> findCustIdsByCompactValue(@Param("value") String value);
}
