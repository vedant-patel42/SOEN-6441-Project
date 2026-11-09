package services;

import com.fasterxml.jackson.databind.JsonNode;
import models.Post;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Translates Mastodon JSON into the application's own {@link Post} objects.
 *
 * <p>This class is the only place in MAWA that knows the shape of a Mastodon
 * status document. That is what keeps the REST API from becoming "an
 * inseparable part of the entire application" (section 8), and it is the answer
 * to section 9.4's question of how Mastodon is isolated from the rest of the
 * application.</p>
 *
 * <p>The Delivery 2 payoff is concrete: a status arriving as a streaming event
 * has the same JSON shape as one from the REST timeline, so the streaming
 * client will reuse {@link #toPost(JsonNode)} unchanged and nothing downstream
 * of it needs to know which source a post came from.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "Java mapper
 * from Mastodon status JSON to a domain Post object, tolerating missing
 * fields". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class PostMapper {

    /**
     * Maps a single Mastodon status document to a {@link Post}.
     *
     * <p>Missing optional fields are tolerated and replaced by the defaults
     * documented on {@link Post}. Only a missing {@code id} is fatal, because
     * without it the post can neither be identified, nor de-duplicated in the
     * cache, nor used as a pagination cursor.</p>
     *
     * @param status one element of the tag-timeline array
     * @return the mapped post
     * @throws MalformedPostException when {@code status} is not a JSON object or
     *                                has no usable {@code id}
     */
    public static Post toPost(JsonNode status) {
        if (status == null || !status.isObject()) {
            throw new MalformedPostException("status was not a JSON object");
        }

        String id = text(status, "id");
        if (id.isEmpty()) {
            throw new MalformedPostException("status had no id");
        }

        // The author lives in a nested "account" object, which is the only
        // place this mapper reaches more than one level into the document.
        JsonNode account = status.get("account");
        String acct = (account == null) ? "" : text(account, "acct");
        String displayName = (account == null) ? "" : text(account, "display_name");

        return new Post(
                id,
                acct,
                displayName,
                parseInstant(text(status, "created_at")),
                text(status, "language"),
                HtmlTextExtractor.toPlainText(text(status, "content")),
                text(status, "url"),
                text(status, "visibility"));
    }

    /**
     * Maps a whole tag-timeline response to a list of posts.
     *
     * <p>A status that cannot be mapped is skipped rather than failing the whole
     * page: a hashtag timeline is federated from servers we do not control, and
     * one malformed entry should not deny the user the other thirty-nine
     * posts. A payload that is not an array is still fatal, because that means
     * the response itself is wrong rather than one entry in it.</p>
     *
     * @param array the JSON array returned by the tag timeline endpoint
     * @return the posts that could be mapped, in the order Mastodon returned them
     * @throws MalformedPostException when the payload is not a JSON array
     */
    public static List<Post> toPosts(JsonNode array) {
        if (array == null || !array.isArray()) {
            throw new MalformedPostException("tag timeline response was not a JSON array");
        }

        List<Post> posts = new ArrayList<>();
        for (JsonNode status : array) {
            try {
                posts.add(toPost(status));
            } catch (MalformedPostException skipThisEntry) {
                // Deliberately ignored: see the method documentation above.
            }
        }
        return posts;
    }

    /**
     * Reads a string field, tolerating absent and explicitly null values.
     *
     * <p>Jackson distinguishes two kinds of absence, and both occur in real
     * Mastodon responses: an absent field makes {@code get} return Java
     * {@code null}, while a field present as JSON {@code null} returns a
     * {@code NullNode}. Calling {@code asText()} on a {@code NullNode} yields
     * the string {@code "null"}, which would then be displayed to the user, so
     * both cases must be checked.</p>
     *
     * @param node  the containing JSON object
     * @param field the field name to read
     * @return the field's text, or {@code ""} when absent or null
     */
    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return "";
        }
        return value.asText();
    }

    /**
     * Parses a Mastodon ISO-8601 timestamp.
     *
     * <p>Mastodon emits both {@code 2026-11-04T19:20:09.190Z} and
     * {@code 2026-11-04T18:15:39.000Z}; {@link Instant#parse} accepts both. An
     * unparseable value degrades to {@link Instant#EPOCH}, which
     * {@link Post#getCreatedAtDisplay()} renders as "unknown", rather than
     * failing the whole post.</p>
     *
     * @param raw the raw {@code created_at} value, possibly empty
     * @return the parsed instant, or {@link Instant#EPOCH} when unparseable
     */
    private static Instant parseInstant(String raw) {
        if (raw.isEmpty()) {
            return Instant.EPOCH;
        }
        try {
            return Instant.parse(raw);
        } catch (DateTimeParseException notAnIsoInstant) {
            return Instant.EPOCH;
        }
    }
}
