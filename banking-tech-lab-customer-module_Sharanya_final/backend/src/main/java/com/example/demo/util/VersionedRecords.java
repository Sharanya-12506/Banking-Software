package com.example.demo.util;

import com.example.demo.entity.VersionedRecord;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Helpers for reading insert-only (versioned) tables. */
public final class VersionedRecords {

    private VersionedRecords() {
    }

    /**
     * @param rowsAscending every version of a customer's rows, ordered by row id ascending
     * @return the row in force for each classification (the last one inserted), minus logical deletes
     */
    public static <T extends VersionedRecord> List<T> current(List<T> rowsAscending) {
        Map<Long, T> latest = new LinkedHashMap<>();
        for (T row : rowsAscending) {
            latest.put(row.getClassificationId(), row);
        }
        List<T> result = new ArrayList<>();
        for (T row : latest.values()) {
            if (!"D".equals(row.getCrudVal())) {
                result.add(row);
            }
        }
        return result;
    }
}
