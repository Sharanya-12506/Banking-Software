package com.example.demo.service;

import com.example.demo.entity.AuthUser;
import com.example.demo.entity.AuthUserHistory;
import com.example.demo.entity.AuditEntityListener;
import com.example.demo.repository.AuthUserHistoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthUserHistoryService {
    private final AuthUserHistoryRepository history;
    public AuthUserHistoryService(AuthUserHistoryRepository history) { this.history = history; }

    @Transactional
    public void record(AuthUser user) {
        AuthUserHistory snapshot = AuthUserHistory.snapshot(user);
        AuditEntityListener.stampNow(snapshot, null, snapshot.getAction());
        history.save(snapshot);
    }
}
