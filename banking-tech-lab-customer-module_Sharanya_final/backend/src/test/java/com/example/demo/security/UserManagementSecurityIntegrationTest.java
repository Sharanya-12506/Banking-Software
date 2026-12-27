package com.example.demo.security;

import com.example.demo.entity.AuthUser;
import com.example.demo.entity.AuthUserHistory;
import com.example.demo.repository.AuthUserRepository;
import com.example.demo.repository.AuthUserHistoryRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.SimpleMailMessage;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests for POST /api/auth/users through the REAL security
 * filter chain (JwtAuthenticationFilter + SecurityConfig's
 * authorizeHttpRequests rules) — unlike AuthControllerTest, which uses a
 * standalone MockMvc with no security filters attached at all and so can't
 * exercise 401/403 behavior.
 *
 * CUSTOMER/BANK_OFFICER/ADMIN rows are seeded directly via the repository
 * and real tokens are minted via JwtService, rather than going through
 * /api/auth/register + /api/auth/login, so each test stays focused on
 * authorization rather than re-testing login itself.
 *
 * Since AuthController is a real, fully-wired Spring bean here (unlike
 * AuthControllerTest's standalone MockMvc), this suite exercises BOTH
 * authorization layers at once (B4.2): SecurityConfig's URL-pattern rule
 * AND the @PreAuthorize("hasRole('ADMIN')") on createUser() itself. All
 * three roles (CUSTOMER, BANK_OFFICER, ADMIN) are tested explicitly below,
 * per the WBS note on B4.2. See CurrentUserContextTest for role-resolution
 * unit tests that don't need the full Spring context.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class UserManagementSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthUserRepository authUserRepository;

    @Autowired
    private AuthUserHistoryRepository authUserHistoryRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private com.example.demo.repository.CustomerClassificationRepository classificationRepository;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private JavaMailSender mailSender;

    @Value("${jwt.secret}")
    private String jwtSecret;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private String adminToken;
    private String bankOfficerToken;
    private String customerToken;

    @BeforeEach
    void setUp() {
        adminToken = jwtService.generateToken(seedUser("existing_admin", "ADMIN"), "ADMIN");
        bankOfficerToken = jwtService.generateToken(seedUser("existing_officer", "BANK_OFFICER"), "BANK_OFFICER");
        customerToken = jwtService.generateToken(seedUser("existing_customer", "CUSTOMER"), "CUSTOMER");
    }

    private String seedUser(String username, String role) {
        LocalDateTime now = LocalDateTime.now();
        AuthUser user = new AuthUser();
        user.setUsrUsername(username);
        user.setUsrEmail(username + "@example.com");
        user.setUsrPasswordHash(passwordEncoder.encode("Password123!"));
        user.setUsrRole(role);
        user.setUsrSts("ACTIVE");
        user.setUsrUsrId(username);
        user.setUsrWsId("WS_DEFAULT");
        user.setUsrLocalTs(now);
        user.setUsrHostTs(now);
        user.setUsrPrgmId("TEST_SEED");
        user.setUsrAcptTs(now);
        user.setUsrAcptTsUtcOsft("+00:00");
        user.setUsrUuid(UUID.randomUUID().toString());
        user.setUsrCrudVal("C");
        authUserRepository.save(user);
        return username;
    }

    private Map<String, String> newOfficerBody(String username) {
        return Map.of(
                "username", username,
                "email", username + "@bank.com",
                "password", "Bank@123456",
                "role", "BANK_OFFICER"
        );
    }

    @Test
    void adminCanCreateBankOfficer() throws Exception {
        mockMvc.perform(post("/api/auth/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfficerBody("new_officer_1"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("BANK_OFFICER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void adminCanCreateAnotherAdmin() throws Exception {
        Map<String, String> body = Map.of(
                "username", "new_admin_1",
                "email", "new_admin_1@bank.com",
                "password", "Admin@123456",
                "role", "ADMIN"
        );

        mockMvc.perform(post("/api/auth/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void adminCreatedOfficerIsAttributedAndStampedWithAHistorySnapshot() throws Exception {
        mockMvc.perform(post("/api/auth/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfficerBody("audited_officer"))))
                .andExpect(status().isCreated());

        AuthUser user = authUserRepository.findByUsrUsername("audited_officer").orElseThrow();
        assertEquals("existing_admin", user.getUsrUsrId());
        assertEquals("127.0.0.1", user.getUsrWsId());
        assertEquals(ZoneId.systemDefault().getRules().getOffset(user.getUsrAcptTs()).getTotalSeconds(),
                parseOffsetSeconds(user.getUsrAcptTsUtcOsft()));
        assertEquals(user.getUsrLocalTs(), user.getUsrHostTs());
        assertEquals(user.getUsrLocalTs(), user.getUsrAcptTs());
        assertEquals("ADMIN_USER_MANAGEMENT", user.getUsrPrgmId());

        AuthUserHistory history = authUserHistoryRepository.findAll().stream()
                .filter(row -> row.getUsername().equals("audited_officer")).findFirst().orElseThrow();
        assertEquals("C", history.getAction());
        assertEquals("existing_admin", history.getActor());
        assertEquals("127.0.0.1", history.getWorkstation());
        assertEquals("ADMIN_USER_MANAGEMENT", history.getProgramId());
        assertNotEquals(user.getUsrUuid(), history.getUuid());
    }

    private static int parseOffsetSeconds(String offset) {
        java.time.ZoneOffset parsed = java.time.ZoneOffset.of(offset);
        return parsed.getTotalSeconds();
    }

    @Test
    void customerCannotCreateUsers() throws Exception {
        mockMvc.perform(post("/api/auth/users")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfficerBody("new_officer_2"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void bankOfficerCannotCreateUsers() throws Exception {
        mockMvc.perform(post("/api/auth/users")
                        .header("Authorization", "Bearer " + bankOfficerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfficerBody("new_officer_3"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void missingTokenCannotCreateUsers() throws Exception {
        mockMvc.perform(post("/api/auth/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfficerBody("new_officer_4"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidTokenCannotCreateUsers() throws Exception {
        mockMvc.perform(post("/api/auth/users")
                        .header("Authorization", "Bearer this.is.not.a.valid.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfficerBody("new_officer_5"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenCannotCreateUsers() throws Exception {
        String expiredAdminToken = new JwtService(jwtSecret, -60_000)
                .generateToken("existing_admin", "ADMIN");

        mockMvc.perform(post("/api/auth/users")
                        .header("Authorization", "Bearer " + expiredAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfficerBody("new_officer_expired"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Missing, invalid, or expired authentication token"));
        assertFalse(authUserRepository.existsByUsrUsername("new_officer_expired"));
    }

    @Test
    void disabledUserTokenCannotCreateUsers() throws Exception {
        AuthUser admin = authUserRepository.findByUsrUsername("existing_admin").orElseThrow();
        admin.setUsrSts("DISABLED");
        authUserRepository.save(admin);

        mockMvc.perform(post("/api/auth/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfficerBody("new_officer_disabled_admin"))))
                .andExpect(status().isUnauthorized());
        assertFalse(authUserRepository.existsByUsrUsername("new_officer_disabled_admin"));
    }

    @Test
    void deletedUserTokenCannotCreateUsers() throws Exception {
        AuthUser admin = authUserRepository.findByUsrUsername("existing_admin").orElseThrow();
        authUserRepository.delete(admin);
        authUserRepository.flush();

        mockMvc.perform(post("/api/auth/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfficerBody("new_officer_deleted_admin"))))
                .andExpect(status().isUnauthorized());
        assertFalse(authUserRepository.existsByUsrUsername("new_officer_deleted_admin"));
    }

    @Test
    void duplicateUsernameIsRejectedEvenForAdmin() throws Exception {
        mockMvc.perform(post("/api/auth/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newOfficerBody("existing_admin"))))
                .andExpect(status().isConflict());
    }

    /** The bank's own record for a customer: an officer creates it with the email and mobile the customer must register with. */
    private void officerCreatesCustomerWithContacts(String email, String mobile) throws Exception {
        Map<String, Object> body = Map.of(
                "custType", "INDIVIDUAL", "fullName", "Public Customer", "dateOfBirth", "1990-01-01", "gender", "OTHER",
                "addresses", java.util.List.of(Map.of("classificationId", classId("ADDRESS_TYPE", "PERMANENT"), "value", "1 Branch Road")),
                "contacts", java.util.List.of(
                        Map.of("classificationId", classId("CONTACT_TYPE", "MOBILE"), "value", mobile, "startDate", "2026-10-14"),
                        Map.of("classificationId", classId("CONTACT_TYPE", "EMAIL"), "value", email, "startDate", "2026-10-14")),
                "proofOfIds", java.util.List.of(Map.of("classificationId", classId("ID_DOC_TYPE", "PAN"), "value", "ABCDE1234F",
                        "startDate", "2026-10-14", "effectiveDate", "2026-10-14")));
        mockMvc.perform(post("/api/customer")
                        .header("Authorization", "Bearer " + bankOfficerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated());
    }

    private Long classId(String type, String value) {
        return classificationRepository.findAllByOrderByCstclIdAsc().stream()
                .filter(c -> type.equals(c.getCstclTyp()) && value.equals(c.getCstclTypValue()))
                .map(com.example.demo.entity.CustomerClassification::getCstclId)
                .findFirst().orElseThrow();
    }

    @Test
    void registrationIsRefusedBeforeAnyOtpWhenEmailOrPhoneDoNotMatchTheBankRecord() throws Exception {
        officerCreatesCustomerWithContacts("public_customer_2@example.com", "9876543211");

        for (Map<String, String> body : java.util.List.of(
                Map.of("email", "someone.else@example.com", "phone", "9876543211"),
                Map.of("email", "public_customer_2@example.com", "phone", "9000000000"))) {
            mockMvc.perform(post("/api/auth/email-otp/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(body)))
                    .andExpect(status().isBadRequest());
        }
        org.mockito.Mockito.verifyNoInteractions(mailSender);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "public_customer_2", "email", "public_customer_2@example.com",
                                "phone", "9000000000", "password", "Password123!", "emailVerificationToken", "x"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("phone number does not match")));
        assertFalse(authUserRepository.existsByUsrUsername("public_customer_2"));
    }

    @Test
    void secondCustomerCannotRegisterWithAnEmailThatAlreadyHasAnAccount() throws Exception {
        officerCreatesCustomerWithContacts("existing_customer@example.com", "9876543212");

        // seedUser gave "existing_customer" the email existing_customer@example.com
        mockMvc.perform(post("/api/auth/email-otp/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "Existing_Customer@example.com", "phone", "9876543212"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("already registered")));
        org.mockito.Mockito.verifyNoInteractions(mailSender);
    }

    @Test
    void registerAndLoginRemainPublic_NoTokenNeeded() throws Exception {
        officerCreatesCustomerWithContacts("public_customer_1@example.com", "9876543210");
        mockMvc.perform(post("/api/auth/email-otp/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "public_customer_1@example.com", "phone", "9876543210"))))
                .andExpect(status().isNoContent());

        ArgumentCaptor<SimpleMailMessage> emailCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        org.mockito.Mockito.verify(mailSender).send(emailCaptor.capture());
        String emailText = emailCaptor.getValue().getText();
        String code = java.util.regex.Pattern.compile("\\b(\\d{6})\\b").matcher(emailText).results()
                .map(result -> result.group(1)).findFirst().orElseThrow();
        String wrongCode = "000000".equals(code) ? "000001" : "000000";

        mockMvc.perform(post("/api/auth/email-otp/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "public_customer_1@example.com", "phone", "9876543210"))))
                .andExpect(status().isTooManyRequests());

        Map<String, String> loginBody = Map.of(
                "username", "public_customer_1",
                "phone", "9876543210",
                "password", "Password123!"
        );
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "public_customer_1", "email", "public_customer_1@example.com",
                                "phone", "9876543210", "password", "Password123!"))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/auth/email-otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "public_customer_1@example.com", "code", wrongCode))))
                .andExpect(status().isBadRequest());

        var verification = mockMvc.perform(post("/api/auth/email-otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "public_customer_1@example.com", "code", code))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationToken").isNotEmpty())
                .andReturn();
        String verificationToken = objectMapper.readTree(verification.getResponse().getContentAsString())
                .get("verificationToken").asText();

        Map<String, String> registerBody = Map.of(
                "username", "public_customer_1", "email", "public_customer_1@example.com",
                "phone", "9876543210", "password", "Password123!", "emailVerificationToken", verificationToken);
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registerBody)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginBody)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }
}
