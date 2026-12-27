package com.example.demo.repository;

import com.example.demo.entity.CustomerDetailsHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CustomerDetailsHistoryRepository extends JpaRepository<CustomerDetailsHistory, Long> {

    List<CustomerDetailsHistory> findByCustIdOrderByCusthRowIdAsc(String custId);
}
