# WorkSpace Connect --- Product & Development Plan

**Version:** 1.0\
**Date:** 18 November 2026\
**Status:** Initial proposal / MVP planning

## 1. Executive summary

WorkSpace Connect is a private, social-first workspace application for a
small hybrid team (fewer than 20 employees). It helps teammates share
their office presence, discover who is working from the office,
coordinate flexible seating, and participate in team activities.

The product should feel like a useful team space rather than a
surveillance or attendance-enforcement tool.

**Product promise:** Connect. Check in. Collaborate.

## 2. Problem statement

In a hybrid work environment:

-   Employees may not know which teammates plan to visit the office.
-   Flexible seating makes desk availability difficult to coordinate.
-   Informal interactions and team engagement can decline when people
    work remotely.
-   Managers may need to manually collect office participation and
    engagement information.

WorkSpace Connect brings team presence, desk coordination, social
updates, and simple reporting into one web application.

## 3. Goals and non-goals

### Goals

1.  Make it easy for employees to share their work mode (office or work
    from home).
2.  Let teammates see voluntarily shared office presence.
3.  Allow employees to reserve available desks.
4.  Encourage interaction through posts, pictures, comments, and
    reactions.
5.  Give managers an aggregated weekly view of participation and
    engagement.

### Non-goals for the MVP

-   Facial recognition or biometric attendance.
-   Continuous GPS or background location tracking.
-   Complex enterprise workforce management.
-   AI-based employee scoring or performance evaluation.
-   Microservices, Kafka, Kubernetes, or other infrastructure not
    justified by the initial scale.

## 4. Users and roles

### Employee

-   Sign in and manage a basic profile.
-   Select office or work-from-home status.
-   Check in and check out when working from the office.
-   View available desks and reserve one.
-   Create posts with captions and optional workspace pictures.
-   React to and comment on posts.
-   View teammates' shared presence and team activity.

### Manager / Administrator

-   Manage employee accounts and roles.
-   Configure desks and office areas.
-   View team presence and workspace utilization.
-   Review engagement summaries.
-   Generate or download weekly reports.

For the first release, one account may hold both Manager and
Administrator permissions.

## 5. Functional requirements

### 5.1 Authentication and profiles

-   Company-approved account registration or administrator-provisioned
    accounts.
-   Secure login and logout.
-   Roles: `EMPLOYEE`, `MANAGER`, `ADMIN`.
-   Employee profile with name, company email, optional profile image,
    and active status.
-   Passwords must be securely hashed.
-   Consider company SSO only after the organization confirms the
    approved identity provider.

### 5.2 Work mode and office presence

-   Employees can select `OFFICE` or `WFH` for a work date.
-   Office users can check in and check out.
-   Employees can update their status if plans change.
-   Team presence view shows only information employees have chosen to
    share.
-   Attendance records should represent work sessions, not a permanent
    employee score.
-   A reservation must not be treated as proof that a person physically
    occupied a desk.

### 5.3 Flexible desk management

-   Administrators can create, edit, deactivate, and group desks by area
    or floor.
-   Employees can view available desks for a date and time range.
-   Employees can reserve and cancel desks.
-   The system prevents overlapping active reservations for the same
    desk.
-   Reservation and actual check-in status are displayed separately.
-   Employees can release a desk when leaving.

### 5.4 Social activity feed

-   Employees can create a text post with an optional image.
-   Employees can view the team feed.
-   Employees can react to and comment on posts.
-   Feed results should be paginated.
-   Users should be able to delete their own posts and comments, subject
    to the organization's retention policy.
-   Image uploads should use approved storage and file validation.
-   Stories that disappear after 24 hours are a later enhancement, not
    an MVP dependency.

### 5.5 Notifications

MVP notifications may be in-app only:

-   New comment or reaction.
-   Desk reservation confirmation or cancellation.
-   Relevant team announcements.

Email, browser push, and real-time notifications can be added later.

### 5.6 Manager reporting

Weekly reporting should include:

-   Number of active team members.
-   Office and WFH selections by day.
-   Number of office check-in sessions.
-   Desk reservations and recorded check-ins.
-   Number of posts, comments, and reactions.
-   Participation trends over time.

Reports must distinguish selected work mode, check-in records, and
actual desk occupancy. Avoid presenting incomplete data as verified
physical attendance.

## 6. Product experience and primary screens

### Employee screens

1.  **Login:** company-approved authentication.
2.  **Home dashboard:** today's work mode, check-in action, teammates'
    shared presence, and upcoming reservations.
