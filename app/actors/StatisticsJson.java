package actors;

import actors.StatisticsMessages.StatisticsResult;
import com.fasterxml.jackson.databind.node.ObjectNode;
import models.PostStatistics;
import play.libs.Json;

/**
 * Converts a {@link StatisticsResult} into the JSON text pushed to the
 * browser over the WebSocket.
 *
 * <p>The WebSocket carries text ({@code ActorRef<String>} in
 * {@link UserActor}), so the result is returned as a JSON string:
 * {@code {"type":"statistics","hashtag":"java","total":10,"positive":5,
 * "negative":3,"neutral":2,"failed":1,"positivePercent":50,
 * "negativePercent":30,"neutralPercent":20}}. The {@code type} field lets
 * the browser tell statistics apart from other messages.</p>
 *
 * @author Om Patel
 */
public final class StatisticsJson {

    /** Value of the {@code type} field, used by the browser to route the message. */
    public static final String TYPE = "statistics";

    /**
     * Not instantiable; utility class.
     *
     * @author Om Patel
     */
    private StatisticsJson() {
    }

    /**
     * Builds the JSON text for one statistics result.
     *
     * @param result the result produced by {@link StatisticsActor}
     * @return the JSON text to send to the browser
     * @author Om Patel
     */
    public static String toJson(StatisticsResult result) {
        PostStatistics stats = result.statistics();
        ObjectNode node = Json.newObject();
        node.put("type", TYPE);
        node.put("hashtag", result.hashtag());
        node.put("total", stats.getTotal());
        node.put("positive", stats.getPositiveCount());
        node.put("negative", stats.getNegativeCount());
        node.put("neutral", stats.getNeutralCount());
        node.put("failed", stats.getFailedCount());
        node.put("positivePercent", stats.getPositivePercent());
        node.put("negativePercent", stats.getNegativePercent());
        node.put("neutralPercent", stats.getNeutralPercent());
        return Json.stringify(node);
    }
}