package com.banklab.calculator.service;

import com.banklab.calculator.TestSettings;
import com.banklab.calculator.auth.DevUserStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The profile's facts decide WOMEN / SENIOR / SUPER_SENIOR; a staff category only adds the others. */
class CustomerProfileServiceTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-10-25");
    private final CustomerProfileService service =
            new CustomerProfileService(TestSettings.local("PROFILE"), new DevUserStore());
    private final ObjectMapper json = new ObjectMapper();

    private List<String> of(String gender, String dob, String category) throws Exception {
        return service.categoriesFromProfile(json.readTree(
                "{\"gender\":\"" + gender + "\",\"dateOfBirth\":\"" + dob + "\",\"custCategoryCode\":\"" + category + "\"}"),
                TODAY);
    }

    @Test
    void aWomanOf66IsWomenAndSenior() throws Exception {
        assertEquals(List.of("WOMEN", "SENIOR"), of("FEMALE", "1960-05-10", "REGULAR"));
    }

    @Test
    void aManOf82InTheMilitaryIsSeniorSuperSeniorAndMilitary() throws Exception {
        assertEquals(List.of("SENIOR", "SUPER_SENIOR", "MILITARY"), of("MALE", "1944-01-01", "MILITARY"));
    }

    @Test
    void aStaffTagNeverGrantsAFactBasedCategory() throws Exception {
        assertEquals(List.of(), of("MALE", "1991-01-01", "SENIOR_CITIZEN"));
        assertEquals(List.of(), of("MALE", "1991-01-01", "WOMEN"));
        assertEquals(List.of("PREMIUM_USER"), of("MALE", "1991-01-01", "PREMIUM_USER"));
    }

    @Test
    void the60thBirthdayCounts() throws Exception {
        assertEquals(List.of("SENIOR"), of("MALE", "1966-10-25", "REGULAR"));
        assertEquals(List.of(), of("MALE", "1966-10-26", "REGULAR"));
    }
}
