package com.example.demo.repository;

import com.example.demo.entity.LoginChangeLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoginChangeLogRepository extends JpaRepository<LoginChangeLog, Long> {
    java.util.List<LoginChangeLog> findByUsrIdOrderByIdAsc(Long usrId);
}
