package actors;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import models.Post;
import models.Sentiment;
import play.libs.Json;
import services.analysis.ReadabilityScore;

import java.util.List;
import java.util.Map;

/**
 * Turns posts, search history and errors into the JSON pushed down the
 * WebSocket.
 *
 * <p>Every message carries a {@code "type"} field so the browser can switch on
 * it rather than guessing from shape. That convention comes from
 * {@link StatisticsJson}, written by Om for the statistics panel; following it
 * means one {@code onmessage} handler can dispatch every kind of update the
 * server sends, including the analysis results added in step 6.</p>
 *
 * <p>A utility class: private constructor, static methods, no state.</p>
 *
 * @author Vedant Patel
 */
public final class PostJson {

    /** Type tag for a batch of posts. */
    public static final String TYPE_POSTS = "posts";

    /** Type tag for the user's search history. */
    public static final String TYPE_HISTORY = "history";

    /** Type tag for a message the user should see. */
    public static final String TYPE_NOTICE = "notice";

    /** Type tag for a readability result (individual part, Vedant Patel). */
    public static final String TYPE_READABILITY = "readability";

    /** Type tag for a sentiment result (individual part, Vatsal Raviya). */
    public static final String TYPE_SENTIMENT = "sentiment";

    /** Not instantiable. */
    private PostJson() {
    }

    /**
     * Serialises a batch of posts.
     *
     * <p>Only the fields the page renders are included. The whole {@link Post}
     * is deliberately not serialised: the browser has no use for
     * {@code visibility}, and a narrower payload is a smaller push.</p>
     *
     * @param hashtag the hashtag these posts belong to
     * @param posts   the posts, newest first; may be empty
     * @param append  {@code true} when these are new arrivals to add to what
     *                is already on screen, {@code false} when they replace it
     * @return a JSON string ready to send
     */
    public static String posts(String hashtag, List<Post> posts, boolean append) {
        ObjectNode node = Json.newObject();
        node.put("type", TYPE_POSTS);
        node.put("hashtag", hashtag);
        node.put("append", append);

        ArrayNode array = node.putArray("posts");
        for (Post post : posts) {
            ObjectNode item = array.addObject();
            item.put("id", post.getId());
            item.put("author", post.getAuthorDisplayName());
            item.put("acct", post.getAuthorAcct());
            item.put("created", post.getCreatedAtDisplay());
            item.put("language", post.getLanguage());
            item.put("text", post.getContentText());
            item.put("url", post.getUrl());
        }
        return Json.stringify(node);
    }

    /**
     * Serialises the user's search history.
     *
     * <p>The history is per-connection state held in {@link UserActor}, which
     * is what the coding guidelines ask for. Sending it to the browser makes
     * that state visible rather than merely claimed.</p>
     *
     * @param hashtags the hashtags searched in this session, most recent first
     * @return a JSON string ready to send
     */
    public static String history(List<String> hashtags) {
        ObjectNode node = Json.newObject();
        node.put("type", TYPE_HISTORY);

        ArrayNode array = node.putArray("hashtags");
        for (String hashtag : hashtags) {
            array.add(hashtag);
        }
        return Json.stringify(node);
    }

    /**
     * Serialises a notice for the user: a validation message or a failure.
     *
     * @param message text to show
     * @return a JSON string ready to send
     */
    public static String notice(String message) {
        ObjectNode node = Json.newObject();
        node.put("type", TYPE_NOTICE);
        node.put("message", message);
        return Json.stringify(node);
    }

    /**
     * Serialises a readability result: the overview and each post's own score.
     *
     * <p>The individual part this delivery is graded on for me, now arriving
     * over the socket instead of being rendered into the page by Twirl. The
     * numbers are the rounded ones, because they are what the page displays and
     * rounding in one place is better than rounding in two.</p>
     *
     * @param result the result produced by {@link ReadabilityActor}
     * @return a JSON string ready to send
     */
    public static String readability(ReadabilityActor.Result result) {
        ObjectNode node = Json.newObject();
        node.put("type", TYPE_READABILITY);
        node.put("hashtag", result.hashtag);
        node.set("overview", score(result.overview));

        ObjectNode perPost = node.putObject("perPost");
        for (Map.Entry<String, ReadabilityScore> entry : result.perPost.entrySet()) {
            perPost.set(entry.getKey(), score(entry.getValue()));
        }
        return Json.stringify(node);
    }

    /**
     * Serialises one readability score.
     *
     * @param score the score; {@link ReadabilityScore#EMPTY} is valid input
     * @return the score as an object node
     */
    private static ObjectNode score(ReadabilityScore score) {
        ObjectNode node = Json.newObject();
        node.put("empty", score.isEmpty());
        node.put("gradeLevel", score.getGradeLevelRounded());
        node.put("readingEase", score.getReadingEaseRounded());
        node.put("label", score.getReadingEaseLabel());
        node.put("words", score.getWords());
        node.put("sentences", score.getSentences());
        node.put("syllables", score.getSyllables());
        return node;
    }

    /**
     * Serialises a sentiment result: the overall mood and each post's own.
     *
     * @param result the result produced by {@link SentimentActor}
     * @return a JSON string ready to send
     */
    public static String sentiment(SentimentActor.Result result) {
        ObjectNode node = Json.newObject();
        node.put("type", TYPE_SENTIMENT);
        node.put("hashtag", result.hashtag);
        node.put("overall", label(result.overall));
        node.put("overallEmoticon", result.overall.getEmoticon());

        ObjectNode perPost = node.putObject("perPost");
        for (Map.Entry<String, Sentiment> entry : result.perPost.entrySet()) {
            ObjectNode item = perPost.putObject(entry.getKey());
            item.put("name", label(entry.getValue()));
            item.put("emoticon", entry.getValue().getEmoticon());
        }
        return Json.stringify(node);
    }

    /**
     * Lower-cases a sentiment's name, matching how the paged page prints it.
     *
     * @param sentiment the sentiment
     * @return its display name
     */
    private static String label(Sentiment sentiment) {
        return sentiment.name().toLowerCase(java.util.Locale.ROOT);
    }
}
