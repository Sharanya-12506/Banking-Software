package com.example.demo.dto;

public class CurrentUserDto {

    private Long userId;

    private String username;

    private String role;

    private String custId;

    public CurrentUserDto() {
    }

    public Long getUserId() { return userId; }
    public void setUserId(Long v) { this.userId = v; }

    public String getUsername() { return username; }
    public void setUsername(String v) { this.username = v; }

    public String getRole() { return role; }
    public void setRole(String v) { this.role = v; }

    public String getCustId() { return custId; }
    public void setCustId(String v) { this.custId = v; }

}
