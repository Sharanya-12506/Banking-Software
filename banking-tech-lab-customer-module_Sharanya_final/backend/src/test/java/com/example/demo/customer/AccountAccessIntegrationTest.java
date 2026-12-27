package com.example.demo.customer;

import com.example.demo.entity.AuthUser;
import com.example.demo.entity.AuthUserHistory;
import com.example.demo.entity.CustomerClassification;
import com.example.demo.repository.AuthUserRepository;
import com.example.demo.repository.AuthUserHistoryRepository;
import com.example.demo.repository.CustomerClassificationRepository;
import com.example.demo.repository.LoginChangeLogRepository;
import com.example.demo.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sign-in with a username (any case), email or customer ID; username rules; forgot password; and the officer's
 * "link an existing login" tools (search, match check, correct or close an abandoned login).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AccountAccessIntegrationTest {

    private static final String GENERIC_RESET = "If an account exists for this email, we've sent a code";

    @Autowired private MockMvc mockMvc;
    @Autowired private AuthUserRepository users;
    @Autowired private AuthUserHistoryRepository userHistory;
    @Autowired private CustomerClassificationRepository classifications;
    @Autowired private LoginChangeLogRepository changeLog;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @MockitoBean private JavaMailSender mailSender;

    private final ObjectMapper json = new ObjectMapper();
    private String officerToken;

    @BeforeEach
    void setUp() {
        officerToken = jwtService.generateToken(login("a_officer", "a_officer@example.com", "9000000001", "BANK_OFFICER").getUsrUsername(),
                "BANK_OFFICER");
    }

    // ------------------------------------------------------------------ sign-in

    @Test
    void signInAcceptsTheUsernameInAnyCaseTheEmailOrTheCustomerId() throws Exception {
        AuthUser priya = login("Priya_K", "priya@example.com", "9876543210", "CUSTOMER");
        signIn("  priya_k ", "Password123!").andExpect(status().isOk());
        signIn("PRIYA@Example.com", "Password123!").andExpect(status().isOk());
        signIn("priya@example.com", "wrong-password").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));

        String custId = createCustomer("Priya Kumar", "priya@example.com", "+919876543210", priya.getUsrId())
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = json.readTree(custId).get("custId").asText();
        signIn(id.toLowerCase(), "Password123!").andExpect(status().isOk()).andExpect(jsonPath("$.role").value("CUSTOMER"));
        // a customer ID that isn't linked to a login is just wrong details
        signIn("CUST99999999", "Password123!").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void theLockoutFollowsTheAccountWhicheverIdentifierIsTyped() throws Exception {
        login("lock_me", "lock.me@example.com", "9876500001", "CUSTOMER");
        signIn("lock_me", "nope").andExpect(status().isUnauthorized());
        signIn("LOCK_ME", "nope").andExpect(status().isUnauthorized());
        signIn("lock.me@example.com", "nope").andExpect(status().isUnauthorized());
        signIn("lock.me@example.com", "Password123!").andExpect(status().isTooManyRequests());
    }

    @Test
    void newUsernamesAreCaseFreeFollowTheRulesAndCannotLookLikeACustomerId() throws Exception {
        login("Meera", "meera@example.com", "9876500002", "CUSTOMER");
        register("meera").andExpect(status().isConflict());
        register("CUST00000123").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("customer ID")));
        register("bad name!").andExpect(status().isBadRequest());
        register("ab").andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ forgot password

    @Test
    void passwordResetAnswersTheSameForUnknownEmailsAndTheCodeWorksOnce() throws Exception {
        AuthUser user = login("reset_me", "reset.me@example.com", "9876500003", "CUSTOMER");
        // lock the account first: the reset must lift the lockout
        for (int i = 0; i < 3; i++) signIn("reset_me", "wrong").andExpect(status().isUnauthorized());

        reset("send", Map.of("email", "nobody@example.com")).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(GENERIC_RESET));
        Mockito.verify(mailSender, Mockito.never()).send(Mockito.any(SimpleMailMessage.class));

        reset("send", Map.of("email", "Reset.Me@example.com")).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(GENERIC_RESET));
        String code = lastCode();
        // asking again at once is limited, for a known and an unknown address alike
        reset("send", Map.of("email", "reset.me@example.com")).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_RESEND_WAIT"));
        reset("send", Map.of("email", "nobody@example.com")).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_RESEND_WAIT"));

        String wrong = code.equals("000000") ? "111111" : "000000";
        reset("verify", Map.of("email", "reset.me@example.com", "code", wrong)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_INVALID"));
        String token = json.readTree(reset("verify", Map.of("email", "reset.me@example.com", "code", code))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("resetToken").asText();
        reset("verify", Map.of("email", "reset.me@example.com", "code", code)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_INVALID"));

        reset("complete", Map.of("email", "reset.me@example.com", "resetToken", token, "newPassword", "short"))
                .andExpect(status().isBadRequest());
        reset("complete", Map.of("email", "reset.me@example.com", "resetToken", token, "newPassword", "NewSecret#2026"))
                .andExpect(status().isNoContent());
        reset("complete", Map.of("email", "reset.me@example.com", "resetToken", token, "newPassword", "Another#2026"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OTP_EXPIRED"));

        signIn("reset_me", "Password123!").andExpect(status().isUnauthorized());
        signIn("reset_me", "NewSecret#2026").andExpect(status().isOk());
        assertTrue(lastMail().getSubject().contains("password was changed"));
        assertTrue(passwordEncoder.matches("NewSecret#2026", users.findById(user.getUsrId()).orElseThrow().getUsrPasswordHash()));
    }

    @Test
    void aRegistrationCodeCannotResetAPassword() throws Exception {
        login("reg_vs_reset", "both@example.com", "9876500004", "CUSTOMER");
        mockMvc.perform(post("/api/auth/email-otp/send").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"fresh.person@example.com\",\"bankCustomer\":false}")).andExpect(status().isNoContent());
        String registrationCode = lastCode();
        reset("send", Map.of("email", "both@example.com")).andExpect(status().isAccepted());
        reset("verify", Map.of("email", "fresh.person@example.com", "code", registrationCode))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OTP_INVALID"));
    }

    @Test
    void tooManyWrongCodesStopTheResetCode() throws Exception {
        login("many_tries", "many@example.com", "9876500005", "CUSTOMER");
        reset("send", Map.of("email", "many@example.com")).andExpect(status().isAccepted());
        String code = lastCode();
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 4; i++) {
            reset("verify", Map.of("email", "many@example.com", "code", wrong)).andExpect(jsonPath("$.code").value("OTP_INVALID"));
        }
        reset("verify", Map.of("email", "many@example.com", "code", wrong)).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_TOO_MANY_ATTEMPTS"));
        reset("verify", Map.of("email", "many@example.com", "code", code)).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_TOO_MANY_ATTEMPTS"));
    }

    // ------------------------------------------------------------------ linking an existing login

    @Test
    void officersFindUnlinkedCustomerLoginsAndBothDetailsMustMatchToLinkOne() throws Exception {
        AuthUser rahul = login("rahul_v", "rahul@example.com", "9876543211", "CUSTOMER");
        login("rahul_staff", "rahul.staff@example.com", "9000000002", "BANK_OFFICER");

        mockMvc.perform(staff(get("/api/staff/logins").param("q", "RAHUL")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].username").value(hasItem("rahul_v")))
                .andExpect(jsonPath("$[*].username").value(not(hasItem("rahul_staff"))))
                .andExpect(jsonPath("$[0].email").value("r***@example.com"))
                .andExpect(jsonPath("$[0].phone").value("******3211"));

        match(rahul, "", "").andExpect(jsonPath("$.state").value("INCOMPLETE"));
        match(rahul, " Rahul@Example.com ", "+91 98765-43211").andExpect(jsonPath("$.state").value("MATCH"));
        match(rahul, "rahul@example.com", "9876543299").andExpect(jsonPath("$.state").value("MISMATCH"))
                .andExpect(jsonPath("$.message").value("The login's phone number doesn't match the customer's."));

        // the same check runs again on save: nothing is created
        createCustomer("Rahul Verma", "rahul@example.com", "9876543299", rahul.getUsrId())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The login's phone number doesn't match the customer's."));
        createCustomer("Rahul Verma", "rahul@example.com", "+919876543211", rahul.getUsrId()).andExpect(status().isCreated());

        // once linked it is no longer offered and can't be changed or closed
        mockMvc.perform(staff(get("/api/staff/logins").param("q", "rahul_v"))).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(staff(post("/api/staff/logins/" + rahul.getUsrId() + "/close")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"test\"}")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LOGIN_LINKED"));
        // customers can't use these tools
        String customerToken = jwtService.generateToken("rahul_v", "CUSTOMER");
        mockMvc.perform(get("/api/staff/logins").param("q", "rahul").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void anAbandonedLoginCanBeCorrectedWithACodeToTheNewEmailOrClosedToFreeItsDetails() throws Exception {
        AuthUser old = login("old_login", "old.address@example.com", "9876500006", "CUSTOMER");

        mockMvc.perform(staff(post("/api/staff/logins/" + old.getUsrId() + "/email-code")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"new.address@example.com\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.sentTo").value("n***@example.com"));
        String code = lastCode();
        assertEquals("new.address@example.com", lastMail().getTo()[0]);
        correct(old, Map.of("email", "new.address@example.com", "code", "999999".equals(code) ? "000000" : "999999"))
                .andExpect(jsonPath("$.code").value("OTP_INVALID"));
        correct(old, Map.of("email", "new.address@example.com", "code", code, "phone", "9876500007"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.username").value("old_login"));
        users.flush();
        AuthUser updated = users.findById(old.getUsrId()).orElseThrow();
        assertEquals("new.address@example.com", updated.getUsrEmail());
        assertEquals("9876500007", updated.getUsrPhone());
        assertEquals("U", updated.getUsrCrudVal());
        assertEquals("a_officer", updated.getUsrUsrId());
        List<AuthUserHistory> snapshots = userHistory.findByUsrIdOrderByRowIdAsc(old.getUsrId());
        assertEquals("U", snapshots.get(snapshots.size() - 1).getAction());
        assertEquals("a_officer", snapshots.get(snapshots.size() - 1).getActor());
        assertEquals("LOGIN_LINKING", snapshots.get(snapshots.size() - 1).getProgramId());
        assertEquals(List.of("EMAIL_CHANGED", "PHONE_CHANGED"),
                changeLog.findByUsrIdOrderByIdAsc(old.getUsrId()).stream().map(l -> l.getAction()).toList());
        signIn("old_login", "Password123!").andExpect(status().isOk()); // keeps username and password

        mockMvc.perform(staff(post("/api/staff/logins/" + old.getUsrId() + "/close")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Abandoned: customer registers again\"}")).andExpect(status().isNoContent());
        users.flush();
        AuthUser closed = users.findById(old.getUsrId()).orElseThrow();
        assertEquals("CLOSED", closed.getUsrSts());
        assertEquals("D", closed.getUsrCrudVal());
        snapshots = userHistory.findByUsrIdOrderByRowIdAsc(old.getUsrId());
        assertEquals("D", snapshots.get(snapshots.size() - 1).getAction());
        signIn("old_login", "Password123!").andExpect(status().isUnauthorized());
        // its email and phone are free: a new registration may use them
        mockMvc.perform(post("/api/auth/email-otp/send").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"new.address@example.com\",\"phone\":\"9876500007\",\"bankCustomer\":false}"))
                .andExpect(status().isNoContent());
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions signIn(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", username, "password", password))));
    }

    private ResultActions register(String username) throws Exception {
        return mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", username, "email", username.replaceAll("\\W", "") + "x@example.com",
                        "phone", "9876599999", "password", "Password123!", "bankCustomer", false,
                        "emailVerificationToken", "none"))));
    }

    private ResultActions reset(String step, Map<String, String> body) throws Exception {
        return mockMvc.perform(post("/api/auth/password-reset/" + step).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private ResultActions match(AuthUser login, String email, String phone) throws Exception {
        return mockMvc.perform(staff(post("/api/staff/logins/" + login.getUsrId() + "/match")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "phone", phone))));
    }

    private ResultActions correct(AuthUser login, Map<String, String> body) throws Exception {
        return mockMvc.perform(staff(post("/api/staff/logins/" + login.getUsrId() + "/contact")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private ResultActions createCustomer(String fullName, String email, String mobile, Long userId) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of(
                "custType", "INDIVIDUAL",
                "fullName", fullName,
                "dateOfBirth", "1990-05-05",
                "gender", "FEMALE",
                "addresses", List.of(Map.of("classificationId", classId("ADDRESS_TYPE", "PERMANENT"), "value", "1 Branch Road, Manipal")),
                "contacts", List.of(
                        Map.of("classificationId", classId("CONTACT_TYPE", "MOBILE"), "value", mobile, "startDate", "2026-10-14"),
                        Map.of("classificationId", classId("CONTACT_TYPE", "EMAIL"), "value", email, "startDate", "2026-10-14")),
                "proofOfIds", List.of(Map.of("classificationId", classId("ID_DOC_TYPE", "PAN"),
                        "value", "LINKP" + String.format("%04d", Math.abs(fullName.hashCode() % 10000)) + "Q",
                        "startDate", "2026-10-14", "effectiveDate", "2026-10-14"))));
        body.put("userId", userId);
        return mockMvc.perform(staff(post("/api/customer")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder staff(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder) {
        return builder.header("Authorization", "Bearer " + officerToken);
    }

    private long classId(String type, String value) {
        return classifications.findAll().stream()
                .filter(c -> type.equals(c.getCstclTyp()) && value.equals(c.getCstclTypValue()))
                .map(CustomerClassification::getCstclId).findFirst().orElseThrow();
    }

    private SimpleMailMessage lastMail() {
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        Mockito.verify(mailSender, Mockito.atLeastOnce()).send(sent.capture());
        return sent.getAllValues().get(sent.getAllValues().size() - 1);
    }

    private String lastCode() {
        Matcher m = Pattern.compile("(\\d{6})").matcher(lastMail().getText());
        assertTrue(m.find());
        return m.group(1);
    }

    private AuthUser login(String username, String email, String phone, String role) {
        LocalDateTime now = LocalDateTime.now();
        AuthUser user = new AuthUser();
        user.setUsrUsername(username);
        user.setUsrEmail(email);
        user.setUsrPhone(phone);
        user.setUsrPasswordHash(passwordEncoder.encode("Password123!"));
        user.setUsrRole(role);
        user.setUsrSts("ACTIVE");
        user.setUsrEmailVerified(true);
        user.setUsrUsrId(username);
        user.setUsrWsId("WS_DEFAULT");
        user.setUsrLocalTs(now);
        user.setUsrHostTs(now);
        user.setUsrPrgmId("TEST_SEED");
        user.setUsrAcptTs(now);
        user.setUsrAcptTsUtcOsft("+00:00");
        user.setUsrUuid(UUID.randomUUID().toString());
        user.setUsrCrudVal("C");
        return users.save(user);
    }
}