3.  **Team feed:** posts, pictures, comments, and reactions.
4.  **Workspace:** desk availability and reservations.
5.  **Profile:** basic details and post history.
6.  **Notifications:** activity and reservation updates.

### Manager screens

1.  **Manager dashboard:** weekly overview and daily team presence.
2.  **Workspace administration:** desk and area configuration.
3.  **Employee administration:** account and role management.
4.  **Reports:** date-range summaries and export.

### Suggested navigation

-   Home
-   Team Feed
-   Workspace
-   Reports (manager only)
-   Profile

## 7. Technical architecture

### Recommended approach

Use a **modular monolith** for the first release. It keeps deployment
and operations simple while preserving clear business boundaries.

### Technology stack

  -----------------------------------------------------------------------
  Layer                               Recommended technology
  ----------------------------------- -----------------------------------
  Frontend                            React.js + Vite

  UI styling                          Tailwind CSS or Material UI

  Backend                             Java 21 + Spring Boot

  API                                 REST + OpenAPI/Swagger

  Security                            Spring Security

  Authentication                      Secure session or JWT, chosen to
                                      fit deployment and SSO requirements

  Persistence                         Spring Data JPA + Hibernate

  Database                            PostgreSQL

  Schema migrations                   Flyway

  Image storage                       Amazon S3 or organization-approved
                                      object storage

  Testing                             JUnit 5, Mockito, frontend tests

  Packaging                           Docker

  CI/CD                               Organization-approved pipeline or
                                      GitHub Actions for a non-production
                                      prototype

  Hosting                             Approved internal platform or AWS
                                      ECS Fargate

  Observability                       Application logs and CloudWatch if
                                      hosted on AWS
  -----------------------------------------------------------------------

### Logical architecture

``` text
Employee / Manager Browser
          |
          | HTTPS
          v
React + Vite Web Application
          |
          | REST API
          v
Spring Boot Modular Monolith
  |       |       |       |
 Auth  Presence  Social  Workspace
  |       |       |       |
  +-------+-------+-------+
          |
          v
      PostgreSQL
          |
          +------ Approved object storage (post images)
          |
          +------ Scheduled weekly report generation
```

### Backend package structure

``` text
com.workspaceconnect
├── config
├── security
├── auth
├── user
├── attendance
├── workspace
├── social
│   ├── post
│   ├── comment
│   └── reaction
├── notification
├── reporting
└── common
    ├── exception
    └── response
```

## 8. Database design

Start with the following core entities.

### 8.1 `users`

  Column              Type           Notes
  ------------------- -------------- ------------------------------
  id                  BIGSERIAL      Primary key
  full_name           VARCHAR(100)   Required
  email               VARCHAR(150)   Required, unique
  password_hash       VARCHAR(255)   Omit if external SSO is used
  role                VARCHAR(20)    EMPLOYEE / MANAGER / ADMIN
  profile_image_key   VARCHAR(500)   Optional object-storage key
  active              BOOLEAN        Account status
  created_at          TIMESTAMP      Creation time
  updated_at          TIMESTAMP      Last update

### 8.2 `attendance_sessions`

  Column         Type          Notes
  -------------- ------------- ----------------------------------------------
  id             BIGSERIAL     Primary key
  user_id        BIGINT        FK to users
  work_date      DATE          Local office date
  work_mode      VARCHAR(20)   OFFICE / WFH
  check_in_at    TIMESTAMP     Nullable until checked in
  check_out_at   TIMESTAMP     Nullable until checked out
  status         VARCHAR(20)   PLANNED / CHECKED_IN / COMPLETED / CANCELLED
  created_at     TIMESTAMP     Creation time

Use a defined office timezone for date boundaries. Decide whether
multiple sessions per employee per day are allowed before enforcing a
uniqueness constraint.

### 8.3 `desks`

  Column       Type           Notes
  ------------ -------------- ------------------------------
  id           BIGSERIAL      Primary key
  desk_code    VARCHAR(30)    Unique
  area         VARCHAR(100)   Optional area or floor
  active       BOOLEAN        Whether desk can be reserved
  created_at   TIMESTAMP      Creation time

### 8.4 `desk_reservations`

  Column       Type          Notes
  ------------ ------------- ----------------------------------------------
  id           BIGSERIAL     Primary key
  user_id      BIGINT        FK to users
  desk_id      BIGINT        FK to desks
  start_at     TIMESTAMP     Reservation start
  end_at       TIMESTAMP     Reservation end
  status       VARCHAR(20)   RESERVED / CHECKED_IN / RELEASED / CANCELLED
  created_at   TIMESTAMP     Creation time

