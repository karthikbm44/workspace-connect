package com.workspaceconnect.demo;

import com.workspaceconnect.attendance.AttendanceRepository;
import com.workspaceconnect.attendance.AttendanceSession;
import com.workspaceconnect.attendance.AttendanceStatus;
import com.workspaceconnect.attendance.WorkMode;
import com.workspaceconnect.audit.AuditLog;
import com.workspaceconnect.audit.AuditLogRepository;
import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.config.AppProperties;
import com.workspaceconnect.notification.Notification;
import com.workspaceconnect.notification.NotificationRepository;
import com.workspaceconnect.social.comment.Comment;
import com.workspaceconnect.social.comment.CommentRepository;
import com.workspaceconnect.social.post.Post;
import com.workspaceconnect.social.post.PostRepository;
import com.workspaceconnect.social.reaction.Reaction;
import com.workspaceconnect.social.reaction.ReactionRepository;
import com.workspaceconnect.social.reaction.ReactionType;
import com.workspaceconnect.user.Role;
import com.workspaceconnect.user.User;
import com.workspaceconnect.user.UserRepository;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Optional showcase data, enabled only with {@code app.demo.enabled=true} (env DEMO_DATA=true).
 * Accounts and content are created once; attendance for recent days and "today" is topped up on every start.
 * Passwords are random, generated at creation time and written only to the credentials file.
 */
