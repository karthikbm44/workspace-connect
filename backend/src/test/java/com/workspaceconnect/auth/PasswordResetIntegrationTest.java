package com.workspaceconnect.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workspaceconnect.user.Role;
import com.workspaceconnect.user.UserService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wsc-reset;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.office-timezone=UTC",
        "app.public-url=http://app.test"
})
@AutoConfigureMockMvc
class PasswordResetIntegrationTest {

    private static final String OLD_PASSWORD = "correct-horse-battery";
    private static final String NEW_PASSWORD = "Brand-New-Pass-7word!";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    MockMvc mvc;
    @Autowired
    UserService users;
    @Autowired
    PasswordResetTokenRepository tokens;
    @Autowired
    org.springframework.security.crypto.password.PasswordEncoder encoder;
    @MockitoBean
    MailService mail;

    @BeforeEach
    void resetMock() {
        org.mockito.Mockito.reset(mail);
    }

    private String newUser() {
        String email = "reset" + SEQ.incrementAndGet() + "@gmail.com";
        users.create("Reset Person", email, OLD_PASSWORD, Role.EMPLOYEE);
        return email;
    }

    private void forgot(String email) throws Exception {
        mvc.perform(post("/api/auth/forgot-password").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("If an account exists")));
    }

    private String emailedToken(String email) {
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mail).sendPasswordReset(eq(email), anyString(), link.capture(), anyLong());
        assertThat(link.getValue()).startsWith("http://app.test/reset-password?token=");
        return link.getValue().substring(link.getValue().indexOf("token=") + 6);
    }

    private org.springframework.test.web.servlet.ResultActions reset(String token, String password) throws Exception {
        return mvc.perform(post("/api/auth/reset-password").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"password\":\"" + password + "\"}"));
    }

    private org.springframework.test.web.servlet.ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    @Test
    void emailedLinkSetsANewPasswordThatWorksAtNextLoginAndCannotBeReused() throws Exception {
        String email = newUser();
        forgot(email);
        String token = emailedToken(email);

        reset(token, NEW_PASSWORD).andExpect(status().isOk());

        login(email, NEW_PASSWORD).andExpect(status().isOk());
        login(email, OLD_PASSWORD).andExpect(status().isUnauthorized());
        // the link works once only
        reset(token, "Another-Pass-8word!").andExpect(status().isBadRequest());
        login(email, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void unknownEmailGetsTheSameReplyAndNoEmail() throws Exception {
        forgot("nobody" + SEQ.incrementAndGet() + "@gmail.com");
        verify(mail, never()).sendPasswordReset(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    void pendingAndDeactivatedAccountsGetNoEmail() throws Exception {
        String pending = "pending" + SEQ.incrementAndGet() + "@gmail.com";
        users.register("Pending", "Person", pending, "9876543210", "Correct-Horse-9Battery!");
        forgot(pending);

        String off = newUser();
        Long id = users.listAll().stream().filter(u -> u.getEmail().equals(off)).findFirst().orElseThrow().getId();
        Long adminId = users.create("Admin", "admin" + SEQ.incrementAndGet() + "@gmail.com", OLD_PASSWORD, Role.ADMIN)
                .getId();
        users.updateByAdmin(adminId, id, null, false);
        forgot(off);

        verify(mail, never()).sendPasswordReset(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    void anExpiredLinkIsRejected() throws Exception {
        String email = newUser();
        Long id = users.listAll().stream().filter(u -> u.getEmail().equals(email)).findFirst().orElseThrow().getId();
        Instant past = Instant.now().minus(2, ChronoUnit.HOURS);
        tokens.save(new PasswordResetToken(id, PasswordResetService.hash("expired-token-value"),
                past.plus(30, ChronoUnit.MINUTES), past));

        reset("expired-token-value", NEW_PASSWORD).andExpect(status().isBadRequest());
        login(email, OLD_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void anUnknownOrBlankTokenIsRejected() throws Exception {
        reset("not-a-real-token", NEW_PASSWORD).andExpect(status().isBadRequest());
        reset("", NEW_PASSWORD).andExpect(status().isBadRequest());
    }

    @Test
    void aWeakNewPasswordIsRejectedAndTheLinkStillWorks() throws Exception {
        String email = newUser();
        forgot(email);
        String token = emailedToken(email);

        reset(token, "short").andExpect(status().isBadRequest());
        reset(token, "alllowercase-no-digits").andExpect(status().isBadRequest());
        login(email, OLD_PASSWORD).andExpect(status().isOk());

        reset(token, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void aNewRequestReplacesTheEarlierLink() throws Exception {
        String email = newUser();
        forgot(email);
        forgot(email);
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mail, times(2)).sendPasswordReset(eq(email), anyString(), link.capture(), anyLong());
        String first = link.getAllValues().get(0).substring(link.getAllValues().get(0).indexOf("token=") + 6);
        String second = link.getAllValues().get(1).substring(link.getAllValues().get(1).indexOf("token=") + 6);

        reset(first, NEW_PASSWORD).andExpect(status().isBadRequest());
        reset(second, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void resetEmailsAreLimitedPerAccountPerHour() throws Exception {
        String email = newUser();
        for (int i = 0; i < PasswordResetService.MAX_REQUESTS_PER_HOUR + 2; i++) {
            forgot(email);
        }
        verify(mail, times(PasswordResetService.MAX_REQUESTS_PER_HOUR))
                .sendPasswordReset(eq(email), anyString(), anyString(), anyLong());
    }

    @Test
    void onlyTheHashOfTheTokenIsStored() throws Exception {
        String email = newUser();
        forgot(email);
        String token = emailedToken(email);
        assertThat(tokens.findByTokenHash(token)).isEmpty();
        assertThat(tokens.findByTokenHash(PasswordResetService.hash(token))).isPresent();
    }

    @Test
    void anAccountRequestEmailsAdministratorsOnlyAndOnlyForNewRequests() throws Exception {
        String admin = "admin" + SEQ.incrementAndGet() + "@gmail.com";
        String manager = "manager" + SEQ.incrementAndGet() + "@gmail.com";
        users.create("Notify Admin", admin, OLD_PASSWORD, Role.ADMIN);
        users.create("Notify Manager", manager, OLD_PASSWORD, Role.MANAGER);

        String requester = "requester" + SEQ.incrementAndGet() + "@gmail.com";
        users.register("New", "Joiner", requester, "9876543210", "Correct-Horse-9Battery!");

        verify(mail).sendAccountRequestNotice(eq(admin), eq("New Joiner"), eq(requester), eq("http://app.test/admin"));
        verify(mail, never()).sendAccountRequestNotice(eq(manager), anyString(), anyString(), anyString());

        org.mockito.Mockito.reset(mail);
        users.register("New", "Joiner", requester, "9876543210", "Correct-Horse-9Battery!");
        verify(mail, never()).sendAccountRequestNotice(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void approvingARequestEmailsTheRequesterOnce() throws Exception {
        Long adminId = users.create("Approver", "approver" + SEQ.incrementAndGet() + "@gmail.com", OLD_PASSWORD,
                Role.ADMIN).getId();
        String requester = "joiner" + SEQ.incrementAndGet() + "@gmail.com";
        users.register("Happy", "Joiner", requester, "9876543210", "Correct-Horse-9Battery!");
        Long id = users.listAll().stream().filter(u -> u.getEmail().equals(requester)).findFirst().orElseThrow()
                .getId();
        verify(mail, never()).sendAccountApproved(anyString(), anyString(), anyString());

        users.approve(adminId, id);
        verify(mail).sendAccountApproved(eq(requester), eq("Happy Joiner"), eq("http://app.test/login"));

        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class, () -> users.approve(adminId, id));
        verify(mail, times(1)).sendAccountApproved(anyString(), anyString(), anyString());
    }
}
