package com.example.demo.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import org.junit.jupiter.api.Test;

class AuditEntityListenerTest {
    private final AuditEntityListener listener = new AuditEntityListener();

    @Test
    void everyAuditedEntityUsesOneStampingListenerAndKeepsItsRecordIdOnUpdate() throws Exception {
        List<Supplier<Object>> entities = List.of(AuthUser::new, CustomerDetails::new, CustomerDetailsHistory::new,
                CustomerName::new, CustomerAddress::new, CustomerContactInfo::new, CustomerIdentification::new,
                CustomerProofOfId::new, CustomerClassification::new, AuthUserHistory::new);

        for (Supplier<Object> factory : entities) {
            Object row = factory.get();
            assertTrue(row.getClass().getAnnotation(EntityListeners.class) != null,
                    row.getClass().getSimpleName() + " must be listener stamped");
            listener.beforeInsert(row);
            String prefix = prefix(row);
            assertNotNull(value(row, prefix + "_USR_ID"));
            assertEquals("SYSTEM", value(row, prefix + "_WS_ID"));
            assertEquals(value(row, prefix + "_LOCAL_TS"), value(row, prefix + "_HOST_TS"));
            assertEquals(value(row, prefix + "_LOCAL_TS"), value(row, prefix + "_ACPT_TS"));
            LocalDateTime accepted = (LocalDateTime) value(row, prefix + "_ACPT_TS");
            String offsetColumn = row instanceof AuthUser
                    ? prefix + "_ACPT_TS_UTC_OSFT" : prefix + "_ACPT_TS_UTC_OFST";
            assertEquals(ZoneId.systemDefault().getRules().getOffset(accepted).getTotalSeconds(),
                    java.time.ZoneOffset.of((String) value(row, offsetColumn)).getTotalSeconds());
            assertEquals("C", value(row, prefix + "_CRUD_VAL"));
            String uuid = (String) value(row, prefix + "_UUID");
            assertNotNull(UUID.fromString(uuid));
            listener.beforeUpdate(row);
            assertEquals(uuid, value(row, prefix + "_UUID"));
            assertEquals("U", value(row, prefix + "_CRUD_VAL"));
            set(row, prefix + "_CRUD_VAL", "D");
            listener.beforeUpdate(row);
            assertEquals("D", value(row, prefix + "_CRUD_VAL"));
        }
    }

    private static String prefix(Object row) {
        if (row instanceof AuthUser) return "USR";
        if (row instanceof AuthUserHistory) return "USRH";
        if (row instanceof CustomerDetailsHistory) return "CUSTH";
        if (row instanceof CustomerDetails) return "CUST";
        if (row instanceof CustomerName) return "CNM";
        if (row instanceof CustomerAddress) return "CADR";
        if (row instanceof CustomerContactInfo) return "CCON";
        if (row instanceof CustomerIdentification) return "CSTID";
        if (row instanceof CustomerProofOfId) return "CPOI";
        return "CSTCL";
    }

    private static Object value(Object row, String column) throws Exception {
        Field f = findField(row, column); f.setAccessible(true); return f.get(row);
    }
    private static void set(Object row, String column, Object value) throws Exception {
        Field f = findField(row, column); f.setAccessible(true); f.set(row, value);
    }
    private static Field findField(Object row, String column) {
        for (Class<?> type = row.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                Column annotation = field.getAnnotation(Column.class);
                if (annotation != null && annotation.name().equalsIgnoreCase(column)) return field;
            }
        }
        throw new IllegalArgumentException(column);
    }
}
