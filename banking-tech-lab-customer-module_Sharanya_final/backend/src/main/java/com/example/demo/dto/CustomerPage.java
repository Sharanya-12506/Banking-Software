package com.example.demo.dto;

import java.util.List;

public class CustomerPage {

    private List<CustomerProfile> content;

    private int page;

    private int size;

    private long totalElements;

    private int totalPages;

    public CustomerPage() {
    }

    public List<CustomerProfile> getContent() { return content; }
    public void setContent(List<CustomerProfile> v) { this.content = v; }

    public int getPage() { return page; }
    public void setPage(int v) { this.page = v; }

    public int getSize() { return size; }
    public void setSize(int v) { this.size = v; }

    public long getTotalElements() { return totalElements; }
    public void setTotalElements(long v) { this.totalElements = v; }

    public int getTotalPages() { return totalPages; }
    public void setTotalPages(int v) { this.totalPages = v; }

}
