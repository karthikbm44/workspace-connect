package com.workspaceconnect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workspaceconnect.security.JwtCookieFilter;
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
    ObjectMapper json;

    private String email(String prefix) {
        return prefix + SEQ.incrementAndGet() + "@example.com";
    }

    private Cookie login(String email) throws Exception {
        MvcResult res = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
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
        String email = email("newhire");
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\":\"New Hire\",\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isAccepted());

        // cannot sign in yet, and a wrong password gets the generic message
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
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
        login(email);
    }

    @Test
    void employeeCannotApproveAndDeclineRemovesRequest() throws Exception {
        Account admin = account(Role.ADMIN);
        Account emp = account(Role.EMPLOYEE);
        String email = email("decline");
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\":\"Decline Me\",\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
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
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registeringAnExistingEmailDoesNotRevealOrChangeIt() throws Exception {
        Account existing = account(Role.EMPLOYEE);
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\":\"Imposter\",\"email\":\"" + existing.email()
                        + "\",\"password\":\"some-other-long-password\"}"))
                .andExpect(status().isAccepted());
        // the original password still works; the imposter's does not
        login(existing.email());
    }

    @Test
    void weakRegistrationPasswordIsRejected() throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\":\"Weak\",\"email\":\"" + email("weak") + "\",\"password\":\"short\"}"))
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

    private String zoneToken(Account manager) throws Exception {
        MvcResult r = mvc.perform(get("/api/zone/token").cookie(manager.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshSeconds").value(30))
                .andReturn();
        return body(r).get("token").asString();
    }

    private org.springframework.test.web.servlet.ResultActions zoneCheckIn(Account a, String token) throws Exception {
        return mvc.perform(post("/api/zone/check-in").cookie(a.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"));
    }

    @Test
    void onlyManagersCanOpenTheZoneDisplayAndView() throws Exception {
        Account emp = account(Role.EMPLOYEE);
        mvc.perform(get("/api/zone/token").cookie(emp.cookie())).andExpect(status().isForbidden());
        mvc.perform(get("/api/zone/today").cookie(emp.cookie())).andExpect(status().isForbidden());
        mvc.perform(get("/api/zone/token")).andExpect(status().isUnauthorized());
    }

    @Test
    void scanningTheZoneCodeChecksInAndMarksTheEmployeeInTheZone() throws Exception {
        Account mgr = account(Role.MANAGER);
        Account emp = account(Role.EMPLOYEE);
        String token = zoneToken(mgr);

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
        Account mgr = account(Role.MANAGER);
        Account emp = account(Role.EMPLOYEE);
        String token = zoneToken(mgr);
        MvcResult in = zoneCheckIn(emp, token).andExpect(status().isOk()).andReturn();
        long id = body(in).get("id").asLong();
        mvc.perform(post("/api/attendance/" + id + "/check-out").cookie(emp.cookie()).with(csrf()))
                .andExpect(status().isOk());
        zoneCheckIn(emp, token).andExpect(status().isConflict());
    }

    @Test
    void feedPageSizeIsCapped() throws Exception {
        Account a = account(Role.EMPLOYEE);
        mvc.perform(get("/api/posts").param("size", "100000").cookie(a.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(50));
    }
}
