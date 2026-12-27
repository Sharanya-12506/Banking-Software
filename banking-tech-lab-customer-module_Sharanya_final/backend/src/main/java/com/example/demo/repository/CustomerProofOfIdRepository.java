package com.example.demo.repository;

import com.example.demo.entity.CustomerProofOfId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CustomerProofOfIdRepository extends JpaRepository<CustomerProofOfId, Long> {

    List<CustomerProofOfId> findByCustIdOrderByCpoiIdAsc(String custId);

    /**
     * Rows in force (latest per customer + ID type, not a logical delete) held by OTHER customers for the same
     * ID type and value. {@code normalisedValue} must already be upper-case with spaces and hyphens removed.
     */
    @Query("""
            select p from CustomerProofOfId p
            where p.custId <> :custId
              and p.cstclId = :cstclId
              and upper(replace(replace(p.cpoiValue, ' ', ''), '-', '')) = :normalisedValue
              and p.cpoiCrudVal <> 'D'
              and p.cpoiId = (select max(q.cpoiId) from CustomerProofOfId q
                              where q.custId = p.custId and q.cstclId = p.cstclId)
            """)
    List<CustomerProofOfId> findInForceElsewhere(@Param("custId") String custId,
                                                 @Param("cstclId") Long cstclId,
                                                 @Param("normalisedValue") String normalisedValue);
}
