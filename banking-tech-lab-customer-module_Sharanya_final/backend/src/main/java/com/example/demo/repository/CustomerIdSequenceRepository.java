package com.example.demo.repository;

import com.example.demo.entity.CustomerIdSequence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CustomerIdSequenceRepository extends JpaRepository<CustomerIdSequence, Long> {
}
