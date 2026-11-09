package models;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Application-level representation of a single Mastodon post (a "status").
 *
 * <p>This class is deliberately independent of <em>how</em> the post was
 * obtained. In Delivery 1 every {@code Post} is built from a REST response to
 * {@code GET /api/v1/timelines/tag/{hashtag}}; in Delivery 2 posts will also
 * arrive through the Mastodon streaming API. Because nothing here refers to
 * HTTP, JSON, Play or Pekko, neither the views nor the analysis components need
 * to change when that second source is added - which is what section 8 asks
 * for.</p>
 *
 * <p>Instances are immutable: every field is {@code final} and set once. That
 * matters in two places. The cache is a singleton shared across concurrent
 * requests, so a post handed out twice cannot be corrupted by either holder;
 * and in Delivery 2 posts are passed between Pekko actors on different
 * threads, where an immutable object needs no locking.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "immutable Java
 * domain class for a Mastodon status, independent of the REST API, with
 * null-normalising constructor". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class Post {

    /** Timestamp format used by {@link #getCreatedAtDisplay()}. */
    private static final DateTimeFormatter DISPLAY_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    /** Mastodon status id. Also the pagination cursor and the cache key. */
    private final String id;

    /**
     * Author's account handle, exactly as Mastodon reports it: a bare username
     * for an account local to the instance ({@code jakartaee}), and
     * {@code user@host} for a federated one ({@code habr@zhub.link}).
     */
    private final String authorAcct;

    /** Human-friendly author name; falls back to {@link #authorAcct}. */
    private final String authorDisplayName;

    /** Instant the post was published, or {@link Instant#EPOCH} if unknown. */
    private final Instant createdAt;

    /** ISO language code reported by Mastodon, or {@code "unknown"}. */
    private final String language;

    /** Post body as plain readable text, with all HTML markup removed. */
    private final String contentText;

    /** Canonical URL of the post on its originating instance. */
    private final String url;

    /** Mastodon visibility: {@code public}, {@code unlisted}, etc. */
    private final String visibility;

    /**
     * Creates an immutable post.
     *
     * <p>Every argument is normalised here so that no view and no analyser ever
     * has to defend itself against {@code null}: absent text becomes the empty
     * string, an absent timestamp becomes {@link Instant#EPOCH}, an absent
     * language becomes {@code "unknown"}, and an absent display name falls back
     * to the account handle rather than rendering blank. Doing this once, at
     * the boundary, is cheaper than null-checking at every use site.</p>
     *
     * <p>The id is the exception: it throws rather than defaulting, because a
     * post without one cannot be identified, cached, de-duplicated or used as a
     * pagination cursor, so there is no sensible default and constructing one
     * is a programming error.</p>
     *
     * @param id                Mastodon status id; must not be {@code null}
     * @param authorAcct        author account handle, may be {@code null}
     * @param authorDisplayName author display name, may be {@code null} or blank
     * @param createdAt         publication instant, may be {@code null}
     * @param language          ISO language code, may be {@code null} or blank
     * @param contentText       plain-text post body, may be {@code null}
     * @param url               canonical post URL, may be {@code null}
     * @param visibility        Mastodon visibility, may be {@code null}
     * @throws NullPointerException if {@code id} is {@code null}
     */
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

    /**
     * Replaces a {@code null} string with the empty string.
     *
     * @param value value to normalise, may be {@code null}
     * @return {@code value}, or {@code ""} when {@code value} is {@code null}
     */
    private static String orEmpty(String value) {
        return (value == null) ? "" : value;
    }

    /**
     * Returns the Mastodon status id.
     *
     * @return the status id, never {@code null}
     */
    public String getId() {
        return id;
    }

    /**
     * Returns the author's account handle.
     *
     * @return the handle, possibly empty
     */
    public String getAuthorAcct() {
        return authorAcct;
    }

    /**
     * Returns the author's display name.
     *
     * @return the display name, falling back to the account handle
     */
    public String getAuthorDisplayName() {
        return authorDisplayName;
    }

    /**
     * Returns the publication instant.
     *
     * @return the instant, or {@link Instant#EPOCH} when unknown
     */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /**
     * Returns the language Mastodon reported for this post.
     *
     * @return the ISO language code, or {@code "unknown"}
     */
    public String getLanguage() {
        return language;
    }

    /**
     * Returns the post body as plain readable text.
     *
     * <p>The HTML Mastodon sends is stripped during mapping, so a {@code Post}
     * never holds markup and no view can render it by accident.</p>
     *
     * @return the plain-text body, never {@code null}
     */
    public String getContentText() {
        return contentText;
    }

    /**
     * Returns the canonical URL of the post on its originating instance.
     *
     * @return the URL, possibly empty
     */
    public String getUrl() {
        return url;
    }

    /**
     * Returns the Mastodon visibility of the post.
     *
     * @return the visibility, possibly empty
     */
    public String getVisibility() {
        return visibility;
    }

    /**
     * Formats the publication instant for display.
     *
     * <p>{@link Instant#EPOCH} is the marker the constructor uses for an absent
     * or unparseable timestamp, so it is reported as {@code "unknown"} rather
     * than printing 1 January 1970, which would look like data.</p>
     *
     * @return the timestamp as {@code yyyy-MM-dd HH:mm UTC}, or {@code "unknown"}
     */
    public String getCreatedAtDisplay() {
        if (createdAt.equals(Instant.EPOCH)) {
            return "unknown";
        }
        return DISPLAY_FORMAT.format(createdAt);
    }

    /**
     * Compares posts by Mastodon status id.
     *
     * <p>The status id is the natural key assigned by Mastodon, so two
     * {@code Post} objects describing the same status are equal even when one
     * was built from a streaming event and the other from a REST response. That
     * is what will let Delivery 2 de-duplicate posts arriving from two
     * sources.</p>
     *
     * <p>This method must exist because {@link #hashCode()} is overridden:
     * without it, two posts with the same id would hash identically yet compare
     * unequal, and a {@code HashSet<Post>} would hold both.</p>
     *
     * @param other object to compare against
     * @return {@code true} when {@code other} is a {@code Post} with the same id
     */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Post)) {
            return false;
        }
        return id.equals(((Post) other).id);
    }

    /**
     * Returns a hash code consistent with {@link #equals(Object)}.
     *
     * @return the status id's hash code
     */
    @Override
    public int hashCode() {
        return id.hashCode();
    }

    /**
     * Returns a short diagnostic description, used in logs and test failures.
     *
     * @return the id, author handle and language
     */
    @Override
    public String toString() {
        return "Post{id=" + id + ", author=" + authorAcct + ", language=" + language + "}";
    }
}
