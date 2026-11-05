/**
 * Translates Mastodon JSON into the application's own {@link Post} objects.
 */

package services;
import com.fasterxml.jackson.databind.JsonNode;
import models.Post;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

public class PostMapper {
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

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return "";
        }
        return value.asText();
    }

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
