package com.example.demo.repository;

import com.example.demo.entity.CustomerIdentification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CustomerIdentificationRepository extends JpaRepository<CustomerIdentification, Long> {

    List<CustomerIdentification> findByCustIdOrderByCstidIdAsc(String custId);

    /** Rows in force held by OTHER customers for the same identification type and item (see the proof-of-ID twin). */
    @Query("""
            select i from CustomerIdentification i
            where i.custId <> :custId
              and i.cstclId = :cstclId
              and upper(replace(replace(i.cstidIdItem, ' ', ''), '-', '')) = :normalisedValue
              and i.cstidCrudVal <> 'D'
              and i.cstidId = (select max(q.cstidId) from CustomerIdentification q
                               where q.custId = i.custId and q.cstclId = i.cstclId)
            """)
    List<CustomerIdentification> findInForceElsewhere(@Param("custId") String custId,
                                                      @Param("cstclId") Long cstclId,
                                                      @Param("normalisedValue") String normalisedValue);
}
