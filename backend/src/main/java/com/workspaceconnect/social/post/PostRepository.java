package com.workspaceconnect.social.post;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;

public interface PostRepository extends JpaRepository<Post, Long> {

    Page<Post> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);

    Page<Post> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    boolean existsByContent(String content);

    @Query("select count(p) from Post p where p.createdAt >= :from and p.createdAt < :to")
    long countBetween(@Param("from") Instant from, @Param("to") Instant to);
}
