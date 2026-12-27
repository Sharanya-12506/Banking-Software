package com.example.demo.repository;

import com.example.demo.entity.AuthUserHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuthUserHistoryRepository extends JpaRepository<AuthUserHistory, Long> {
    java.util.List<AuthUserHistory> findByUsrIdOrderByRowIdAsc(Long usrId);
}
