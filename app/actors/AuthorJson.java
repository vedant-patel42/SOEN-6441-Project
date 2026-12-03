package actors;

import actors.AuthorMessages.AuthorsResult;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import models.AuthorStat;
import play.libs.Json;

/**
 * Converts an {@link AuthorsResult} into the JSON text pushed to the browser
 * over the WebSocket.
 *
 * <p>Example: {@code {"type":"authors","hashtag":"java","authors":[
 * {"acct":"alice","displayName":"Alice","postCount":2}]}}. The authors keep
 * the order of the result, so the browser can show them as they arrive. The
 * {@code type} field lets the browser tell this message apart from the
 * others on the same socket.</p>
 *
 * @author Jeyasurya Chandrasekaran
 */
public final class AuthorJson {

    /** Value of the {@code type} field, used by the browser to route the message. */
    public static final String TYPE = "authors";

    /**
     * Not instantiable; utility class.
     *
     * @author Jeyasurya Chandrasekaran
     */
    private AuthorJson() {
    }

    /**
     * Builds the JSON text for one author analysis result.
     *
     * @param result the result produced by {@link AuthorAnalysisActor}
     * @return the JSON text to send to the browser
     * @author Jeyasurya Chandrasekaran
     */
    public static String toJson(AuthorsResult result) {
        ObjectNode node = Json.newObject();
        node.put("type", TYPE);
        node.put("hashtag", result.hashtag());
        ArrayNode authors = node.putArray("authors");
        for (AuthorStat author : result.authors()) {
            authors.addObject()
                    .put("acct", author.getAcct())
                    .put("displayName", author.getDisplayName())
                    .put("postCount", author.getPostCount());
        }
        return Json.stringify(node);
    }
}
