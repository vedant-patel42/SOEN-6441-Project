package models;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Application-level representation of a single Mastodon post (a "status").
 * @author Vedant Patel
 */

public class Post {
    private static final DateTimeFormatter DISPLAY_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private final String id;
    private final String authorAcct;
    private final String authorDisplayName;
    private final Instant createdAt;
    private final String language;
    private final String contentText;
    private final String url;
    private final String visibility;

    public Post(String id,
                String authorAcct,
                String authorDisplayName,
                Instant createdAt,
                String language,
                String contentText,
                String url,
                String visibility) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.authorAcct = orEmpty(authorAcct);
        this.authorDisplayName = (authorDisplayName == null || authorDisplayName.isBlank())
                ? this.authorAcct
                : authorDisplayName;
        this.createdAt = (createdAt == null) ? Instant.EPOCH : createdAt;
        this.language = (language == null || language.isBlank()) ? "unknown" : language;
        this.contentText = orEmpty(contentText);
        this.url = orEmpty(url);
        this.visibility = orEmpty(visibility);
    }

    private static String orEmpty(String value) {
        return (value == null) ? "" : value;
    }

    public String getId() {
        return id;
    }

    public String getAuthorAcct() {
        return authorAcct;
    }

    public String getAuthorDisplayName() {
        return authorDisplayName;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getLanguage() {
        return language;
    }

    public String getContentText() {
        return contentText;
    }

    public String getUrl() {
        return url;
    }

    public String getVisibility() {
        return visibility;
    }

    public String getCreatedAtDisplay() {
        if (createdAt.equals(Instant.EPOCH)) {
            return "unknown";
        }
        return DISPLAY_FORMAT.format(createdAt);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    /** @return a short diagnostic description, used in logs and test failures */
    @Override
    public String toString() {
        return "Post{id=" + id + ", author=" + authorAcct + ", language=" + language + "}";
    }
}
