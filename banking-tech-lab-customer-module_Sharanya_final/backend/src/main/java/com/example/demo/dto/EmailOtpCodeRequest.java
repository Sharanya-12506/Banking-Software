package com.example.demo.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public class EmailOtpCodeRequest {
    @NotBlank @Email private String email;
    @Pattern(regexp = "\\d{6}", message = "Code must contain six digits") private String code;

    @Pattern(regexp = "\\+?\\d{10,15}", message = "Phone number must be 10 to 15 digits, with an optional leading +") private String phone;

    /** True (or omitted): the bank already created this customer, so email and phone must match its record. */
    private Boolean bankCustomer;

    public String getEmail() { return email; }
    public Boolean getBankCustomer() { return bankCustomer; }
    public void setBankCustomer(Boolean bankCustomer) { this.bankCustomer = bankCustomer; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
