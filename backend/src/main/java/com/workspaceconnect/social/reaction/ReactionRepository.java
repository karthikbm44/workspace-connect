package com.workspaceconnect.social.reaction;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReactionRepository extends JpaRepository<Reaction, Long> {

    Optional<Reaction> findByPostIdAndUserId(Long postId, Long userId);

    List<Reaction> findByPostIdIn(Collection<Long> postIds);

    @Query("select count(r) from Reaction r where r.createdAt >= :from and r.createdAt < :to")
    long countBetween(@Param("from") Instant from, @Param("to") Instant to);
}
