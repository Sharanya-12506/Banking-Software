package com.example.demo.repository;

import com.example.demo.entity.CustomerName;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CustomerNameRepository extends JpaRepository<CustomerName, Long> {

    List<CustomerName> findByCustIdOrderByCnmIdAsc(String custId);
}
