package com.example.demo.repository;

import com.example.demo.entity.CustomerDetails;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface CustomerDetailsRepository extends JpaRepository<CustomerDetails, String> {

    /** Customers linked to this login (normally zero or one). Rows with crud "D" are logically deleted. */
    List<CustomerDetails> findByUsrId(Long usrId);

    /** Used to stop the same person being onboarded twice (once by an officer, once online). */
    List<CustomerDetails> findByCustFullNameIgnoreCaseAndCustBirthDt(String fullName, LocalDate dateOfBirth);

    @Query(value = "select c from CustomerDetails c "
            + "where c.custCrudVal <> 'D' "
            + "and (:status = '' or c.custSts = :status) "
            + "and (lower(c.custFullName) like lower(concat('%', :q, '%')) or lower(c.custId) like lower(concat('%', :q, '%')))",
            countQuery = "select count(c) from CustomerDetails c "
            + "where c.custCrudVal <> 'D' "
            + "and (:status = '' or c.custSts = :status) "
            + "and (lower(c.custFullName) like lower(concat('%', :q, '%')) or lower(c.custId) like lower(concat('%', :q, '%')))")
    /** Order comes from the Pageable's sort (CustomerService.search). */
    Page<CustomerDetails> searchCurrent(@Param("q") String q, @Param("status") String status, Pageable pageable);
}
