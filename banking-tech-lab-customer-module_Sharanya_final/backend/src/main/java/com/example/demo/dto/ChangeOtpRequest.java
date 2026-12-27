package com.example.demo.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;

/** Body for /api/customer/{custId}/change-otp (newEmail only when the change sets a new email) and its /verify (code). */
public class ChangeOtpRequest {
    @Email private String newEmail;
    @Pattern(regexp = "\\d{6}", message = "Code must contain six digits") private String code;

    public String getNewEmail() { return newEmail; }
    public void setNewEmail(String newEmail) { this.newEmail = newEmail; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
