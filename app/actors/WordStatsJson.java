
package actors;

import com.fasterxml.jackson.databind.node.ObjectNode;
import play.libs.Json;

import java.util.Map;

/**
 * Serialises word statistics for the live WebSocket interface.
 *
 * @author Ajita Jane Antony Vincent
 */
public final class WordStatsJson {

    private WordStatsJson() {
    }

    /**
     * Converts word frequencies into a JSON WebSocket message.
     *
     * @param result calculated word statistics
     * @return JSON string
     */
    public static String toJson(
            WordStatsMessages.WordStatsResult result) {

        ObjectNode node = Json.newObject();

        node.put("type", "wordStats");
        node.put("hashtag", result.hashtag());

        ObjectNode words = node.putObject("frequencies");

        for (Map.Entry<String, Long> entry
                : result.frequencies().entrySet()) {

            words.put(entry.getKey(), entry.getValue());
        }

        return Json.stringify(node);
    }
}
