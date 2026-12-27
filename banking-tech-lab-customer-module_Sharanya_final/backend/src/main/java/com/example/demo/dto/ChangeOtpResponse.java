package com.example.demo.dto;

/** sentTo is the masked address the code went to; changeToken is returned by /verify and sent as X-Change-Token. */
public record ChangeOtpResponse(String sentTo, Integer expiresInSeconds, String changeToken) {}
