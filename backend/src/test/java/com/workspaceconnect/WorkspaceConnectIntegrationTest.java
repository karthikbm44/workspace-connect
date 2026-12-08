package com.workspaceconnect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workspaceconnect.security.JwtCookieFilter;
import com.workspaceconnect.user.PasswordChangeOtp;
import com.workspaceconnect.user.PasswordChangeOtpRepository;
import com.workspaceconnect.user.Role;
import com.workspaceconnect.user.UserService;
import jakarta.servlet.http.Cookie;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wsc;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.office-timezone=UTC",
        "app.office-network.allowed-cidrs=10.20.0.0/16,192.168.5.0/24"
})
@AutoConfigureMockMvc
class WorkspaceConnectIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";
    /** Meets the sign-up rules: 12+ characters with upper-case, lower-case, a digit and a special character. */
    private static final String REG_PASSWORD = "Correct-Horse-9Battery!";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @TempDir
    static Path imageDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("app.storage.directory", () -> imageDir.toString());
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    UserService users;
    @Autowired
    PasswordChangeOtpRepository otps;
    @Autowired
    ObjectMapper json;

    private String email(String prefix) {
        return prefix + SEQ.incrementAndGet() + "@example.com";
    }

    /** Sign-up only accepts Gmail addresses for now. */
    private String gmail(String prefix) {
        return prefix + SEQ.incrementAndGet() + "@gmail.com";
    }

    private String registerJson(String email, String phone, String password) {
        return "{\"firstName\":\"New\",\"lastName\":\"Hire\",\"email\":\"" + email + "\",\"phone\":\"" + phone
                + "\",\"password\":\"" + password + "\"}";
    }

    private Cookie login(String email) throws Exception {
        return login(email, PASSWORD);
    }

    private Cookie login(String email, String password) throws Exception {
        MvcResult res = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn();
        Cookie c = res.getResponse().getCookie(JwtCookieFilter.COOKIE_NAME);
        assertThat(c).isNotNull();
        assertThat(c.isHttpOnly()).isTrue();
        return c;
    }

    private record Account(Long id, String email, Cookie cookie) {
    }

    private Account account(Role role) throws Exception {
        String email = email(role.name().toLowerCase());
        Long id = users.create("User " + email, email, PASSWORD, role).getId();
        return new Account(id, email, login(email));
    }

    private JsonNode body(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString());
    }

    @BeforeEach
    void noop() {
    }

    // ---- authentication ----

    @Test
    void unauthenticatedRequestsAreRejected() throws Exception {
        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void loginWithWrongPasswordFailsWithGenericMessage() throws Exception {
        String email = email("emp");
        users.create("Emp", email, PASSWORD, Role.EMPLOYEE);
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"wrong-password-value\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void postWithoutCsrfTokenIsForbidden() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"a@b.com\",\"password\":\"x\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void shortPasswordIsRejectedOnCreate() {
        org.junit.jupiter.api.Assertions.assertThrows(
                com.workspaceconnect.common.exception.ApiException.class,
                () -> users.create("X", email("x"), "short", Role.EMPLOYEE));
    }

    @Test
    void currentUserIsReturned() throws Exception {
        Account a = account(Role.EMPLOYEE);
        mvc.perform(get("/api/users/me").cookie(a.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(a.email()))
                .andExpect(jsonPath("$.role").value("EMPLOYEE"));
    }

    // ---- registration with approval ----

    @Test
    void registrationRequiresAdminApprovalBeforeLogin() throws Exception {
        Account admin = account(Role.ADMIN);
        String email = gmail("newhire");
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(registerJson(email, "9876543210", REG_PASSWORD)))
                .andExpect(status().isAccepted());

        // cannot sign in yet, and a wrong password gets the generic message
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + REG_PASSWORD + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Your account is waiting for administrator approval."));
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"not-the-password-123\"}"))
                .andExpect(status().isUnauthorized());

        MvcResult list = mvc.perform(get("/api/users").param("all", "true").cookie(admin.cookie()))
                .andExpect(status().isOk()).andReturn();
        long id = -1;
        for (JsonNode u : body(list)) {
            if (email.equals(u.get("email").asString())) {
                id = u.get("id").asLong();
                assertThat(u.get("pending").asBoolean()).isTrue();
            }
        }
        assertThat(id).isPositive();

        mvc.perform(post("/api/users/" + id + "/approve").cookie(admin.cookie()).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pending").value(false));
        login(email, REG_PASSWORD);
    }

    @Test
    void employeeCannotApproveAndDeclineRemovesRequest() throws Exception {
        Account admin = account(Role.ADMIN);
        Account emp = account(Role.EMPLOYEE);
        String email = gmail("decline");
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(registerJson(email, "9876543211", REG_PASSWORD)))
                .andExpect(status().isAccepted());
        long id = -1;
        for (JsonNode u : body(mvc.perform(get("/api/users").param("all", "true").cookie(admin.cookie()))
                .andReturn())) {
            if (email.equals(u.get("email").asString())) {
                id = u.get("id").asLong();
            }
        }
        mvc.perform(post("/api/users/" + id + "/approve").cookie(emp.cookie()).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/users/" + id + "/registration").cookie(admin.cookie()).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + REG_PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registeringAnExistingEmailDoesNotRevealOrChangeIt() throws Exception {
        String email = gmail("existing");
        users.create("Existing", email, PASSWORD, Role.EMPLOYEE);
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(registerJson(email, "9876543212", "Some-Other-Long-9Password!")))
                .andExpect(status().isAccepted());
        // the original password still works; the imposter's does not
        login(email);
    }

    @Test
    void weakRegistrationPasswordIsRejected() throws Exception {
        // too short, no upper-case, no digit, no special character
        for (String weak : new String[] {"Sh0rt!", "alllowercase-9!!", "NoDigitsHere-!!", "NoSpecial9Chars1"}) {
            mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(registerJson(gmail("weakpw"), "9876543213", weak)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void registrationRejectsNonGmailAndMalformedEmails() throws Exception {
        for (String bad : new String[] {"someone@example.com", "someone@gmail.co", "no-at-sign.gmail.com",
                "a@gmail.com", ".dotstart@gmail.com", "dotend.@gmail.com", "bad name@gmail.com"}) {
            mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(registerJson(bad, "9876543214", REG_PASSWORD)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void registrationRequiresExactlyTenDigitMobileNumber() throws Exception {
        for (String bad : new String[] {"123456789", "12345678901", "98765abcde", "98765 43210", "+919876543210"}) {
            mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(registerJson(gmail("badphone"), bad, REG_PASSWORD)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void registrationRequiresLettersOnlyNames() throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"firstName\":\"R2D2\",\"lastName\":\"Hire\",\"email\":\"" + gmail("badname")
                        + "\",\"phone\":\"9876543215\",\"password\":\"" + REG_PASSWORD + "\"}"))
                .andExpect(status().isBadRequest());
    }

    // ---- authorization ----

    @Test
    void employeeCannotViewReportsButManagerCan() throws Exception {
        Account emp = account(Role.EMPLOYEE);
        Account mgr = account(Role.MANAGER);
        mvc.perform(get("/api/reports/weekly").cookie(emp.cookie())).andExpect(status().isForbidden());
        mvc.perform(get("/api/reports/weekly").cookie(mgr.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days.length()").value(7));
    }

    @Test
    void onlyAdminCanCreateUsers() throws Exception {
        Account mgr = account(Role.MANAGER);
        Account admin = account(Role.ADMIN);
        String payload = "{\"fullName\":\"New Person\",\"email\":\"" + email("new")
                + "\",\"password\":\"another-long-password\",\"role\":\"EMPLOYEE\"}";
        mvc.perform(post("/api/users").cookie(mgr.cookie()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(payload)).andExpect(status().isForbidden());
        mvc.perform(post("/api/users").cookie(admin.cookie()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(payload)).andExpect(status().isCreated());
    }

    // ---- attendance ----

    @Test
    void workModeCheckInCheckOutAndSharedPresence() throws Exception {
        Account a = account(Role.EMPLOYEE);
        Account hidden = account(Role.EMPLOYEE);

        MvcResult created = mvc.perform(post("/api/attendance").cookie(a.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"workMode\":\"OFFICE\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PLANNED")).andReturn();
        long id = body(created).get("id").asLong();

        mvc.perform(post("/api/attendance").cookie(hidden.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"workMode\":\"OFFICE\",\"shared\":false}"))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/attendance/" + id + "/check-in").cookie(a.cookie()).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CHECKED_IN"));
        // another user cannot touch it
        mvc.perform(post("/api/attendance/" + id + "/check-out").cookie(hidden.cookie()).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/attendance/" + id + "/check-out").cookie(a.cookie()).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));

        MvcResult team = mvc.perform(get("/api/attendance/team/today").cookie(a.cookie()))
                .andExpect(status().isOk()).andReturn();
        List<Long> ids = new ArrayList<>();
        body(team).forEach(n -> ids.add(n.get("userId").asLong()));
        assertThat(ids).contains(a.id()).doesNotContain(hidden.id());
    }

    @Test
    void pastDatesCannotBeSet() throws Exception {
        Account a = account(Role.EMPLOYEE);
        mvc.perform(post("/api/attendance").cookie(a.cookie()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"workDate\":\"" + LocalDate.now().minusDays(3) + "\",\"workMode\":\"WFH\"}"))
                .andExpect(status().isBadRequest());
    }

    // ---- office network verification ----

    @Autowired
    com.workspaceconnect.attendance.OfficeNetworkService network;

    @Test
    void networkCheckMatchesConfiguredRanges() {
        // test profile configures 10.20.0.0/16 and 192.168.5.0/24
        assertThat(network.isAllowed("10.20.30.40")).isTrue();
        assertThat(network.isAllowed("192.168.5.200")).isTrue();
        assertThat(network.isAllowed("192.168.6.1")).isFalse();
        assertThat(network.isAllowed("8.8.8.8")).isFalse();
        assertThat(network.isAllowed("not-an-ip")).isFalse();
        assertThat(network.isAllowed("::ffff:10.20.1.1")).isTrue();
    }

    private MvcResult checkInFrom(Account a, String remoteAddr) throws Exception {
        MvcResult created = mvc.perform(post("/api/attendance").cookie(a.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"workMode\":\"OFFICE\"}"))
                .andExpect(status().isCreated()).andReturn();
        long id = body(created).get("id").asLong();
        return mvc.perform(post("/api/attendance/" + id + "/check-in").cookie(a.cookie()).with(csrf())
                .with(req -> {
                    req.setRemoteAddr(remoteAddr);
                    return req;
                })).andExpect(status().isOk()).andReturn();
    }

    @Test
    void checkInRecordsWhetherRequestCameFromOfficeNetwork() throws Exception {
        Account inOffice = account(Role.EMPLOYEE);
        Account remote = account(Role.EMPLOYEE);
        assertThat(body(checkInFrom(inOffice, "10.20.30.40")).get("onOfficeNetwork").asBoolean()).isTrue();
        assertThat(body(checkInFrom(remote, "8.8.8.8")).get("onOfficeNetwork").asBoolean()).isFalse();
    }

    @Test
    void forwardedForHeaderIsIgnoredUnlessTrusted() throws Exception {
        Account a = account(Role.EMPLOYEE);
        MvcResult created = mvc.perform(post("/api/attendance").cookie(a.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"workMode\":\"OFFICE\"}")).andReturn();
        long id = body(created).get("id").asLong();
        MvcResult r = mvc.perform(post("/api/attendance/" + id + "/check-in").cookie(a.cookie()).with(csrf())
                .header("X-Forwarded-For", "10.20.30.40").with(req -> {
                    req.setRemoteAddr("8.8.8.8");
                    return req;
                })).andExpect(status().isOk()).andReturn();
        assertThat(body(r).get("onOfficeNetwork").asBoolean()).isFalse();
    }

    @Test
    void networkResultIsNotVisibleToTeammatesButManagersSeeItInReports() throws Exception {
        Account emp = account(Role.EMPLOYEE);
        Account mate = account(Role.EMPLOYEE);
        Account mgr = account(Role.MANAGER);
        checkInFrom(emp, "10.20.30.40");

        MvcResult team = mvc.perform(get("/api/attendance/team/today").cookie(mate.cookie()))
                .andExpect(status().isOk()).andReturn();
        for (JsonNode p : body(team)) {
            assertThat(p.has("onOfficeNetwork")).isFalse();
        }

        MvcResult report = mvc.perform(get("/api/reports/weekly").cookie(mgr.cookie()))
                .andExpect(status().isOk()).andReturn();
        assertThat(body(report).get("networkVerifiedCheckIns").asLong()).isGreaterThanOrEqualTo(1);
        mvc.perform(get("/api/reports/weekly").cookie(mate.cookie())).andExpect(status().isForbidden());
    }

    // ---- social ----

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    @Test
    void postsCommentsReactionsAndOwnership() throws Exception {
        Account author = account(Role.EMPLOYEE);
        Account other = account(Role.EMPLOYEE);

        MvcResult created = mvc.perform(multipart("/api/posts").file(new MockMultipartFile("image", "a.png",
                "image/png", PNG)).param("content", "Hello team").cookie(author.cookie()).with(csrf()))
                .andExpect(status().isCreated()).andReturn();
        long postId = body(created).get("id").asLong();

        mvc.perform(get("/api/posts/" + postId + "/image").cookie(other.cookie()))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .contentType("image/png"));

        mvc.perform(post("/api/posts/" + postId + "/comments").cookie(other.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Nice\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/posts/" + postId + "/reactions").cookie(other.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"LIKE\"}"))
                .andExpect(status().isNoContent());
        // changing reaction replaces it rather than adding another
        mvc.perform(post("/api/posts/" + postId + "/reactions").cookie(other.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"CELEBRATE\"}"))
                .andExpect(status().isNoContent());

        MvcResult feed = mvc.perform(get("/api/posts").cookie(other.cookie()))
                .andExpect(status().isOk()).andReturn();
        JsonNode mine = null;
        for (JsonNode p : body(feed).get("items")) {
            if (p.get("id").asLong() == postId) {
                mine = p;
            }
        }
        assertThat(mine).isNotNull();
        assertThat(mine.get("comments").size()).isEqualTo(1);
        assertThat(mine.get("myReaction").asString()).isEqualTo("CELEBRATE");
        assertThat(mine.get("reactionCounts").get("CELEBRATE").asInt()).isEqualTo(1);
        assertThat(mine.get("canDelete").asBoolean()).isFalse();

        // author got in-app notifications
        MvcResult notes = mvc.perform(get("/api/notifications").cookie(author.cookie()))
                .andExpect(status().isOk()).andReturn();
        assertThat(body(notes).get("items").size()).isGreaterThanOrEqualTo(2);

        mvc.perform(delete("/api/posts/" + postId).cookie(other.cookie()).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/posts/" + postId).cookie(author.cookie()).with(csrf()))
                .andExpect(status().isNoContent());
    }

    @Test
    void nonImageUploadIsRejected() throws Exception {
        Account a = account(Role.EMPLOYEE);
        mvc.perform(multipart("/api/posts").file(new MockMultipartFile("image", "evil.png", "image/png",
                "<script>alert(1)</script>".getBytes())).param("content", "x").cookie(a.cookie()).with(csrf()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void errorResponsesDoNotLeakInternals() throws Exception {
        Account a = account(Role.EMPLOYEE);
        MvcResult r = mvc.perform(post("/api/posts/999999/comments").cookie(a.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"x\"}"))
                .andExpect(status().isNotFound()).andReturn();
        assertThat(r.getResponse().getContentAsString()).doesNotContain("Exception").doesNotContain("at com.");
    }

    // ---- work zone check-in ----

    private String zoneToken(Account display) throws Exception {
        MvcResult r = mvc.perform(get("/api/zone/token").cookie(display.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshSeconds").value(5))
                .andReturn();
        return body(r).get("token").asString();
    }

    private org.springframework.test.web.servlet.ResultActions zoneCheckIn(Account a, String token) throws Exception {
        return mvc.perform(post("/api/zone/check-in").cookie(a.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"));
    }

    @Test
    void onlyFacilityAndAdminCanOpenTheZoneDisplay() throws Exception {
        Account emp = account(Role.EMPLOYEE);
        Account mgr = account(Role.MANAGER);
        mvc.perform(get("/api/zone/token").cookie(emp.cookie())).andExpect(status().isForbidden());
        mvc.perform(get("/api/zone/token").cookie(mgr.cookie())).andExpect(status().isForbidden());
        mvc.perform(get("/api/zone/today").cookie(emp.cookie())).andExpect(status().isForbidden());
        mvc.perform(get("/api/zone/token")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/zone/token").cookie(account(Role.FACILITY).cookie())).andExpect(status().isOk());
        mvc.perform(get("/api/zone/token").cookie(account(Role.ADMIN).cookie())).andExpect(status().isOk());
    }

    @Test
    void facilityAccountCanDoNothingExceptShowTheQrCode() throws Exception {
        Account facility = account(Role.FACILITY);
        mvc.perform(get("/api/users/me").cookie(facility.cookie())).andExpect(status().isOk());
        mvc.perform(get("/api/zone/token").cookie(facility.cookie())).andExpect(status().isOk());
        mvc.perform(get("/api/zone/today").cookie(facility.cookie())).andExpect(status().isForbidden());
        mvc.perform(get("/api/posts").cookie(facility.cookie())).andExpect(status().isForbidden());
        mvc.perform(get("/api/attendance/me/today").cookie(facility.cookie())).andExpect(status().isForbidden());
        mvc.perform(get("/api/reports/weekly").cookie(facility.cookie())).andExpect(status().isForbidden());
        mvc.perform(get("/api/streaks/overview").cookie(facility.cookie())).andExpect(status().isForbidden());
        mvc.perform(get("/api/notifications").cookie(facility.cookie())).andExpect(status().isForbidden());
        mvc.perform(post("/api/zone/check-in").cookie(facility.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"x\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void scanningTheZoneCodeChecksInAndMarksTheEmployeeInTheZone() throws Exception {
        Account mgr = account(Role.MANAGER);
        Account emp = account(Role.EMPLOYEE);
        String token = zoneToken(account(Role.FACILITY));

        zoneCheckIn(emp, token).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CHECKED_IN"))
                .andExpect(jsonPath("$.workMode").value("OFFICE"))
                .andExpect(jsonPath("$.zoneVerifiedAt").isNotEmpty());
        // scanning again is harmless
        zoneCheckIn(emp, token).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CHECKED_IN"));

        MvcResult today = mvc.perform(get("/api/zone/today").cookie(mgr.cookie()))
                .andExpect(status().isOk()).andReturn();
        String state = null;
        for (JsonNode m : body(today).get("members")) {
            if (m.get("userId").asLong() == emp.id()) {
                state = m.get("state").asString();
            }
        }
        assertThat(state).isEqualTo("IN_ZONE");
    }

    @Test
    void plainCheckInIsNotCountedAsInTheZone() throws Exception {
        Account mgr = account(Role.MANAGER);
        Account emp = account(Role.EMPLOYEE);
        checkInFrom(emp, "10.20.30.40");
        MvcResult today = mvc.perform(get("/api/zone/today").cookie(mgr.cookie())).andReturn();
        String state = null;
        for (JsonNode m : body(today).get("members")) {
            if (m.get("userId").asLong() == emp.id()) {
                state = m.get("state").asString();
            }
        }
        assertThat(state).isEqualTo("CHECKED_IN_NOT_IN_ZONE");
    }

    @Test
    void invalidZoneCodesAreRejectedWithAGenericMessage() throws Exception {
        Account emp = account(Role.EMPLOYEE);
        zoneCheckIn(emp, "1.forged").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("This code has expired. Scan the code on the screen again."));
        mvc.perform(post("/api/zone/check-in").cookie(emp.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/attendance/me/today").cookie(emp.cookie())).andExpect(status().isOk());
    }

    @Test
    void zoneCheckInRequiresLoginAndCsrf() throws Exception {
        mvc.perform(post("/api/zone/check-in").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"x\"}")).andExpect(status().isUnauthorized());
        Account emp = account(Role.EMPLOYEE);
        mvc.perform(post("/api/zone/check-in").cookie(emp.cookie()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"x\"}")).andExpect(status().isForbidden());
    }

    @Test
    void zoneCheckInAfterCheckOutIsRefused() throws Exception {
        Account emp = account(Role.EMPLOYEE);
        String token = zoneToken(account(Role.FACILITY));
        MvcResult in = zoneCheckIn(emp, token).andExpect(status().isOk()).andReturn();
        long id = body(in).get("id").asLong();
        mvc.perform(post("/api/zone/check-out").cookie(emp.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.checkOutAt").isNotEmpty());
        zoneCheckIn(emp, token).andExpect(status().isConflict());
    }

    @Test
    void feedPageSizeIsCapped() throws Exception {
        Account a = account(Role.EMPLOYEE);
        mvc.perform(get("/api/posts").param("size", "100000").cookie(a.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(50));
    }

    @Test
    void changePasswordOtpFlow() throws Exception {
        Account a = account(Role.EMPLOYEE);
        String oldPw = PASSWORD;
        String newPw = "Brand-New-Secure-Pass-123!";

        // 1. Wrong current password -> 400
        mvc.perform(post("/api/users/me/password/request-otp").cookie(a.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"wrong-password\",\"newPassword\":\"" + newPw + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Current password is incorrect"));

        // 2. Weak new password -> 400
        mvc.perform(post("/api/users/me/password/request-otp").cookie(a.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + oldPw + "\",\"newPassword\":\"weak\"}"))
                .andExpect(status().isBadRequest());

        // 3. Valid request OTP -> 200
        mvc.perform(post("/api/users/me/password/request-otp").cookie(a.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + oldPw + "\",\"newPassword\":\"" + newPw + "\"}"))
                .andExpect(status().isOk());

        List<PasswordChangeOtp> list = otps.findByUserIdAndUsedAtIsNull(a.id());
        assertThat(list).isNotEmpty();
        String validOtp = null;
        for (int i = 0; i < 1_000_000; i++) {
            String candidate = String.format("%06d", i);
            if (UserService.hashOtp(a.id(), candidate).equals(list.get(0).getOtpHash())) {
                validOtp = candidate;
                break;
            }
        }
        assertThat(validOtp).isNotNull();

        // 4. Invalid OTP -> 400
        mvc.perform(put("/api/users/me/password").cookie(a.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + oldPw + "\",\"newPassword\":\"" + newPw + "\",\"otp\":\"000000\"}"))
                .andExpect(status().isBadRequest());

        // 5. Valid OTP -> 204
        mvc.perform(put("/api/users/me/password").cookie(a.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + oldPw + "\",\"newPassword\":\"" + newPw + "\",\"otp\":\"" + validOtp + "\"}"))
                .andExpect(status().isNoContent());

        // Old password no longer works
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + a.email() + "\",\"password\":\"" + oldPw + "\"}"))
                .andExpect(status().isUnauthorized());

        // New password works
        login(a.email(), newPw);
    }

    @Test
    void userProfilePhotoUploadAndRetrieval() throws Exception {
        Account a = account(Role.EMPLOYEE);
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
        MockMultipartFile file = new MockMultipartFile("image", "avatar.png", "image/png", pngBytes);

        // Upload photo
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/users/me/photo")
                .file(file).cookie(a.cookie()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasProfileImage").value(true));

        // Get photo
        mvc.perform(get("/api/users/" + a.id() + "/photo").cookie(a.cookie()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"));

        // Delete photo
        mvc.perform(delete("/api/users/me/photo").cookie(a.cookie()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasProfileImage").value(false));

        // Get photo after delete -> 404
        mvc.perform(get("/api/users/" + a.id() + "/photo").cookie(a.cookie()))
                .andExpect(status().isNotFound());
    }
}
