package com.workspaceconnect.user;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<User> findByActiveTrueOrderByFullNameAsc();

    List<User> findAllByOrderByFullNameAsc();

    long countByActiveTrue();

    long countByPendingTrue();

    List<User> findByRoleInAndActiveTrue(java.util.Collection<Role> roles);
}
