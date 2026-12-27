package com.example.demo.dto;

import java.util.List;

/** Outcome of POST /api/customer/bulk-generate. */
public class BulkGenerateResult {

    private int requested;
    private int created;
    private int failed;
    private String firstCustId;
    private String lastCustId;
    private List<String> errors;

    public BulkGenerateResult() {
    }

    public int getRequested() { return requested; }
    public void setRequested(int v) { this.requested = v; }

    public int getCreated() { return created; }
    public void setCreated(int v) { this.created = v; }

    public int getFailed() { return failed; }
    public void setFailed(int v) { this.failed = v; }

    public String getFirstCustId() { return firstCustId; }
    public void setFirstCustId(String v) { this.firstCustId = v; }

    public String getLastCustId() { return lastCustId; }
    public void setLastCustId(String v) { this.lastCustId = v; }

    public List<String> getErrors() { return errors; }
    public void setErrors(List<String> v) { this.errors = v; }

}
