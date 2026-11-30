package com.workspaceconnect.config;

import com.workspaceconnect.user.Role;
import com.workspaceconnect.user.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Creates the first ADMIN account from configuration when no users exist yet. */
@Component
@Order(1)

public class BootstrapAdminRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdminRunner.class);

    private final AppProperties props;
    private final UserService users;

    public BootstrapAdminRunner(AppProperties props, UserService users) {
        this.props = props;
        this.users = users;
    }

    @Override
    public void run(ApplicationArguments args) {
        AppProperties.Bootstrap b = props.bootstrap();
        if (b == null || isBlank(b.adminEmail()) || isBlank(b.adminPassword())) {
            return;
        }
        if (users.count() > 0) {
            return;
        }
        users.create(b.adminName(), b.adminEmail(), b.adminPassword(), Role.ADMIN);
        log.info("Bootstrap administrator account created");
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
