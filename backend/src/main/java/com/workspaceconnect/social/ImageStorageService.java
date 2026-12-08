package com.workspaceconnect.social;

import com.workspaceconnect.common.exception.ApiException;
import com.workspaceconnect.config.AppProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Stores post images on local disk (outside the database). Swap this class for an S3 or other
 * organization-approved object store implementation without touching callers.
 * Content type is derived from the file's magic bytes, never from client-supplied metadata.
 */
@Service
public class ImageStorageService {

    private static final Logger log = LoggerFactory.getLogger(ImageStorageService.class);
    private static final Pattern KEY_PATTERN = Pattern.compile("[0-9a-f-]{36}\\.(png|jpg|gif|webp)");
    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "png", "image/png", "jpg", "image/jpeg", "gif", "image/gif", "webp", "image/webp");

    private final Path root;
    private final long maxBytes;

    public ImageStorageService(AppProperties props) {
        this.root = Path.of(props.storage().directory()).toAbsolutePath().normalize();
        this.maxBytes = props.storage().maxImageBytes();
    }

    /** Validates type and size, then stores the image. @return the generated object key */
    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("Image file is empty");
        }
        if (file.getSize() > maxBytes) {
            throw ApiException.badRequest("Image must be 5 MB or smaller");
        }
        try (InputStream in = file.getInputStream()) {
            byte[] bytes = in.readNBytes((int) maxBytes + 1);
            if (bytes.length > maxBytes) {
                throw ApiException.badRequest("Image must be 5 MB or smaller");
            }
            String ext = detectExtension(bytes);
            if (ext == null) {
                throw ApiException.badRequest("Only PNG, JPEG, GIF or WebP images are allowed");
            }
            Files.createDirectories(root);
            String key = UUID.randomUUID() + "." + ext;
            Files.write(root.resolve(key), bytes);
            return key;
        } catch (IOException e) {
            log.error("Failed to store image", e);
            throw new IllegalStateException("Image storage failed");
        }
    }

    public record StoredImage(Path path, String contentType) {
    }

    public StoredImage load(String key) {
        if (key == null || !KEY_PATTERN.matcher(key).matches()) {
            throw ApiException.notFound("Image not found");
        }
        Path p = root.resolve(key).normalize();
        if (!p.startsWith(root) || !Files.isRegularFile(p)) {
            throw ApiException.notFound("Image not found");
        }
        String ext = key.substring(key.lastIndexOf('.') + 1);
        return new StoredImage(p, CONTENT_TYPES.get(ext));
    }

    public void delete(String key) {
        if (key == null || !KEY_PATTERN.matcher(key).matches()) {
            return;
        }
        try {
            Files.deleteIfExists(root.resolve(key).normalize());
        } catch (IOException e) {
            log.warn("Could not delete image object", e);
        }
    }

    private static String detectExtension(byte[] b) {
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "png";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (b.length >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') {
            return "gif";
        }
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "webp";
        }
        return null;
    }
}