Prevent overlapping active reservations for the same desk in the
database or through a transaction-safe locking strategy.
Application-only validation is insufficient under concurrent requests.

### 8.5 `posts`

  Column       Type           Notes
  ------------ -------------- -----------------------------
  id           BIGSERIAL      Primary key
  user_id      BIGINT         FK to users
  content      TEXT           Caption or text
  image_key    VARCHAR(500)   Optional object-storage key
  visibility   VARCHAR(20)    Team visibility policy
  created_at   TIMESTAMP      Creation time
  updated_at   TIMESTAMP      Last update

### 8.6 `comments`

  Column       Type        Notes
  ------------ ----------- ---------------
  id           BIGSERIAL   Primary key
  post_id      BIGINT      FK to posts
  user_id      BIGINT      FK to users
  content      TEXT        Required
  created_at   TIMESTAMP   Creation time

### 8.7 `reactions`

  Column          Type          Notes
  --------------- ------------- ----------------------
  id              BIGSERIAL     Primary key
  post_id         BIGINT        FK to posts
  user_id         BIGINT        FK to users
  reaction_type   VARCHAR(30)   e.g. LIKE, CELEBRATE
  created_at      TIMESTAMP     Creation time

Consider a unique constraint on `(post_id, user_id)` if each employee
may have only one active reaction per post.

### 8.8 `notifications`

  Column              Type          Notes
  ------------------- ------------- -------------------
  id                  BIGSERIAL     Primary key
  user_id             BIGINT        FK to users
  message             TEXT          Notification text
  notification_type   VARCHAR(50)   Event type
  read_at             TIMESTAMP     Null until read
  created_at          TIMESTAMP     Creation time

### Relationships

-   One user has many attendance sessions.
-   One user has many desk reservations.
-   One desk has many reservations over time.
-   One user creates many posts.
-   One post has many comments and reactions.
-   One user receives many notifications.

### Database implementation notes

-   Use Flyway migrations.
-   Add indexes for feed ordering, user/date attendance queries,
    reservation lookups, and foreign keys.
-   Use database constraints for required values and valid status
    values.
-   Store image objects outside PostgreSQL; keep only object keys or
    references in the database.
-   Use transactions for check-in, check-out, and reservation workflows.
-   Define retention and deletion rules before production use.

## 9. REST API outline

  ----------------------------------------------------------------------------------
  Method                  Endpoint                           Purpose
  ----------------------- ---------------------------------- -----------------------
  POST                    `/api/auth/login`                  Authenticate

  GET                     `/api/users/me`                    Current user profile

  GET                     `/api/users`                       List active employees
                                                             (authorized)

  POST                    `/api/attendance`                  Create
                                                             work-mode/session
                                                             record

  POST                    `/api/attendance/{id}/check-in`    Check in

  POST                    `/api/attendance/{id}/check-out`   Check out

  GET                     `/api/attendance/team/today`       Shared team presence

  GET                     `/api/desks/available`             Find available desks

  POST                    `/api/reservations`                Reserve a desk

  DELETE                  `/api/reservations/{id}`           Cancel a reservation

  POST                    `/api/posts`                       Create a post

  GET                     `/api/posts`                       Paginated team feed

  DELETE                  `/api/posts/{id}`                  Delete own post or
                                                             authorized moderation

  POST                    `/api/posts/{id}/comments`         Add comment

  POST                    `/api/posts/{id}/reactions`        Add or update reaction

  GET                     `/api/notifications`               List notifications

  GET                     `/api/reports/weekly`              Weekly report (manager
                                                             only)
  ----------------------------------------------------------------------------------

All endpoints require authorization appropriate to the action. Validate
request payloads, enforce ownership rules, paginate feed results, and
return consistent error responses.

## 10. MVP scope and acceptance criteria

### Included in MVP

1.  Login and employee profiles.
2.  Office/WFH status and office check-in/check-out.
3.  Team presence view.
4.  Desk list, availability, reservation, and cancellation.
5.  Social feed with text, optional images, comments, and reactions.
6.  Manager dashboard and basic weekly report.
7.  Basic in-app notifications.
8.  Audit logging for important administrative actions.

### Acceptance criteria

The MVP is ready for a pilot when:

-   Employees can authenticate securely.
-   Employees can select a work mode and record office sessions.
-   Employees can see teammates' shared presence.
-   Two users cannot reserve the same desk for overlapping periods.
-   Reservation status and actual check-in status are distinguishable.
-   Employees can create posts and interact with them.
-   Users can only edit or delete content they own, except authorized
    moderators.
