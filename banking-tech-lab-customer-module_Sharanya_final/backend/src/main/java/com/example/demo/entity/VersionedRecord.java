package com.example.demo.entity;

/**
 * Insert-only versioned row. A "current" value is never updated in place:
 * every change inserts a new row, and the row with the highest id for a given
 * key is the one in force. A crud value of "D" is a tombstone (logical delete).
 */
public interface VersionedRecord {
    Long getRowId();
    Long getClassificationId();
    String getCrudVal();
}