@Component
@Order(100)
@ConditionalOnProperty(name = "app.demo.enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private static final String DOMAIN = "@workspace.local";
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";

    private record Person(String name, String email, Role role) {
    }

    private static final Person MANAGER = new Person("Meera Joshi", "meera.joshi" + DOMAIN, Role.MANAGER);
    private static final Person PRIYA = new Person("Priya Sharma", "priya.sharma" + DOMAIN, Role.EMPLOYEE);
    private static final Person RAHUL = new Person("Rahul Verma", "rahul.verma" + DOMAIN, Role.EMPLOYEE);
    private static final Person ANANYA = new Person("Ananya Iyer", "ananya.iyer" + DOMAIN, Role.EMPLOYEE);
    private static final Person VIKRAM = new Person("Vikram Singh", "vikram.singh" + DOMAIN, Role.EMPLOYEE);
    private static final Person NEHA = new Person("Neha Kapoor", "neha.kapoor" + DOMAIN, Role.EMPLOYEE);
    private static final Person ARJUN = new Person("Arjun Nair", "arjun.nair" + DOMAIN, Role.EMPLOYEE);
    private static final Person DEMO = new Person("Demo Employee", "demo.employee" + DOMAIN, Role.EMPLOYEE);
    private static final Person DIVYA = new Person("Divya Menon", "divya.menon" + DOMAIN, Role.EMPLOYEE);
    private static final Person SANJAY = new Person("Sanjay Rao", "sanjay.rao" + DOMAIN, Role.EMPLOYEE);
    private static final Person KIRAN = new Person("Kiran Patel", "kiran.patel" + DOMAIN, Role.EMPLOYEE);
    private static final Person SNEHA = new Person("Sneha Reddy", "sneha.reddy" + DOMAIN, Role.EMPLOYEE);
    private static final Person MOHAN = new Person("Mohan Das", "mohan.das" + DOMAIN, Role.EMPLOYEE);

    private static final List<Person> ACTIVE_STAFF = List.of(MANAGER, PRIYA, RAHUL, ANANYA, VIKRAM, NEHA, ARJUN, DEMO,
            DIVYA, SANJAY);
    private static final List<Person> HISTORY_STAFF = List.of(PRIYA, RAHUL, ANANYA, VIKRAM, NEHA, ARJUN, DEMO, MANAGER,
            DIVYA, SANJAY);

    private final UserRepository users;
    private final AttendanceRepository attendance;
    private final PostRepository posts;
    private final CommentRepository comments;
    private final ReactionRepository reactions;
    private final NotificationRepository notifications;
    private final AuditLogRepository audit;
    private final PasswordEncoder encoder;
    private final OfficeClock clock;
    private final AppProperties props;
    private final TransactionTemplate tx;
    private final String credentialsFile;
    private final SecureRandom secure = new SecureRandom();

    public DemoDataSeeder(UserRepository users, AttendanceRepository attendance, PostRepository posts,
                          CommentRepository comments, ReactionRepository reactions,
                          NotificationRepository notifications, AuditLogRepository audit, PasswordEncoder encoder,
                          OfficeClock clock, AppProperties props, PlatformTransactionManager txManager,
                          @Value("${app.demo.credentials-file:../DEMO_CREDENTIALS.txt}") String credentialsFile) {
        this.users = users;
        this.attendance = attendance;
        this.posts = posts;
        this.comments = comments;
        this.reactions = reactions;
        this.notifications = notifications;
        this.audit = audit;
        this.encoder = encoder;
        this.clock = clock;
        this.props = props;
        this.tx = new TransactionTemplate(txManager);
        this.credentialsFile = credentialsFile;
    }

    @Override
    public void run(ApplicationArguments args) {
        tx.executeWithoutResult(status -> seed());
    }

    private void seed() {
        Instant now = clock.now();
        boolean first = users.findByEmailIgnoreCase(MANAGER.email()).isEmpty();
        Map<String, String> created = new LinkedHashMap<>();

        if (first) {
            createAccounts(now, created);
            createSocialContent(now);
            createNotifications(now);
        }
        addHistory();
        addToday(now);

        if (!created.isEmpty()) {
            writeCredentials(created);
        }
        log.info("Demo data ready (first run: {})", first);
    }

    // ---------------------------------------------------------------- accounts

    private void createAccounts(Instant now, Map<String, String> created) {
        Instant joined = now.minus(60, ChronoUnit.DAYS);
        for (Person p : ACTIVE_STAFF) {
            createUser(p, true, false, joined, created);
        }
        createUser(KIRAN, false, false, joined, created);
        createUser(SNEHA, false, true, now.minus(2, ChronoUnit.HOURS), created);
        createUser(MOHAN, false, true, now.minus(30, ChronoUnit.MINUTES), created);

        User admin = admin();
        if (admin != null) {
            audit.save(new AuditLog(admin.getId(), "ACCOUNT_APPROVED", "USER", id(PRIYA), null,
                    now.minus(59, ChronoUnit.DAYS)));
            audit.save(new AuditLog(admin.getId(), "USER_DEACTIVATED", "USER", id(KIRAN), null,
                    now.minus(10, ChronoUnit.DAYS)));
            audit.save(new AuditLog(admin.getId(), "USER_ROLE_CHANGED", "USER", id(MANAGER.email()), "role=MANAGER",
                    now.minus(58, ChronoUnit.DAYS)));
        }
    }

    private void createUser(Person p, boolean active, boolean pending, Instant createdAt, Map<String, String> created) {
        String password = randomPassword();
        User u = new User(p.name(), p.email(), encoder.encode(password), p.role(), createdAt);
        u.setActive(active);
        u.setPending(pending);
        users.save(u);
        created.put(p.email(), password);
    }

    private String randomPassword() {
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            sb.append(ALPHABET.charAt(secure.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    private User admin() {
        String email = props.bootstrap() == null ? null : props.bootstrap().adminEmail();
        return email == null || email.isBlank() ? null : users.findByEmailIgnoreCase(email).orElse(null);
    }

    private Long id(Person p) {
        return id(p.email());
    }

    private Long id(String email) {
        return users.findByEmailIgnoreCase(email).map(User::getId).orElse(null);
    }

    // ---------------------------------------------------------------- feed

    private void createSocialContent(Instant now) {
        Post welcome = post(MANAGER, "Welcome to WorkSpace Connect! Set where you're working each morning so the team "
                + "knows who's around. Updates and photos are always welcome here.", null, now.minus(72, ChronoUnit.HOURS));
        Post lunch = post(PRIYA, "Team lunch today was great. Thanks to everyone who joined!",
                image("Team lunch", new Color(0xF59E0B), new Color(0xEF4444)), now.minus(30, ChronoUnit.HOURS));
        Post client = post(RAHUL, "Working from the client site this week. Back in the office on Thursday.", null,
                now.minus(26, ChronoUnit.HOURS));
        Post plants = post(ANANYA, "New plants for the office corner. Please help keep them watered!",
                image("Office plants", new Color(0x10B981), new Color(0x3B82F6)), now.minus(9, ChronoUnit.HOURS));
        Post slides = post(NEHA, "Does anyone have the slides from last week's demo? I can't find them.", null,
                now.minus(4, ChronoUnit.HOURS));
        Post reminder = post(VIKRAM, "Reminder: please update your work mode before 10am so the team plan is accurate.",
                null, now.minus(90, ChronoUnit.MINUTES));

        comment(welcome, PRIYA, "Happy to be here!", now.minus(71, ChronoUnit.HOURS));
        comment(welcome, RAHUL, "Great idea, much easier than the group chat.", now.minus(70, ChronoUnit.HOURS));
        comment(lunch, ANANYA, "That pasta was amazing.", now.minus(29, ChronoUnit.HOURS));
        comment(lunch, ARJUN, "Next one is on me.", now.minus(28, ChronoUnit.HOURS));
        comment(lunch, MANAGER, "Love seeing the team together.", now.minus(27, ChronoUnit.HOURS));
        comment(plants, VIKRAM, "Nice! I'll take the Monday watering shift.", now.minus(8, ChronoUnit.HOURS));
        comment(slides, PRIYA, "I'll share them in a few minutes.", now.minus(3, ChronoUnit.HOURS));
        comment(slides, NEHA, "Thank you!", now.minus(150, ChronoUnit.MINUTES));

        react(welcome, PRIYA, ReactionType.LIKE, now);
        react(welcome, RAHUL, ReactionType.LIKE, now);
        react(welcome, ANANYA, ReactionType.CELEBRATE, now);
        react(lunch, MANAGER, ReactionType.LOVE, now);
        react(lunch, ANANYA, ReactionType.LOVE, now);
        react(lunch, ARJUN, ReactionType.LIKE, now);
        react(lunch, VIKRAM, ReactionType.LAUGH, now);
        react(client, MANAGER, ReactionType.LIKE, now);
        react(plants, PRIYA, ReactionType.CELEBRATE, now);
        react(plants, NEHA, ReactionType.LIKE, now);
        react(reminder, ARJUN, ReactionType.LIKE, now);
    }

    private Post post(Person author, String text, String imageKey, Instant at) {
        return posts.save(new Post(id(author), text, imageKey, at));
    }

    private void comment(Post p, Person author, String text, Instant at) {
        comments.save(new Comment(p.getId(), id(author), text, at));
    }

    private void react(Post p, Person who, ReactionType type, Instant now) {
        reactions.save(new Reaction(p.getId(), id(who), type, now.minus(5, ChronoUnit.HOURS)));
    }

    /** Draws a simple coloured picture and stores it like an uploaded image. Returns the object key. */
    private String image(String title, Color from, Color to) {
        try {
            Path root = Path.of(props.storage().directory()).toAbsolutePath().normalize();
            Files.createDirectories(root);
            BufferedImage img = new BufferedImage(640, 360, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setPaint(new GradientPaint(0, 0, from, 640, 360, to));
            g.fillRect(0, 0, 640, 360);
            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 44));
            int w = g.getFontMetrics().stringWidth(title);
            g.drawString(title, (640 - w) / 2, 195);
            g.dispose();
            String key = UUID.randomUUID() + ".png";
            ImageIO.write(img, "png", root.resolve(key).toFile());
            return key;
        } catch (IOException | RuntimeException e) {
            log.warn("Could not create demo image", e);
            return null;
        }
    }

    // ---------------------------------------------------------------- notifications

    private void createNotifications(Instant now) {
        for (Long uid : java.util.Arrays.asList(id(MANAGER), adminId())) {
            if (uid == null) {
                continue;
            }
            notifications.save(new Notification(uid, "ACCOUNT_REQUEST",
                    "New account request from Sneha Reddy is waiting for approval.", now.minus(2, ChronoUnit.HOURS)));
            notifications.save(new Notification(uid, "ACCOUNT_REQUEST",
                    "New account request from Mohan Das is waiting for approval.", now.minus(30, ChronoUnit.MINUTES)));
        }
        Notification reported = new Notification(id(MANAGER), "CONTENT_REPORTED",
                "Priya Sharma reported post #4 for review.", now.minus(1, ChronoUnit.DAYS));
        reported.markRead(now.minus(20, ChronoUnit.HOURS));
        notifications.save(reported);

        notifications.save(new Notification(id(PRIYA), "NEW_COMMENT", "Ananya Iyer commented on your post.",
                now.minus(29, ChronoUnit.HOURS)));
        notifications.save(new Notification(id(PRIYA), "NEW_REACTION", "Meera Joshi reacted to your post.",
                now.minus(27, ChronoUnit.HOURS)));
        Notification read = new Notification(id(ANANYA), "NEW_COMMENT", "Vikram Singh commented on your post.",
                now.minus(8, ChronoUnit.HOURS));
        read.markRead(now.minus(7, ChronoUnit.HOURS));
        notifications.save(read);
        notifications.save(new Notification(id(NEHA), "NEW_COMMENT", "Priya Sharma commented on your post.",
                now.minus(3, ChronoUnit.HOURS)));
    }

    private Long adminId() {
        User a = admin();
        return a == null ? null : a.getId();
    }

    // ---------------------------------------------------------------- attendance

    private Instant at(LocalDate date, int hour, int minute) {
        return date.atTime(hour, minute).atZone(clock.zone()).toInstant();
    }

    /** Last five weeks of working days. Existing records are never changed. */
    private void addHistory() {
        LocalDate today = clock.today();
        Random rnd = new Random(42);
        for (Person p : HISTORY_STAFF) {
            Long uid = id(p);
            if (uid == null) {
                continue;
            }
            double officeBias = p == ARJUN ? 0.8 : p == VIKRAM ? 0.3 : 0.55;
            for (int back = 35; back >= 1; back--) {
                LocalDate d = today.minusDays(back);
                if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY
                        || attendance.findByUserIdAndWorkDate(uid, d).isPresent()) {
                    continue;
                }
                boolean office = rnd.nextDouble() < officeBias;
                AttendanceSession s = new AttendanceSession(uid, d, office ? WorkMode.OFFICE : WorkMode.WFH,
                        p != ARJUN, at(d, 8, 0));
                if (office && rnd.nextDouble() < 0.88) {
                    s.setCheckInAt(at(d, 8 + rnd.nextInt(2), rnd.nextInt(60)));
                    s.setCheckOutAt(at(d, 17 + rnd.nextInt(2), rnd.nextInt(60)));
                    s.setStatus(AttendanceStatus.COMPLETED);
                    s.setOnOfficeNetwork(rnd.nextDouble() < 0.85);
                    if (rnd.nextDouble() < 0.85) {
                        s.setZoneVerifiedAt(s.getCheckInAt());
                    }
                }
                attendance.save(s);
            }
        }
    }

    private record Scenario(Person who, WorkMode mode, AttendanceStatus status, Boolean network, boolean shared) {
    }

    /** One of each state for today, created only if the person has no record yet. */
    private void addToday(Instant now) {
        LocalDate today = clock.today();
        List<Scenario> scenarios = List.of(
                new Scenario(PRIYA, WorkMode.OFFICE, AttendanceStatus.CHECKED_IN, true, true),
                new Scenario(RAHUL, WorkMode.OFFICE, AttendanceStatus.CHECKED_IN, false, true),
                new Scenario(ANANYA, WorkMode.OFFICE, AttendanceStatus.COMPLETED, true, true),
                new Scenario(VIKRAM, WorkMode.WFH, AttendanceStatus.PLANNED, null, true),
                new Scenario(NEHA, WorkMode.OFFICE, AttendanceStatus.PLANNED, null, true),
                new Scenario(ARJUN, WorkMode.OFFICE, AttendanceStatus.CHECKED_IN, true, false),
                new Scenario(DIVYA, WorkMode.OFFICE, AttendanceStatus.COMPLETED, true, true),
                new Scenario(SANJAY, WorkMode.WFH, AttendanceStatus.PLANNED, null, true));
        int i = 0;
        for (Scenario sc : scenarios) {
            Long uid = id(sc.who());
            i++;
            if (uid == null || attendance.findByUserIdAndWorkDate(uid, today).isPresent()) {
                continue;
            }
            AttendanceSession s = new AttendanceSession(uid, today, sc.mode(), sc.shared(), now.minus(3, ChronoUnit.HOURS));
            if (sc.status() != AttendanceStatus.PLANNED) {
                Instant in = min(at(today, 9, 0).plus(i * 7L, ChronoUnit.MINUTES),
                        now.minus(30 + i * 5L, ChronoUnit.MINUTES));
                s.setCheckInAt(in);
                s.setOnOfficeNetwork(sc.network());
                if (sc.who() != RAHUL) {
                    s.setZoneVerifiedAt(in);
                }
                s.setStatus(AttendanceStatus.CHECKED_IN);
                if (sc.status() == AttendanceStatus.COMPLETED) {
                    Instant out = min(at(today, 17, 30), now.minus(5, ChronoUnit.MINUTES));
                    s.setCheckOutAt(out.isAfter(in) ? out : in.plusSeconds(60));
                    s.setStatus(AttendanceStatus.COMPLETED);
                }
            }
            attendance.save(s);
        }
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    // ---------------------------------------------------------------- credentials file

    private void writeCredentials(Map<String, String> created) {
        StringBuilder sb = new StringBuilder();
        sb.append("WORKSPACE CONNECT - DEMO ACCOUNTS\n");
        sb.append("=================================\n");
        sb.append("Open: http://localhost:5173\n");
        sb.append("Keep this file private. It is excluded from git. Change passwords before any real use.\n\n");

        sb.append("ADMINISTRATOR (can approve accounts, manage users, see reports)\n");
        AppProperties.Bootstrap b = props.bootstrap();
        if (b != null && b.adminEmail() != null && !b.adminEmail().isBlank()) {
            sb.append("  Email:    ").append(b.adminEmail()).append('\n');
            sb.append("  Password: ").append(b.adminPassword() == null ? "(set at first start)" : b.adminPassword())
                    .append("\n\n");
        } else {
            sb.append("  (not configured)\n\n");
        }

        sb.append("MANAGER (can see reports and who checked in, moderate posts)\n");
        line(sb, MANAGER, created, "");

        sb.append("EMPLOYEES (what today's data shows for each)\n");
        line(sb, PRIYA, created, "In the office, checked in from the office network");
        line(sb, RAHUL, created, "Checked in but did NOT scan the zone code (shows as 'not in zone' for the manager)");
        line(sb, ANANYA, created, "In the office, already checked out");
        line(sb, VIKRAM, created, "Working from home");
        line(sb, NEHA, created, "Plans to be in the office, not checked in yet");
        line(sb, ARJUN, created, "Checked in, but hides status from teammates (still counted in reports)");
        line(sb, DEMO, created, "Fresh account with no status today. Use this one to try the flow live");
        line(sb, DIVYA, created, "In the office, already checked out");
        line(sb, SANJAY, created, "Working from home, not checked in");

        sb.append("OTHER ACCOUNTS\n");
        line(sb, KIRAN, created, "Deactivated account. Login is refused");
        line(sb, SNEHA, created, "Pending sign-up request. Shows under Admin > Waiting for approval");
        line(sb, MOHAN, created, "Pending sign-up request. Shows under Admin > Waiting for approval");

        sb.append("SUGGESTED SHOWCASE FLOW\n");
        sb.append("  1. Sign in as the demo employee: choose In the office, then Check in, then Check out.\n");
        sb.append("  2. Open Team Feed: write a post, add a photo, react and comment.\n");
        sb.append("  3. Sign in as the manager: Reports > expand a day to see who checked in and network status.\n");
        sb.append("  4. Sign in as the admin: Admin > approve or decline Sneha Reddy and Mohan Das.\n");
        sb.append("  5. Register a new account from the sign-in page, then approve it as the admin.\n");
        try {
            Path path = Path.of(credentialsFile).toAbsolutePath().normalize();
            Files.writeString(path, sb.toString());
            log.info("Demo credentials written to {}", path);
        } catch (IOException e) {
            log.error("Could not write demo credentials file", e);
        }
    }

    private static void line(StringBuilder sb, Person p, Map<String, String> created, String note) {
        sb.append("  ").append(p.name()).append('\n');
        sb.append("    Email:    ").append(p.email()).append('\n');
        sb.append("    Password: ").append(created.get(p.email())).append('\n');
        if (!note.isEmpty()) {
            sb.append("    Shows:    ").append(note).append('\n');
        }
        sb.append('\n');
    }
}
