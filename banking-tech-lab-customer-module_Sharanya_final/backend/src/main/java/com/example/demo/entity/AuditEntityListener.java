package com.example.demo.entity;

import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Applies the shared audit policy at persistence time so audited rows cannot bypass stamping. */
public class AuditEntityListener {

    private static final ThreadLocal<Set<Object>> PRESTAMPED = ThreadLocal.withInitial(
            () -> Collections.newSetFromMap(new IdentityHashMap<>()));

    @PrePersist
    public void beforeInsert(Object entity) {
        stamp(entity, true);
    }

    @PreUpdate
    public void beforeUpdate(Object entity) {
        stamp(entity, false);
    }

    private void stamp(Object entity, boolean insert) {
        Set<Object> prepared = PRESTAMPED.get();
        if (prepared.remove(entity)) {
            if (prepared.isEmpty()) PRESTAMPED.remove();
            return;
        }
        if (prepared.isEmpty()) PRESTAMPED.remove();
        stampFields(entity, null, insert ? "C" : null, insert);
    }

    /** Stamps before save while the request identity is available; the JPA callback is the safety net. */
    public static void stampNow(Object entity, String actingUser, String action) {
        stampFields(entity, actingUser, action, true);
        PRESTAMPED.get().add(entity);
    }

    private static void stampFields(Object entity, String actingUser, String action, boolean insert) {
        String tablePrefix = tablePrefix(entity);
        HttpServletRequest request = request();
        String actor = actingUser == null || actingUser.isBlank() ? actor(entity, request) : actingUser;
        String workstation = workstation(request);
        LocalDateTime now = LocalDateTime.now();
        int seconds = ZoneId.systemDefault().getRules().getOffset(now).getTotalSeconds();
        String offset = String.format("%s%02d:%02d", seconds < 0 ? "-" : "+", Math.abs(seconds) / 3600,
                Math.abs(seconds) % 3600 / 60);

        set(entity, tablePrefix + "_USR_ID", actor);
        set(entity, tablePrefix + "_WS_ID", workstation);
        set(entity, tablePrefix + "_LOCAL_TS", now);
        set(entity, tablePrefix + "_HOST_TS", now);
        set(entity, tablePrefix + "_ACPT_TS", now);
        set(entity, tablePrefix + "_ACPT_TS_UTC_OFST", offset);
        set(entity, tablePrefix + "_ACPT_TS_UTC_OSFT", offset);
        if (value(entity, tablePrefix + "_UUID") == null) {
            set(entity, tablePrefix + "_UUID", UUID.randomUUID().toString());
        }
        set(entity, tablePrefix + "_PRGM_ID", program(request, entity));
        String existingAction = (String) value(entity, tablePrefix + "_CRUD_VAL");
        if (action != null) set(entity, tablePrefix + "_CRUD_VAL", action);
        else if (insert && (existingAction == null || existingAction.isBlank())) set(entity, tablePrefix + "_CRUD_VAL", "C");
        else if (!insert && !"D".equalsIgnoreCase(existingAction)) set(entity, tablePrefix + "_CRUD_VAL", "U");
    }

    private static String tablePrefix(Object entity) {
        if (entity instanceof AuthUser) return "USR";
        if (entity instanceof AuthUserHistory) return "USRH";
        if (entity instanceof CustomerDetailsHistory) return "CUSTH";
        if (entity instanceof CustomerDetails) return "CUST";
        if (entity instanceof CustomerName) return "CNM";
        if (entity instanceof CustomerAddress) return "CADR";
        if (entity instanceof CustomerContactInfo) return "CCON";
        if (entity instanceof CustomerIdentification) return "CSTID";
        if (entity instanceof CustomerProofOfId) return "CPOI";
        if (entity instanceof CustomerClassification) return "CSTCL";
        throw new IllegalArgumentException();
    }

    private static Object value(Object entity, String columnName) {
        Field field = field(entity, columnName);
        if (field == null) return null;
        try { field.setAccessible(true); return field.get(entity); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    private static void set(Object entity, String columnName, Object value) {
        Field field = field(entity, columnName);
        if (field == null) return;
        try { field.setAccessible(true); field.set(entity, value); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    private static Field field(Object entity, String columnName) {
        for (Class<?> type = entity.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                Column column = field.getAnnotation(Column.class);
                if (column != null && column.name().equalsIgnoreCase(columnName)) return field;
            }
        }
        return null;
    }

    private static String actor(Object entity, HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())) return auth.getName();
        if (request != null && entity instanceof AuthUser user && user.getUsrUsername() != null) return user.getUsrUsername();
        return "SYSTEM";
    }

    private static HttpServletRequest request() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) return null;
        return attrs.getRequest();
    }

    /** Honors X-Forwarded-For only when the direct peer is explicitly trusted. */
    private static String workstation(HttpServletRequest request) {
        if (request == null) return "SYSTEM";
        String peer = request.getRemoteAddr();
        String trusted = System.getenv("AUDIT_TRUSTED_PROXIES");
        if (trusted == null || trusted.isBlank() || !java.util.Arrays.stream(trusted.split(","))
                .map(String::trim).anyMatch(peer::equals)) return peer;
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank()) return peer;
        String[] chain = forwarded.split(",");
        for (int i = chain.length - 1; i >= 0; i--) {
            String candidate = chain[i].trim();
            if (candidate.isEmpty() || java.util.Arrays.stream(trusted.split(","))
                    .map(String::trim).anyMatch(candidate::equals)) continue;
            if (!candidate.matches("[0-9a-fA-F:.]+")) return peer;
            try { return InetAddress.getByName(candidate).getHostAddress(); }
            catch (UnknownHostException ignored) { return peer; }
        }
        return peer;
    }

    private static String program(HttpServletRequest request, Object entity) {
        if (request == null) return entity instanceof AuthUser || entity instanceof AuthUserHistory ? "ADMIN_BOOTSTRAP" : "SYSTEM";
        String uri = request.getRequestURI();
        if (uri.contains("/staff/logins/")) return "LOGIN_LINKING";
        if (uri.contains("password") || uri.contains("reset")) return "PASSWORD_RESET";
        if ((entity instanceof AuthUser || entity instanceof AuthUserHistory) && (uri.contains("/staff/") || uri.contains("/admin/") || uri.endsWith("/users"))) return "ADMIN_USER_MANAGEMENT";
        if (entity instanceof AuthUser || entity instanceof AuthUserHistory) return "REGISTRATION_MODULE";
        return "CUSTOMER_MODULE";
    }
}
