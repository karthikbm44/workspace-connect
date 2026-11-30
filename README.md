# WorkSpace Connect

Private team app for a small hybrid team: work mode and office presence (with an optional office-network check), a social feed, in-app notifications and a manager weekly report. Built from [`WorkSpace_Connect_Plan.md`](WorkSpace_Connect_Plan.md).

- `backend/` – Java 21, Spring Boot 4.1, Spring Security, Spring Data JPA, Flyway, OpenAPI (modular monolith)
- `frontend/` – React 19, Vite, Tailwind CSS

## Run locally

### Backend

```powershell
cd backend
$env:BOOTSTRAP_ADMIN_EMAIL = "you@company.com"
$env:BOOTSTRAP_ADMIN_PASSWORD = "<at least 12 characters>"
mvn spring-boot:run
```

- Listens on `127.0.0.1:8080` only.
- Defaults to an embedded H2 file database in `backend/data/` for local development.
- The bootstrap variables create the first `ADMIN` account only when there are no users. Create further accounts in the **Admin** screen.
- API docs: http://127.0.0.1:8080/swagger-ui.html

### Frontend

```powershell
cd frontend
npm install
npm run dev
```

Open http://localhost:5173. Vite proxies `/api` to the backend. The session and CSRF cookies are marked `Secure`, which browsers accept on `localhost`.

### Tests

```powershell
cd backend;  mvn verify
cd frontend; npm test
```

## Configuration

| Variable | Purpose |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL connection (e.g. `jdbc:postgresql://host:5432/workspace`). Required for any shared deployment. |
| `JWT_SECRET` | Base64 string of at least 32 random bytes (`openssl rand -base64 48`). If unset a random key is generated and sessions end on restart. |
| `OFFICE_NETWORK_CIDRS` | Comma-separated CIDR ranges of the office network as this server sees them (e.g. `203.0.113.0/24`). Empty = verification off. |
| `TRUST_FORWARDED_FOR` | `true` only when running behind a reverse proxy you control; then the last `X-Forwarded-For` entry is used as the client address. |
| `REGISTRATION_ALLOWED_DOMAINS` | Optional comma-separated email domains allowed to request an account. |
| `ZONE_NAME` | Name of the designated work area shown on the zone display and Zone page (default `BMW area`). |
| `ZONE_SECRET` | Optional base64 key (at least 32 bytes) that signs zone codes. Random per start if unset; set it if you run several backend instances. |
| `OFFICE_TIMEZONE` | IANA zone that defines attendance dates and report weeks (default `UTC`). |
| `IMAGE_DIR` | Where post images are stored (default `./data/images`). |
| `COOKIE_SECURE` | Session cookie `Secure` flag (default `true`). |
| `BOOTSTRAP_ADMIN_*` | First administrator account (see above). |

Do not commit `.env` files or secrets. Serve the app over HTTPS via an approved reverse proxy in any real environment, and set `springdoc.api-docs.enabled=false` and `springdoc.swagger-ui.enabled=false` in production.

## What is implemented (MVP scope)

| Plan item | Where |
|---|---|
| Login, profiles, roles `EMPLOYEE` / `MANAGER` / `ADMIN` | `auth`, `user`, `security` |
| Office/WFH selection, check-in/out, voluntarily shared team presence | `attendance` |
| Feed, optional images, comments, reactions, report post | `social` |
| In-app notifications | `notification` |
| Manager weekly report with per-day check-in list, office-network counts, CSV export, 4-week trend | `reporting` |
| Audit log for admin actions (account approvals and changes) | `audit` |
| Work-zone check-in with a rotating QR code, and a manager view of who is in the zone today | `zone` |
| Daily office-attendance streaks, monthly leaderboard, badges and a hall of fame of past champions | `streak` |

Deferred items from the plan (stories, SSO, push notifications, floor plan, AI summaries, GPS) are intentionally not built.

## Work-zone check-in (rotating QR)

Verifies that someone checked in from the designated work area without any daily set-up.

