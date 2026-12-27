package com.example.demo.repository;

import com.example.demo.entity.NotificationLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, String> {

    List<NotificationLog> findByCustIdOrderByCreatedAtDesc(String custId);
}
