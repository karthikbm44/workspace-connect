package com.workspaceconnect.social;

import com.workspaceconnect.common.OfficeClock;
import com.workspaceconnect.common.exception.ApiException;
import com.workspaceconnect.notification.NotificationService;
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
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class SocialService {

    private final PostRepository posts;
    private final CommentRepository comments;
    private final ReactionRepository reactions;
    private final UserRepository users;
    private final NotificationService notifications;
    private final ImageStorageService images;
    private final OfficeClock clock;

    public SocialService(PostRepository posts, CommentRepository comments, ReactionRepository reactions,
                         UserRepository users, NotificationService notifications, ImageStorageService images,
                         OfficeClock clock) {
        this.posts = posts;
        this.comments = comments;
        this.reactions = reactions;
        this.users = users;
        this.notifications = notifications;
        this.images = images;
        this.clock = clock;
    }

    /** Everything the controller needs to render a page of posts. */
    public record FeedPage(Page<Post> page, Map<Long, User> authors, Map<Long, List<Comment>> commentsByPost,
                           Map<Long, List<Reaction>> reactionsByPost) {
    }

    @Transactional
    public Post createPost(Long userId, String content, MultipartFile image) {
        String text = content == null ? "" : content.trim();
        boolean hasImage = image != null && !image.isEmpty();
        if (text.isEmpty() && !hasImage) {
            throw ApiException.badRequest("A post needs text or an image");
        }
        if (text.length() > 2000) {
            throw ApiException.badRequest("Post text must be 2000 characters or fewer");
        }
        String key = hasImage ? images.store(image) : null;
        return posts.save(new Post(userId, text, key, clock.now()));
    }

    @Transactional(readOnly = true)
    public FeedPage feed(int page, int size) {
        return assemble(posts.findAllByOrderByCreatedAtDescIdDesc(pageRequest(page, size)));
    }

    @Transactional(readOnly = true)
    public FeedPage postsBy(Long userId, int page, int size) {
        return assemble(posts.findByUserIdOrderByCreatedAtDescIdDesc(userId, pageRequest(page, size)));
    }

    @Transactional(readOnly = true)
    public Post getPost(Long id) {
        return posts.findById(id).orElseThrow(() -> ApiException.notFound("Post not found"));
    }

    @Transactional
    public void deletePost(Long userId, Role role, Long postId) {
        Post p = getPost(postId);
        if (!p.getUserId().equals(userId) && !role.isManagerOrAdmin()) {
            throw ApiException.forbidden("You can only delete your own posts");
        }
        String key = p.getImageKey();
        posts.delete(p);
        posts.flush();
        images.delete(key);
    }

    @Transactional
    public Comment addComment(Long userId, Long postId, String content) {
        Post p = getPost(postId);
        String text = content == null ? "" : content.trim();
        if (text.isEmpty() || text.length() > 1000) {
            throw ApiException.badRequest("Comment must be between 1 and 1000 characters");
        }
        Comment c = comments.save(new Comment(postId, userId, text, clock.now()));
        if (!p.getUserId().equals(userId)) {
            String name = users.findById(userId).map(User::getFullName).orElse("Someone");
            notifications.notify(p.getUserId(), "NEW_COMMENT", name + " commented on your post.");
        }
        return c;
    }

    @Transactional
    public void deleteComment(Long userId, Role role, Long postId, Long commentId) {
        Comment c = comments.findById(commentId)
                .filter(x -> x.getPostId().equals(postId))
                .orElseThrow(() -> ApiException.notFound("Comment not found"));
        if (!c.getUserId().equals(userId) && !role.isManagerOrAdmin()) {
            throw ApiException.forbidden("You can only delete your own comments");
        }
        comments.delete(c);
    }

    /** One reaction per user per post: setting again changes the type. */
    @Transactional
    public void react(Long userId, Long postId, ReactionType type) {
        Post p = getPost(postId);
        Reaction existing = reactions.findByPostIdAndUserId(postId, userId).orElse(null);
        if (existing != null) {
            existing.setType(type);
            return;
        }
        reactions.save(new Reaction(postId, userId, type, clock.now()));
        if (!p.getUserId().equals(userId)) {
            String name = users.findById(userId).map(User::getFullName).orElse("Someone");
            notifications.notify(p.getUserId(), "NEW_REACTION", name + " reacted to your post.");
        }
    }

    @Transactional
    public void removeReaction(Long userId, Long postId) {
        getPost(postId);
        reactions.findByPostIdAndUserId(postId, userId).ifPresent(reactions::delete);
    }

    /** Lets any employee flag a post for managers; no content is copied into the notification. */
    @Transactional
    public void report(Long userId, Long postId) {
        Post p = getPost(postId);
        String name = users.findById(userId).map(User::getFullName).orElse("An employee");
        List<Long> moderators = users.findByRoleInAndActiveTrue(List.of(Role.MANAGER, Role.ADMIN)).stream()
                .map(User::getId).toList();
        notifications.notifyAll(moderators, "CONTENT_REPORTED",
                name + " reported post #" + p.getId() + " for review.");
    }

    private FeedPage assemble(Page<Post> page) {
        List<Long> postIds = page.getContent().stream().map(Post::getId).toList();
        List<Comment> cs = postIds.isEmpty() ? List.of() : comments.findByPostIdInOrderByCreatedAtAscIdAsc(postIds);
        List<Reaction> rs = postIds.isEmpty() ? List.of() : reactions.findByPostIdIn(postIds);
        Collection<Long> userIds = new java.util.HashSet<>();
        page.getContent().forEach(p -> userIds.add(p.getUserId()));
        cs.forEach(c -> userIds.add(c.getUserId()));
        Map<Long, User> authors = users.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return new FeedPage(page, authors,
                cs.stream().collect(Collectors.groupingBy(Comment::getPostId)),
                rs.stream().collect(Collectors.groupingBy(Reaction::getPostId)));
    }

    private static PageRequest pageRequest(int page, int size) {
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50));
    }
}