1. Leave a screen in the area open on `/zone/display` (signed in as a manager or admin). It shows a QR code that holds a signed token and changes every 30 seconds; each token is valid for 60 seconds, so a photo of it is useless later.
2. Employees scan it with their phone. After signing in they land on `/zone/check-in`, which checks them in and records that they were in the zone.
3. Managers open **Zone** to see who is in the zone, who checked in elsewhere, who has not arrived, who is working from home and who has no status.

Notes: the QR contains the address the display page was opened on, so open the display using an address phones can reach (not `localhost`). Use a dedicated manager account for the display screen. The zone state shows someone was in the area when they scanned, not that they stayed; use it for coordination, not as a performance score.

## Streaks

Streaks built for a hybrid team, on top of attendance. Nothing extra is stored: streaks are calculated from the existing attendance records, so there is no database migration.

- **What counts:** a streak is the number of consecutive working days (Monday to Friday) with an office check-in. Weekends are skipped and never break a streak. Only office check-ins count: a planned day and a working-from-home day do not.
- **Keeping it alive:** today stays "at risk" until the person checks in at the office. A working day without an office check-in resets the streak to zero.
- **Monthly leaderboard:** ranked by longest streak of days in the month, then by office days, then by total time spent in the office (used only to break ties; the hours are never shown or returned by the API). Only people identical on all three share a rank.
- **Fire:** a flame appears from a 1-day streak.
- **Hall of fame:** the top three of each of the last three months. A closed month shows an "Every day" tag for people who were in the office on every working day; the live leaderboard does not.
- **Badges:** 3, 7, 14 and 30 days in a row, Every day (a month with every working day in the office), Monthly champion.
- **Celebrate:** managers and admins can post last month's champions to the team feed and notify the winners (`POST /api/streaks/celebrate`, once per month).
- **Leave and holidays:** these are not recorded, so a day of leave or a public holiday breaks a streak.
- **Privacy:** the leaderboard only uses days a person chose to share with teammates (the "Show my status to teammates" box). Your own streak and badges always count every day. Streaks are for fun and recognition, not a performance measure.
- **API:** `GET /api/streaks/overview`. The Streaks menu link and the Home card only appear when the server supports it.

### Demo data for streaks

The demo seeder is separate and off by default. It needs both `DEMO_DATA=true` and `DEMO_STREAKS=true`. On start it rewrites the attendance of the demo staff (only `*@workspace.local` accounts) from the start of the month three months ago up to the last working day before today, with a run of office days ending yesterday and occasional misses further back, so the leaderboard, hall of fame and badges show a clear story. Today and all other accounts are never touched.

## Decisions made where the plan left choices open

These answer the plan's section 15 "decisions to confirm". Change them if your organisation decides otherwise.

- **One team**, no multi-tenancy.
- **Accounts**: employees request an account on the sign-up page and an administrator approves or declines it (or an admin creates accounts directly). No SSO yet. Passwords are BCrypt-hashed, minimum 12 characters; login is rate-limited per email after 5 failures (in-memory, resets on restart).
- **Session**: JWT in an `HttpOnly`, `SameSite=Strict`, `Secure` cookie, plus a CSRF token header on every write.
- **One attendance record per employee per day**, using the office timezone. Employees choose whether each day's status is shared with teammates.
- **Office presence check**: a web page cannot read the WiFi name, so at check-in the server compares the request's IP address with the configured office network ranges and stores only a yes/no result (never the IP). Employees see their own result; teammates never do; managers and admins see it in the weekly report. It shows the check-in came from the office network, not that someone is physically at their desk, and must not be used as a performance score. GPS and photo verification were considered and not built: they are more invasive, easy to fake, and the plan rules them out.
- **Images** are stored on local disk (not in the database), type-checked by file signature, limited to 5 MB, and only served to signed-in users. Replace `ImageStorageService` to use S3 or other approved storage.
- **Moderation**: managers/admins can delete any post or comment; any employee can report a post, which notifies managers.

## Before a pilot

Complete the governance items in section 12 of the plan: HR/IT/security approval, retention and deletion rules for attendance, posts and images, and a vulnerability scan of the dependencies. `npm audit` currently reports a `picomatch` ReDoS advisory in the Vite/Vitest build tooling. No patched release exists yet and it affects development tooling, not the shipped app. Re-check before each release.
