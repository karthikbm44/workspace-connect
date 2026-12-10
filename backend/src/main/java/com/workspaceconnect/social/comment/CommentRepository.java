package com.workspaceconnect.social.comment;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CommentRepository extends JpaRepository<Comment, Long> {

    List<Comment> findByPostIdInOrderByCreatedAtAscIdAsc(Collection<Long> postIds);

    @Query("select count(c) from Comment c where c.createdAt >= :from and c.createdAt < :to")
    long countBetween(@Param("from") Instant from, @Param("to") Instant to);
}