-   Managers can view aggregated team reporting.
-   The application works on common desktop and mobile browser sizes.
-   Basic authorization, validation, error handling, and tests are in
    place.

### Explicitly deferred

-   24-hour stories.
-   AI assistant and natural-language reporting.
-   Gamified streaks and leaderboards.
-   Advanced floor-plan visualization.
-   GPS/geofencing and QR-based verification.
-   Push notifications and real-time WebSockets.
-   Microsoft SSO, unless required for the pilot.

## 11. Delivery roadmap

A four-week MVP is an initial target for focused development. Actual
delivery depends on available time, company approvals, and
infrastructure access.

  -----------------------------------------------------------------------
  Sprint                  Focus                   Deliverables
  ----------------------- ----------------------- -----------------------
  1                       Foundation              Repository, React app,
                                                  Spring Boot app,
                                                  database,
                                                  authentication,
                                                  profiles

  2                       Presence and seating    Work mode,
                                                  check-in/out, team
                                                  presence, desk
                                                  reservations

  3                       Social engagement       Feed, image upload,
                                                  comments, reactions

  4                       Reporting and pilot     Manager dashboard,
                                                  weekly report, tests,
                                                  deployment, pilot
                                                  feedback
  -----------------------------------------------------------------------

### Development order

1.  Confirm business rules and privacy requirements.
2.  Create wireframes and navigation.
3.  Finalize ER diagram and database migrations.
4.  Implement backend APIs and tests.
5.  Implement React screens and API integration.
6.  Add image storage and access controls.
7.  Build reporting.
8.  Deploy to an approved test environment.
9.  Run a small pilot and collect feedback.

## 12. Privacy, security, and governance

This application handles employee-generated content and work-presence
information. Before a pilot:

-   Obtain manager and relevant HR/IT/security approval.
-   Explain what information is collected, who can see it, and why.
-   Collect only information needed for the stated product purpose.
-   Make picture sharing optional.
-   Do not require facial photographs or continuous location tracking.
-   Do not infer physical presence from a desk reservation.
-   Restrict report access to authorized managers.
-   Use HTTPS and secure object-storage permissions.
-   Validate image type and size; consider malware scanning where
    required.
-   Establish retention and deletion rules for attendance records,
    posts, and images.
-   Provide a way to report inappropriate content.
-   Do not use engagement or attendance metrics as automatic employee
    performance scores.

Use company-approved identity, cloud, storage, and CI/CD services. Do
not upload company or employee data to personal cloud accounts or public
repositories.

## 13. Future enhancements

### Engagement

-   24-hour stories.
-   Team challenges and collaborative activities.
-   Birthday and work-anniversary reminders.
-   Recognition and appreciation features.
-   Office event calendar.

### Workspace

-   Visual floor plan.
-   QR-based desk check-in, if approved.
-   Desk utilization trends.
-   Team collaboration-day suggestions.

### Intelligence

-   AI-generated weekly engagement summaries.
-   Natural-language queries over authorized reports.
-   Suggested collaboration days based on voluntarily shared schedules.

AI should summarize authorized, aggregated information and should not
make employee performance or compliance decisions.

## 14. Success metrics

Evaluate whether the product is useful, not whether employees maximize
office attendance.

Suggested pilot metrics:

-   Percentage of employees who activate their account.
-   Weekly active users.
-   Percentage of office visits voluntarily recorded.
-   Number of posts and meaningful interactions.
-   Desk reservation conflicts.
-   Manager time spent preparing weekly summaries.
-   Employee feedback and perceived usefulness.

Establish a baseline during the pilot before setting numerical targets.

## 15. Decisions to confirm before implementation

1.  Is the application for one team only, or should it support multiple
    teams later?
2.  Is there an existing employee directory or company SSO provider?
3.  Which hosting and storage platforms are approved by company IT?
4.  Are pictures and work-presence records permitted under company
    policy?
5.  What are the office timezone, working days, and desk reservation
    rules?
6.  Who can view team presence and historical reports?
7.  What retention period applies to attendance records and uploaded
    images?

## 16. Recommended first implementation milestone

Start with a clickable UI prototype containing:

-   Employee home dashboard.
-   Office/WFH check-in flow.
-   Team presence cards.
-   Desk availability and reservation screen.
-   Social activity feed.
-   Manager weekly dashboard.

Review the prototype with the manager and a few teammates. After
validating the workflow, implement the database and APIs.

**Recommended principle:** Build a small, useful, privacy-conscious team
engagement product first. Add automation and AI only after the team has
adopted the core experience.
