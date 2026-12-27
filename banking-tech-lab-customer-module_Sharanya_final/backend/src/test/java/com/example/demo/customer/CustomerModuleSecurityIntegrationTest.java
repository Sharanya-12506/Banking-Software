package com.example.demo.customer;

import com.example.demo.entity.AuthUser;
import com.example.demo.entity.CustomerClassification;
import com.example.demo.repository.AuthUserRepository;
import com.example.demo.repository.CustomerClassificationRepository;
import com.example.demo.repository.CustomerDetailsHistoryRepository;
import com.example.demo.repository.CustomerDetailsRepository;
import com.example.demo.repository.CustomerNameRepository;
import com.example.demo.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests of the customer module through the REAL security filter chain: who may call what,
 * that a CUSTOMER can only ever reach their own record, the self-onboarding flow, officer verification,
 * PII masking and the insert-only behaviour.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CustomerModuleSecurityIntegrationTest {

    private static final String AADHAAR = "123456789012";
    private static final String OTHER_AADHAAR = "210987654321";

    @Autowired private MockMvc mockMvc;
    @Autowired private AuthUserRepository authUserRepository;
    @Autowired private CustomerClassificationRepository classificationRepository;
    @Autowired private CustomerNameRepository nameRepository;
    @Autowired private CustomerDetailsHistoryRepository historyRepository;
    @Autowired private CustomerDetailsRepository customerRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    /** Captures OTP emails so tests can read the code; the test profile has no real mail server. */
    @MockitoBean private JavaMailSender mailSender;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private String adminToken;
    private String officerToken;
    private String janeToken;
    private String joeToken;

    @BeforeEach
    void setUp() {
        adminToken = token("t_admin", "ADMIN");
        officerToken = token("t_officer", "BANK_OFFICER");
        janeToken = token("t_jane", "CUSTOMER");
        joeToken = token("t_joe", "CUSTOMER");
    }

    // ------------------------------------------------------------------ authentication / basic RBAC

    @Test
    void unauthenticatedRequestsAreRejected() throws Exception {
        mockMvc.perform(get("/api/customer/profile")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/customer")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/classification")).andExpect(status().isUnauthorized());
    }

    @Test
    void loginJwtCanOnboardAndReadOwnCustomerProfile() throws Exception {
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"t_jane\",\"phone\":\"9876543210\",\"password\":\"Password123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andReturn();
        String loginToken = objectMapper.readTree(login.getResponse().getContentAsString())
                .path("token").asText();
        assertTrue(!loginToken.isBlank());

        String custId = onboard(loginToken, "Jane Doe");
        mockMvc.perform(auth(get("/api/customer/profile"), loginToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.custId").value(custId))
                .andExpect(jsonPath("$.fullName").value("Jane Doe"));
    }

    @Test
    void customerWithoutProfileGetsProfileNotFound() throws Exception {
        mockMvc.perform(auth(get("/api/customer/profile"), janeToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROFILE_NOT_FOUND"));
    }

    @Test
    void customerCannotUseStaffEndpoints() throws Exception {
        String custId = onboard(janeToken, "Jane Doe");
        mockMvc.perform(auth(get("/api/customer"), janeToken)).andExpect(status().isForbidden());
        mockMvc.perform(auth(get("/api/customer/" + custId), janeToken)).andExpect(status().isForbidden());
        mockMvc.perform(auth(put("/api/customer/" + custId), janeToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ACTIVE\"}")).andExpect(status().isForbidden());
        mockMvc.perform(auth(delete("/api/customer/" + custId), janeToken)).andExpect(status().isForbidden());
        mockMvc.perform(auth(post("/api/customer"), janeToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"custType\":\"INDIVIDUAL\",\"fullName\":\"X\"}")).andExpect(status().isForbidden());
    }

    @Test
    void staffCannotUseTheCustomerSelfServiceProfileEndpoint() throws Exception {
        mockMvc.perform(auth(get("/api/customer/profile"), officerToken)).andExpect(status().isForbidden());
        mockMvc.perform(auth(get("/api/customer/profile"), adminToken)).andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ self-onboarding

    @Test
    void customerOnboardsThemselvesAsPendingWithMaskedIdAndCannotOnboardTwice() throws Exception {
        MvcResult created = mockMvc.perform(auth(post("/api/customer/profile"), janeToken)
                        .contentType(MediaType.APPLICATION_JSON).content(onboardingBody("Jane Doe")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.custCategoryCode").value("REGULAR"))
                .andExpect(jsonPath("$.proofOfIds[0].value").value("********9012"))
                .andReturn();
        String custId = objectMapper.readTree(created.getResponse().getContentAsString()).get("custId").asText();
        assertTrue(custId.startsWith("CUST"));

        mockMvc.perform(auth(get("/api/customer/profile"), janeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.custId").value(custId))
                .andExpect(jsonPath("$.contacts.length()").value(2))
                // the customer sees their own contact details in full
                .andExpect(jsonPath("$.contacts[?(@.classificationValue=='MOBILE')].value").value("9876543210"));

        mockMvc.perform(auth(post("/api/customer/profile"), janeToken)
                        .contentType(MediaType.APPLICATION_JSON).content(onboardingBody("Jane Again")))
                .andExpect(status().isConflict());

        mockMvc.perform(auth(get("/api/auth/me"), janeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.custId").value(custId))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    @Test
    void onboardingRejectsMissingKycAndBadDocumentFormats() throws Exception {
        mockMvc.perform(auth(post("/api/customer/profile"), janeToken).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Jane\",\"dateOfBirth\":\"1995-04-12\",\"gender\":\"FEMALE\"}"))
                .andExpect(status().isBadRequest());

        String badAadhaar = onboardingBody("Jane Doe").replace(AADHAAR, "123");
        mockMvc.perform(auth(post("/api/customer/profile"), janeToken).contentType(MediaType.APPLICATION_JSON).content(badAadhaar))
                .andExpect(status().isBadRequest());
    }

    @Test
    void onboardingRejectsEmailOrPhoneThatDiffersFromRegistration() throws Exception {
        String valid = onboardingBody("Jane Doe");
        String wrongEmail = valid.replace("t_jane@example.com", "someone@example.com");
        String wrongPhone = valid.replace("9876543210", "9876543211");

        mockMvc.perform(auth(post("/api/customer/profile"), janeToken)
                        .contentType(MediaType.APPLICATION_JSON).content(wrongEmail))
                .andExpect(status().isBadRequest());
        mockMvc.perform(auth(post("/api/customer/profile"), janeToken)
                        .contentType(MediaType.APPLICATION_JSON).content(wrongPhone))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ ownership

    @Test
    void customerCannotReachAnotherCustomersRecords() throws Exception {
        String janeId = onboard(janeToken, "Jane Doe");
        onboard(joeToken, "Joe Bloggs");
        for (String path : List.of("names", "addresses", "contacts", "proof-of-id")) {
            mockMvc.perform(auth(get("/api/customer/" + janeId + "/" + path), joeToken)).andExpect(status().isForbidden());
        }
        // unknown ids look exactly the same to a customer, so ids cannot be enumerated
        mockMvc.perform(auth(get("/api/customer/CUST0000000000/addresses"), joeToken)).andExpect(status().isForbidden());
        // ...while staff get a proper 404
        mockMvc.perform(auth(get("/api/customer/CUST0000000000"), officerToken)).andExpect(status().isNotFound());
    }

    @Test
    void customerCannotWriteOfficerOnlyRecordsEvenForThemselves() throws Exception {
        String janeId = onboard(janeToken, "Jane Doe");
        String body = "{\"classificationId\":" + classId("NAME_TYPE", "FIRST") + ",\"value\":\"Hacker\"}";
        mockMvc.perform(auth(post("/api/customer/" + janeId + "/names"), janeToken)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mockMvc.perform(auth(get("/api/customer/" + janeId + "/identification"), janeToken)).andExpect(status().isForbidden());
    }

    @Test
    void customerMayUpdateOwnAddressAndHistoryIsKept() throws Exception {
        String janeId = onboard(janeToken, "Jane Doe");
        Long permanent = classId("ADDRESS_TYPE", "PERMANENT");
        String moved = "{\"classificationId\":" + permanent + ",\"value\":\"New Street 9, Udupi\"}";
        mockMvc.perform(change(post("/api/customer/" + janeId + "/addresses"), janeToken, changeToken(janeId, janeToken, null))
                .contentType(MediaType.APPLICATION_JSON).content(moved)).andExpect(status().isCreated());

        mockMvc.perform(auth(get("/api/customer/" + janeId + "/addresses"), janeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].value").value("New Street 9, Udupi"));
    }

    // ------------------------------------------------------------------ change OTP

    @Test
    void detailChangesNeedAVerifiedOtpSentToTheRegisteredEmail() throws Exception {
        String janeId = onboard(janeToken, "Jane Doe");   // onboarding itself needs no OTP
        String moved = "{\"classificationId\":" + classId("ADDRESS_TYPE", "PERMANENT") + ",\"value\":\"New Street 9, Udupi\"}";

        // no token, and a made-up token, are both refused before anything is saved
        mockMvc.perform(auth(post("/api/customer/" + janeId + "/addresses"), janeToken)
                        .contentType(MediaType.APPLICATION_JSON).content(moved))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CHANGE_OTP_REQUIRED"));
        mockMvc.perform(change(post("/api/customer/" + janeId + "/addresses"), janeToken, "not-a-token")
                        .contentType(MediaType.APPLICATION_JSON).content(moved))
                .andExpect(status().isForbidden());

        // the code goes to the registered email, also when an officer makes the change; a wrong code is refused
        Mockito.clearInvocations(mailSender);
        mockMvc.perform(auth(post("/api/customer/" + janeId + "/change-otp"), officerToken).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sentTo").value(org.hamcrest.Matchers.not("t_jane@example.com")));
        assertEquals("t_jane@example.com", lastMailSent().getTo()[0]);
        String code = lastCodeSent();
        String wrong = code.equals("000000") ? "111111" : "000000";
        mockMvc.perform(auth(post("/api/customer/" + janeId + "/change-otp/verify"), officerToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + wrong + "\"}")).andExpect(status().isBadRequest());
        // asking again for the same inbox within a minute is refused
        mockMvc.perform(auth(post("/api/customer/" + janeId + "/change-otp"), officerToken).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isTooManyRequests());

        // the right code gives a token that works once
        MvcResult verified = mockMvc.perform(auth(post("/api/customer/" + janeId + "/change-otp/verify"), officerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().isOk()).andReturn();
        String token = objectMapper.readTree(verified.getResponse().getContentAsString()).get("changeToken").asText();
        mockMvc.perform(change(post("/api/customer/" + janeId + "/addresses"), officerToken, token)
                .contentType(MediaType.APPLICATION_JSON).content(moved)).andExpect(status().isCreated());
        mockMvc.perform(change(post("/api/customer/" + janeId + "/addresses"), officerToken, token)
                .contentType(MediaType.APPLICATION_JSON).content(moved)).andExpect(status().isForbidden());

        // another customer cannot even request a code for Jane
        mockMvc.perform(auth(post("/api/customer/" + janeId + "/change-otp"), joeToken).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void changingTheEmailNeedsTheCodeSentToTheNewAddress() throws Exception {
        String janeId = onboard(janeToken, "Jane Doe");
        String newEmail = "{\"classificationId\":" + classId("CONTACT_TYPE", "EMAIL") + ",\"value\":\"jane.new@example.com\",\"startDate\":\"2026-10-27\"}";

        // a code sent to the old (registered) address does not authorise a new email
        mockMvc.perform(change(post("/api/customer/" + janeId + "/contacts"), janeToken, changeToken(janeId, janeToken, null))
                        .contentType(MediaType.APPLICATION_JSON).content(newEmail))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CHANGE_OTP_REQUIRED"));

        // a code for the new address goes to the new address, and only authorises setting exactly that address
        String forNew = changeToken(janeId, janeToken, "Jane.New@Example.com");
        assertEquals("jane.new@example.com", lastMailSent().getTo()[0]);
        String address = "{\"classificationId\":" + classId("ADDRESS_TYPE", "PERMANENT") + ",\"value\":\"Elsewhere 1\"}";
        mockMvc.perform(change(post("/api/customer/" + janeId + "/addresses"), janeToken, forNew)
                .contentType(MediaType.APPLICATION_JSON).content(address)).andExpect(status().isForbidden());
        mockMvc.perform(change(post("/api/customer/" + janeId + "/contacts"), janeToken, forNew)
                .contentType(MediaType.APPLICATION_JSON).content(newEmail)).andExpect(status().isCreated());

        // from now on, codes go to the new address
        changeToken(janeId, janeToken, null);
        assertEquals("jane.new@example.com", lastMailSent().getTo()[0]);
    }

    // ------------------------------------------------------------------ officer / admin

    @Test
    void officerSearchesAndSeesMaskedPiiUntilTheyAskToUnmask() throws Exception {
        String janeId = onboard(janeToken, "Jane Doe");

        mockMvc.perform(auth(get("/api/customer?name=jane"), officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].custId").value(janeId));

        mockMvc.perform(auth(get("/api/customer/" + janeId), officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proofOfIds[0].value").value("********9012"))
                .andExpect(jsonPath("$.contacts[?(@.classificationValue=='MOBILE')].value").value("******3210"));

        mockMvc.perform(auth(get("/api/customer/" + janeId + "?unmask=true"), officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proofOfIds[0].value").value(AADHAAR));

        // a customer asking to unmask their own ID number gets nothing extra
        mockMvc.perform(auth(get("/api/customer/profile?unmask=true"), janeToken))
                .andExpect(jsonPath("$.proofOfIds[0].value").value("********9012"));
    }

    @Test
    void officerVerifiesCustomerAndOnlyAdminMayDelete() throws Exception {
        String janeId = onboard(janeToken, "Jane Doe");
        String stableRecordUuid = customerRepository.findById(janeId).orElseThrow().getCustUuid();

        mockMvc.perform(auth(put("/api/customer/" + janeId), officerToken).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\",\"custCategoryCode\":\"SENIOR_CITIZEN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.custCategoryCode").value("SENIOR_CITIZEN"));

        mockMvc.perform(auth(put("/api/customer/" + janeId), officerToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"custCategoryCode\":\"NOPE\"}")).andExpect(status().isBadRequest());

        // insert-only history: create and activation are both kept; the failed edit left no trace
        assertEquals(2, historyRepository.findByCustIdOrderByCusthRowIdAsc(janeId).size());

        mockMvc.perform(auth(put("/api/customer/" + janeId), officerToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CLOSED\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        mockMvc.perform(auth(delete("/api/customer/" + janeId), officerToken)).andExpect(status().isForbidden());
        mockMvc.perform(auth(delete("/api/customer/" + janeId), adminToken)).andExpect(status().isNoContent());
        List<com.example.demo.entity.CustomerDetailsHistory> history = historyRepository.findByCustIdOrderByCusthRowIdAsc(janeId);
        assertEquals(4, history.size());
        assertEquals(List.of("C", "U", "U", "D"), history.stream().map(h -> h.getCusthCrudVal()).toList());
        assertEquals("t_jane", history.get(0).getCusthUsrId());
        assertEquals("t_officer", history.get(1).getCusthUsrId());
        assertEquals("t_officer", history.get(2).getCusthUsrId());
        assertEquals("t_admin", history.get(3).getCusthUsrId());
        for (var snapshot : history) {
            assertEquals("127.0.0.1", snapshot.getCusthWsId());
            assertEquals("CUSTOMER_MODULE", snapshot.getCusthPrgmId());
            assertEquals(snapshot.getCusthLocalTs(), snapshot.getCusthHostTs());
            assertEquals(snapshot.getCusthLocalTs(), snapshot.getCusthAcptTs());
            assertEquals(ZoneId.systemDefault().getRules().getOffset(snapshot.getCusthAcptTs()).getTotalSeconds(),
                    java.time.ZoneOffset.of(snapshot.getCusthAcptTsUtcOfst()).getTotalSeconds());
        }
        assertEquals(stableRecordUuid, customerRepository.findById(janeId).orElseThrow().getCustUuid());
        assertEquals(4L, history.stream().map(h -> h.getCusthUuid()).distinct().count());
        mockMvc.perform(auth(get("/api/customer/" + janeId), adminToken)).andExpect(status().isNotFound());
        mockMvc.perform(auth(get("/api/customer?name=jane"), adminToken)).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void staffCreatedCustomerNeedsKycAndStaysPendingUntilVerified() throws Exception {
        // no KYC at all, and KYC without an email address, are both refused
        mockMvc.perform(auth(post("/api/customer"), officerToken).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"custType\":\"INDIVIDUAL\",\"fullName\":\"Walk In\"}"))
                .andExpect(status().isBadRequest());
        JsonNode noEmail = objectMapper.readTree(staffCreateBody("Walk In", "1980-05-05", "walk.in@example.com", "9876543210"));
        ((com.fasterxml.jackson.databind.node.ArrayNode) noEmail.get("contacts")).remove(1);
        mockMvc.perform(auth(post("/api/customer"), officerToken).contentType(MediaType.APPLICATION_JSON).content(noEmail.toString()))
                .andExpect(status().isBadRequest());

        MvcResult created = mockMvc.perform(auth(post("/api/customer"), officerToken).contentType(MediaType.APPLICATION_JSON)
                        .content(staffCreateBody("Walk In", "1980-05-05", "walk.in@example.com", "9876543210")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.contacts.length()").value(2))
                .andExpect(jsonPath("$.proofOfIds.length()").value(1))
                .andReturn();
        JsonNode json = objectMapper.readTree(created.getResponse().getContentAsString());
        String custId = json.get("custId").asText();

        // the officer verifies the KYC and activates
        mockMvc.perform(auth(put("/api/customer/" + custId), officerToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ACTIVE\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));

        // Suspension requires the named confirmation in the portal, but no reason input.
        mockMvc.perform(auth(put("/api/customer/" + custId), officerToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        mockMvc.perform(change(delete("/api/customer/" + custId + "/proof-of-id/" + json.get("proofOfIds").get(0).get("id").asText()),
                        officerToken, changeToken(custId, officerToken, null)))
                .andExpect(status().isNoContent());
        mockMvc.perform(auth(put("/api/customer/" + custId), officerToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ACTIVE\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void officerEditIsInsertOnlyAndOldRowsSurvive() throws Exception {
        String janeId = onboard(janeToken, "Jane Doe");
        long before = nameRepository.findByCustIdOrderByCnmIdAsc(janeId).size();
        Long first = classId("NAME_TYPE", "FIRST");
        String body1 = "{\"classificationId\":" + first + ",\"value\":\"Jane\"}";
        String body2 = "{\"classificationId\":" + first + ",\"value\":\"Janet\"}";
        mockMvc.perform(change(post("/api/customer/" + janeId + "/names"), officerToken, changeToken(janeId, officerToken, null))
                .contentType(MediaType.APPLICATION_JSON).content(body1)).andExpect(status().isCreated());
        mockMvc.perform(change(post("/api/customer/" + janeId + "/names"), officerToken, changeToken(janeId, officerToken, null))
                .contentType(MediaType.APPLICATION_JSON).content(body2)).andExpect(status().isCreated());

        assertEquals(before + 2, nameRepository.findByCustIdOrderByCnmIdAsc(janeId).size());
        mockMvc.perform(auth(get("/api/customer/" + janeId + "/names"), officerToken))
                .andExpect(jsonPath("$[?(@.classificationValue=='FIRST')].value").value("Janet"));
    }

    // ------------------------------------------------------------------ officer-created customer, customer registers later

    @Test
    void customerCreatedByOfficerIsLinkedWhenTheCustomerRegistersLater() throws Exception {
        String custId = officerCreates("Priya Nair", "1990-01-15", "t_priya@example.com", "9876543210");
        officerAddsAadhaar(custId, "222233334444");
        String priya = token("t_priya", "CUSTOMER");

        // wrong date of birth, and a wrong verification value, are both rejected with the same message
        mockMvc.perform(auth(post("/api/customer/profile/link"), priya).contentType(MediaType.APPLICATION_JSON)
                .content(linkBody(custId, "1991-01-15", "222233334444"))).andExpect(status().isBadRequest());
        mockMvc.perform(auth(post("/api/customer/profile/link"), priya).contentType(MediaType.APPLICATION_JSON)
                .content(linkBody(custId, "1990-01-15", "999999999999"))).andExpect(status().isBadRequest());

        // correct details: the SAME customer record is now reachable by the customer's login
        mockMvc.perform(auth(post("/api/customer/profile/link"), priya).contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(custId, "1990-01-15", "2222 3333 4444")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.custId").value(custId))
                .andExpect(jsonPath("$.status").value("PENDING"));
        mockMvc.perform(auth(get("/api/customer/profile"), priya)).andExpect(jsonPath("$.custId").value(custId));
        mockMvc.perform(auth(get("/api/auth/me"), priya)).andExpect(jsonPath("$.custId").value(custId));
        mockMvc.perform(auth(get("/api/customer/" + custId), officerToken)).andExpect(jsonPath("$.loginLinked").value(true));

        // a second login cannot claim an already-linked customer
        String intruder = token("t_intruder", "CUSTOMER");
        mockMvc.perform(auth(post("/api/customer/profile/link"), intruder).contentType(MediaType.APPLICATION_JSON)
                .content(linkBody(custId, "1990-01-15", "222233334444"))).andExpect(status().isBadRequest());
    }

    @Test
    void linkingRequiresRegisteredEmailAndPhoneToMatchTheBankRecord() throws Exception {
        String custId = officerCreates("Meera Iyer", "1988-03-03", "meera.iyer@example.com", "9123456789");
        officerAddsAadhaar(custId, "333344445555");
        // t_meera registered with t_meera@example.com / 9876543210: both differ from what the bank holds
        String meera = token("t_meera", "CUSTOMER");
        mockMvc.perform(auth(post("/api/customer/profile/link"), meera).contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(custId, "1988-03-03", "333344445555")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("email address and phone number")));

        // the branch corrects the email: now only the phone number is reported
        String email = "{\"classificationId\":" + classId("CONTACT_TYPE", "EMAIL") + ",\"value\":\"t_meera@example.com\",\"startDate\":\"2026-10-14\"}";
        mockMvc.perform(change(post("/api/customer/" + custId + "/contacts"), officerToken,
                        changeToken(custId, officerToken, "t_meera@example.com"))
                .contentType(MediaType.APPLICATION_JSON).content(email)).andExpect(status().isCreated());
        mockMvc.perform(auth(post("/api/customer/profile/link"), meera).contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(custId, "1988-03-03", "333344445555")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("The phone number you registered with")));

        // and the mobile: both match, so the login is linked to the same customer
        String mobile = "{\"classificationId\":" + classId("CONTACT_TYPE", "MOBILE") + ",\"value\":\"9876543210\",\"startDate\":\"2026-10-14\"}";
        mockMvc.perform(change(post("/api/customer/" + custId + "/contacts"), officerToken, changeToken(custId, officerToken, null))
                .contentType(MediaType.APPLICATION_JSON).content(mobile)).andExpect(status().isCreated());
        mockMvc.perform(auth(post("/api/customer/profile/link"), meera).contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(custId, "1988-03-03", "333344445555")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.custId").value(custId));
    }

    @Test
    void emailAndPhoneAreCheckedAgainstTheBankRecordBeforeAnyOtpIsSent() throws Exception {
        officerCreates("Kavya Menon", "1991-07-07", "kavya.menon@example.com", "9111122223");

        // wrong email, wrong phone and both wrong are each refused up front, naming what does not match
        otpSend("kavya.other@example.com", "9111122223", "The email address does not match");
        otpSend("kavya.menon@example.com", "9000000000", "The phone number does not match");
        otpSend("kavya.other@example.com", "9000000000", "The email address and phone number do not match");
        // both exist at the bank but belong to different customers
        officerCreates("Rohit Shah", "1989-09-09", "rohit.shah@example.com", "9222233334");
        otpSend("kavya.menon@example.com", "9222233334", "The email address and phone number do not match");

        // a matching pair gets past the check (and then stops at the unconfigured test mail server, not at a mismatch)
        mockMvc.perform(post("/api/auth/email-otp/send").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"Kavya.Menon@Example.com\",\"phone\":\"9111122223\"}"))
                .andExpect(result -> assertTrue(!result.getResponse().getContentAsString().contains("does not match")));
    }

    private void otpSend(String email, String phone, String messagePart) throws Exception {
        mockMvc.perform(post("/api/auth/email-otp/send").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"phone\":\"" + phone + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString(messagePart)));
    }

    @Test
    void linkingIsLockedAfterRepeatedFailures() throws Exception {
        String custId = officerCreates("Ravi Kumar", "1985-06-30");
        String attacker = token("t_bruteforce", "CUSTOMER");
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(auth(post("/api/customer/profile/link"), attacker).contentType(MediaType.APPLICATION_JSON)
                    .content(linkBody(custId, "1985-06-30", "000000000000" + i))).andExpect(status().isBadRequest());
        }
        mockMvc.perform(auth(post("/api/customer/profile/link"), attacker).contentType(MediaType.APPLICATION_JSON)
                .content(linkBody(custId, "1985-06-30", "000000000000"))).andExpect(status().isTooManyRequests());
    }

    @Test
    void sameNameAndBirthDateCannotBeOnboardedTwice() throws Exception {
        officerCreates("Anita Rao", "1992-02-02");
        mockMvc.perform(auth(post("/api/customer"), officerToken).contentType(MediaType.APPLICATION_JSON)
                        .content(staffCreateBody("anita rao", "1992-02-02", "anita@example.com", "9876543210")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POSSIBLE_DUPLICATE"));

        // and a customer self-onboarding with the same name and date of birth is pointed to the link flow
        officerCreates("Jane Doe", "1995-04-12");
        mockMvc.perform(auth(post("/api/customer/profile"), janeToken).contentType(MediaType.APPLICATION_JSON)
                .content(onboardingBody("Jane Doe"))).andExpect(status().isConflict());
    }

    @Test
    void staffSortCustomersByIdNameOrDateOfBirthInEitherDirection() throws Exception {
        String b = officerCreates("Bela Sort", "1990-05-05");
        String a = officerCreates("Arun Sort", "2001-01-01");
        String c = officerCreates("Chitra Sort", "1980-03-03");
        String url = "/api/customer?name=sort&sortBy=";
        mockMvc.perform(auth(get(url + "name&direction=asc"), officerToken))
                .andExpect(jsonPath("$.content[*].custId").value(org.hamcrest.Matchers.contains(a, b, c)));
        mockMvc.perform(auth(get(url + "name&direction=desc"), officerToken))
                .andExpect(jsonPath("$.content[*].custId").value(org.hamcrest.Matchers.contains(c, b, a)));
        mockMvc.perform(auth(get(url + "dob&direction=asc"), officerToken))
                .andExpect(jsonPath("$.content[*].custId").value(org.hamcrest.Matchers.contains(c, b, a)));
        mockMvc.perform(auth(get(url + "id&direction=desc"), officerToken))
                .andExpect(jsonPath("$.content[*].custId").value(org.hamcrest.Matchers.contains(c, a, b)));
        mockMvc.perform(auth(get(url + "status"), officerToken)).andExpect(status().isBadRequest());
    }

    @Test
    void customerIdsAreSequential() throws Exception {
        String first = officerCreates("Seq One", "1980-01-01");
        String second = officerCreates("Seq Two", "1980-01-02");
        assertTrue(first.matches("CUST\\d{8}"));
        assertEquals(Long.parseLong(first.substring(4)) + 1, Long.parseLong(second.substring(4)));
    }

    // ------------------------------------------------------------------ classification lookup

    @Test
    void anyRoleReadsClassificationsButOnlyAdminWrites() throws Exception {
        mockMvc.perform(auth(get("/api/classification?type=ID_DOC_TYPE"), janeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4));

        String body = "{\"type\":\"ID_DOC_TYPE\",\"value\":\"VOTER_ID\"}";
        mockMvc.perform(auth(post("/api/classification"), janeToken).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(auth(post("/api/classification"), officerToken).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(auth(post("/api/classification"), adminToken).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.value").value("VOTER_ID"));
    }

    // ------------------------------------------------------------------ proof-of-ID rules (Fintech Lab)

    @Test
    void sameIdTypeAndValueCannotBelongToTwoCustomers() throws Exception {
        String a = officerCreates("Asha One", "1990-01-01");
        String b = officerCreates("Bina Two", "1991-02-02");
        officerAddsAadhaar(a, "555566667777");

        mockMvc.perform(change(post("/api/customer/" + b + "/proof-of-id"), officerToken, changeToken(b, officerToken, null))
                        .contentType(MediaType.APPLICATION_JSON).content(aadhaarBody("555566667777", null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_PROOF_OF_ID"));

        // the owner re-saving their own value is an update, not a clash
        officerAddsAadhaar(a, "555566667777");
    }

    @Test
    void staffMustGiveDateOfBirthAndAValidGender() throws Exception {
        JsonNode noDob = objectMapper.readTree(staffCreateBody("Dee Dob", "1990-01-01", "dee@example.com", "9555500101"));
        ((com.fasterxml.jackson.databind.node.ObjectNode) noDob).remove("dateOfBirth");
        JsonNode noGender = objectMapper.readTree(staffCreateBody("Dee Dob", "1990-01-01", "dee@example.com", "9555500101"));
        ((com.fasterxml.jackson.databind.node.ObjectNode) noGender).remove("gender");
        JsonNode badGender = objectMapper.readTree(staffCreateBody("Dee Dob", "1990-01-01", "dee@example.com", "9555500101"));
        ((com.fasterxml.jackson.databind.node.ObjectNode) badGender).put("gender", "UNKNOWN");
        for (JsonNode body : List.of(noDob, noGender, badGender)) {
            mockMvc.perform(auth(post("/api/customer"), officerToken).contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(auth(get("/api/customer?name=dee"), officerToken)).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void staffCannotCreateACustomerWithAnotherCustomersMobileEmailOrId() throws Exception {
        String a = officerCreates("Asha One", "1990-01-01", "asha.one@example.com", "9555500001");
        officerAddsAadhaar(a, "555566667777");

        // same mobile, same email (any case), or same ID number as Asha: each refused, and nothing is created
        mockMvc.perform(auth(post("/api/customer"), officerToken).contentType(MediaType.APPLICATION_JSON)
                        .content(staffCreateBody("Bina Two", "1991-02-02", "bina.two@example.com", "9555500001")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_MOBILE"));
        mockMvc.perform(auth(post("/api/customer"), officerToken).contentType(MediaType.APPLICATION_JSON)
                        .content(staffCreateBody("Bina Two", "1991-02-02", "Asha.One@Example.com", "9555500002")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));
        String sameId = staffCreateBody("Bina Two", "1991-02-02", "bina.two@example.com", "9555500002")
                .replaceFirst("\"proofOfIds\":\\[\\{[^}]*\\}\\]", "\"proofOfIds\":[" + aadhaarBody("555566667777", null) + "]");
        mockMvc.perform(auth(post("/api/customer"), officerToken).contentType(MediaType.APPLICATION_JSON).content(sameId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_PROOF_OF_ID"));
        mockMvc.perform(auth(get("/api/customer?name=bina"), officerToken)).andExpect(jsonPath("$.totalElements").value(0));

        // with details of her own, Bina is created
        officerCreates("Bina Two", "1991-02-02", "bina.two@example.com", "9555500002");
    }

    @Test
    void proofOfIdWithoutEndDateIsStoredAsNeverExpires() throws Exception {
        String a = officerCreates("Asha One", "1990-01-01");
        officerAddsAadhaar(a, "555566667777");
        mockMvc.perform(auth(get("/api/customer/" + a + "/proof-of-id"), officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].endDate").value("9999-12-31"));
    }

    @Test
    void proofOfIdEndDateBeforeStartDateIsRejected() throws Exception {
        String a = officerCreates("Asha One", "1990-01-01");
        mockMvc.perform(change(post("/api/customer/" + a + "/proof-of-id"), officerToken, changeToken(a, officerToken, null))
                        .contentType(MediaType.APPLICATION_JSON).content(aadhaarBody("555566667777", "2026-01-01")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void sameIdentificationItemCannotBelongToTwoCustomers() throws Exception {
        String a = officerCreates("Asha One", "1990-01-01");
        String b = officerCreates("Bina Two", "1991-02-02");
        String body = "{\"classificationId\":" + classId("IDENTIFICATION_TYPE", "INTERNAL_REF") + ",\"idItem\":\"REF-0001\"}";
        mockMvc.perform(auth(post("/api/customer/" + a + "/identification"), officerToken)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        mockMvc.perform(auth(post("/api/customer/" + b + "/identification"), officerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_IDENTIFICATION"));
    }

    // ------------------------------------------------------------------ bulk generation (Fintech Lab 9, CO5)

    @Test
    void adminBulkGeneratesFullyPopulatedCustomers() throws Exception {
        mockMvc.perform(auth(post("/api/customer/bulk-generate?count=5"), adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requested").value(5))
                .andExpect(jsonPath("$.created").value(5))
                .andExpect(jsonPath("$.failed").value(0));
        mockMvc.perform(auth(get("/api/customer?status=ACTIVE&size=100"), officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5));
    }

    @Test
    void bulkGenerationIsAdminOnlyAndBounded() throws Exception {
        mockMvc.perform(auth(post("/api/customer/bulk-generate?count=5"), officerToken)).andExpect(status().isForbidden());
        mockMvc.perform(auth(post("/api/customer/bulk-generate?count=5"), janeToken)).andExpect(status().isForbidden());
        mockMvc.perform(auth(post("/api/customer/bulk-generate?count=0"), adminToken)).andExpect(status().isBadRequest());
        mockMvc.perform(auth(post("/api/customer/bulk-generate?count=5001"), adminToken)).andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ helpers

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder builder, String token) {
        return builder.header("Authorization", "Bearer " + token);
    }

    private String token(String username, String role) {
        LocalDateTime now = LocalDateTime.now();
        AuthUser user = new AuthUser();
        user.setUsrUsername(username);
        user.setUsrEmail(username + "@example.com");
        user.setUsrPhone(phoneOf(username));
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
        return jwtService.generateToken(username, role);
    }

    /** Mobile numbers belong to one customer only, so Joe's login gets its own; every other test login shares one. */
    private static String phoneOf(String username) {
        return "t_joe".equals(username) ? "9876543211" : "9876543210";
    }

    private int mobileCounter;

    private String officerCreates(String fullName, String dateOfBirth) throws Exception {
        return officerCreates(fullName, dateOfBirth, "walkin" + (++panCounter) + "@example.com",
                String.format("97%08d", ++mobileCounter));
    }

    private String officerCreates(String fullName, String dateOfBirth, String email, String mobile) throws Exception {
        MvcResult result = mockMvc.perform(auth(post("/api/customer"), officerToken).contentType(MediaType.APPLICATION_JSON)
                        .content(staffCreateBody(fullName, dateOfBirth, email, mobile)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("custId").asText();
    }

    private int panCounter;

    /** A staff-create body with the required KYC; each call gets its own PAN so proof-of-ID values never clash. */
    private String staffCreateBody(String fullName, String dateOfBirth, String email, String mobile) throws Exception {
        Map<String, Object> body = Map.of(
                "custType", "INDIVIDUAL",
                "fullName", fullName,
                "dateOfBirth", dateOfBirth,
                "gender", "FEMALE",
                "addresses", List.of(Map.of("classificationId", classId("ADDRESS_TYPE", "PERMANENT"), "value", "1 Branch Road, Manipal")),
                "contacts", List.of(
                        Map.of("classificationId", classId("CONTACT_TYPE", "MOBILE"), "value", mobile, "startDate", "2026-10-14"),
                        Map.of("classificationId", classId("CONTACT_TYPE", "EMAIL"), "value", email, "startDate", "2026-10-14")),
                "proofOfIds", List.of(Map.of("classificationId", classId("ID_DOC_TYPE", "PAN"), "value", String.format("WALKN%04dX", ++panCounter),
                        "startDate", "2026-10-14", "effectiveDate", "2026-10-14")));
        return objectMapper.writeValueAsString(body);
    }

    private void officerAddsAadhaar(String custId, String number) throws Exception {
        String body = "{\"classificationId\":" + classId("ID_DOC_TYPE", "AADHAAR") + ",\"value\":\"" + number
                + "\",\"startDate\":\"2026-10-14\",\"effectiveDate\":\"2026-10-14\"}";
        mockMvc.perform(change(post("/api/customer/" + custId + "/proof-of-id"), officerToken, changeToken(custId, officerToken, null))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
    }

    /**
     * Requests a change OTP for {@code custId} as {@code callerToken} (to {@code newEmail} when the change sets one),
     * reads the code from the captured email, verifies it and returns the X-Change-Token value.
     */
    private String changeToken(String custId, String callerToken, String newEmail) throws Exception {
        Mockito.clearInvocations(mailSender);
        mockMvc.perform(auth(post("/api/customer/" + custId + "/change-otp"), callerToken).contentType(MediaType.APPLICATION_JSON)
                        .content(newEmail == null ? "{}" : "{\"newEmail\":\"" + newEmail + "\"}"))
                .andExpect(status().isOk());
        MvcResult verified = mockMvc.perform(auth(post("/api/customer/" + custId + "/change-otp/verify"), callerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + lastCodeSent() + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(verified.getResponse().getContentAsString()).get("changeToken").asText();
    }

    private SimpleMailMessage lastMailSent() {
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        Mockito.verify(mailSender, Mockito.atLeastOnce()).send(sent.capture());
        return sent.getValue();
    }

    private String lastCodeSent() {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b(\\d{6})\\b").matcher(lastMailSent().getText());
        assertTrue(m.find(), "no six-digit code in the email");
        return m.group(1);
    }

    private MockHttpServletRequestBuilder change(MockHttpServletRequestBuilder builder, String token, String changeToken) {
        return auth(builder, token).header("X-Change-Token", changeToken);
    }

    private String aadhaarBody(String number, String endDate) {
        return "{\"classificationId\":" + classId("ID_DOC_TYPE", "AADHAAR") + ",\"value\":\"" + number
                + "\",\"startDate\":\"2026-10-14\",\"effectiveDate\":\"2026-10-14\""
                + (endDate == null ? "" : ",\"endDate\":\"" + endDate + "\"") + "}";
    }

    private String linkBody(String custId, String dateOfBirth, String verification) {
        return "{\"custId\":\"" + custId + "\",\"dateOfBirth\":\"" + dateOfBirth + "\",\"verification\":\"" + verification + "\"}";
    }

    private Long classId(String type, String value) {
        return classificationRepository.findAllByOrderByCstclIdAsc().stream()
                .filter(c -> type.equals(c.getCstclTyp()) && value.equals(c.getCstclTypValue()))
                .map(CustomerClassification::getCstclId)
                .findFirst().orElseThrow();
    }

    private String onboard(String token, String fullName) throws Exception {
        MvcResult result = mockMvc.perform(auth(post("/api/customer/profile"), token)
                        .contentType(MediaType.APPLICATION_JSON).content(onboardingBody(fullName)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("custId").asText();
    }

    private String onboardingBody(String fullName) throws Exception {
        String email = fullName.startsWith("Joe") ? "t_joe@example.com" : "t_jane@example.com";
        String mobile = fullName.startsWith("Joe") ? phoneOf("t_joe") : phoneOf("t_jane");
        Map<String, Object> body = Map.of(
                "fullName", fullName,
                "dateOfBirth", "1995-04-12",
                "gender", "FEMALE",
                "preferredLanguage", "English",
                "countryOfOrigin", "India",
                "addresses", List.of(Map.of("classificationId", classId("ADDRESS_TYPE", "PERMANENT"), "value", "12 MG Road, Manipal")),
                "contacts", List.of(
                        Map.of("classificationId", classId("CONTACT_TYPE", "MOBILE"), "value", mobile, "startDate", "2026-10-14"),
                        Map.of("classificationId", classId("CONTACT_TYPE", "EMAIL"), "value", email, "startDate", "2026-10-14")),
                "proofOfIds", List.of(Map.of("classificationId", classId("ID_DOC_TYPE", "AADHAAR"), "value", fullName.startsWith("Joe") ? OTHER_AADHAAR : AADHAAR,
                        "startDate", "2026-10-14", "effectiveDate", "2026-10-14")));
        return objectMapper.writeValueAsString(body);
    }
}
