package com.workspaceconnect.social;

import com.workspaceconnect.common.response.PageResponse;
import com.workspaceconnect.security.CurrentUser;
import com.workspaceconnect.social.comment.Comment;
import com.workspaceconnect.social.post.Post;
import com.workspaceconnect.social.reaction.Reaction;
import com.workspaceconnect.social.reaction.ReactionType;
import com.workspaceconnect.user.User;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.core.io.FileSystemResource;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/posts")
public class SocialController {

    public record CommentResponse(Long id, Long authorId, String authorName, String content, Instant createdAt,
                                  boolean canDelete) {
    }

    public record PostResponse(Long id, Long authorId, String authorName, String content, boolean hasImage,
                               Instant createdAt, Map<ReactionType, Integer> reactionCounts, ReactionType myReaction,
                               List<CommentResponse> comments, boolean canDelete) {
    }

    public record CommentRequest(@NotBlank @Size(max = 1000) String content) {
    }

    public record ReactionRequest(@NotNull ReactionType type) {
    }

    private final SocialService service;
    private final ImageStorageService images;

    public SocialController(SocialService service, ImageStorageService images) {
        this.service = service;
        this.images = images;
    }

    @GetMapping
    public PageResponse<PostResponse> feed(@RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "10") int size,
                                           @RequestParam(required = false) Long userId) {
        SocialService.FeedPage fp = userId == null ? service.feed(page, size) : service.postsBy(userId, page, size);
        return PageResponse.of(fp.page(), fp.page().getContent().stream().map(p -> toResponse(p, fp)).toList());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> create(@RequestParam(required = false) @Size(max = 2000) String content,
                                    @RequestPart(required = false) MultipartFile image) {
        Post p = service.createPost(CurrentUser.id(), content, image);
        return Map.of("id", p.getId());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.deletePost(CurrentUser.id(), CurrentUser.role(), id);
    }

    @GetMapping("/{id}/image")
    public ResponseEntity<FileSystemResource> image(@PathVariable Long id) {
        Post p = service.getPost(id);
        ImageStorageService.StoredImage img = images.load(p.getImageKey());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(img.contentType()))
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .cacheControl(CacheControl.noCache().cachePrivate())
                .body(new FileSystemResource(img.path()));
    }

    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> comment(@PathVariable Long id, @Valid @RequestBody CommentRequest req) {
        return Map.of("id", service.addComment(CurrentUser.id(), id, req.content()).getId());
    }

    @DeleteMapping("/{id}/comments/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteComment(@PathVariable Long id, @PathVariable Long commentId) {
        service.deleteComment(CurrentUser.id(), CurrentUser.role(), id, commentId);
    }

    @PostMapping("/{id}/reactions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void react(@PathVariable Long id, @Valid @RequestBody ReactionRequest req) {
        service.react(CurrentUser.id(), id, req.type());
    }

    @DeleteMapping("/{id}/reactions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeReaction(@PathVariable Long id) {
        service.removeReaction(CurrentUser.id(), id);
    }

    @PostMapping("/{id}/report")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void report(@PathVariable Long id) {
        service.report(CurrentUser.id(), id);
    }

    private PostResponse toResponse(Post p, SocialService.FeedPage fp) {
        Long me = CurrentUser.id();
        boolean moderator = CurrentUser.role().isManagerOrAdmin();
        Map<ReactionType, Integer> counts = new EnumMap<>(ReactionType.class);
        ReactionType mine = null;
        for (Reaction r : fp.reactionsByPost().getOrDefault(p.getId(), List.of())) {
            counts.merge(r.getType(), 1, Integer::sum);
            if (r.getUserId().equals(me)) {
                mine = r.getType();
            }
        }
        List<CommentResponse> cs = fp.commentsByPost().getOrDefault(p.getId(), List.of()).stream()
                .map(c -> toResponse(c, fp, me, moderator)).toList();
        return new PostResponse(p.getId(), p.getUserId(), name(fp, p.getUserId()), p.getContent(),
                p.getImageKey() != null, p.getCreatedAt(), counts, mine, cs,
                p.getUserId().equals(me) || moderator);
    }

    private static CommentResponse toResponse(Comment c, SocialService.FeedPage fp, Long me, boolean moderator) {
        return new CommentResponse(c.getId(), c.getUserId(), name(fp, c.getUserId()), c.getContent(),
                c.getCreatedAt(), c.getUserId().equals(me) || moderator);
    }

    private static String name(SocialService.FeedPage fp, Long userId) {
        User u = fp.authors().get(userId);
        return u == null ? "Unknown" : u.getFullName();
    }
}
