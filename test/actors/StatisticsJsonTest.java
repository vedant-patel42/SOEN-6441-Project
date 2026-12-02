package actors;

import actors.StatisticsMessages.StatisticsResult;
import com.fasterxml.jackson.databind.JsonNode;
import models.PostStatistics;
import org.junit.Test;
import play.libs.Json;

import static org.junit.Assert.assertEquals;

/**
 * Unit tests for {@link StatisticsJson}.
 *
 * <p>The produced text is parsed back into JSON so each field can be
 * checked by value rather than by comparing raw strings.</p>
 *
 * @author Om Patel
 */
public class StatisticsJsonTest {

    /**
     * Every count and percentage appears in the JSON with the right value.
     *
     * @author Om Patel
     */
    @Test
    public void containsAllFields() {
        String text = StatisticsJson.toJson(
                new StatisticsResult("java", new PostStatistics(10, 5, 3, 2, 1)));
        JsonNode json = Json.parse(text);

        assertEquals("statistics", json.get("type").asText());
        assertEquals("java", json.get("hashtag").asText());
        assertEquals(10, json.get("total").asLong());
        assertEquals(5, json.get("positive").asLong());
        assertEquals(3, json.get("negative").asLong());
        assertEquals(2, json.get("neutral").asLong());
        assertEquals(1, json.get("failed").asLong());
        assertEquals(50, json.get("positivePercent").asLong());
        assertEquals(30, json.get("negativePercent").asLong());
        assertEquals(20, json.get("neutralPercent").asLong());
        assertEquals(10, json.size());
    }

    /**
     * Empty statistics give zero everywhere instead of failing.
     *
     * @author Om Patel
     */
    @Test
    public void emptyStatisticsGiveZeros() {
        JsonNode json = Json.parse(StatisticsJson.toJson(
                new StatisticsResult("java", PostStatistics.empty())));

        assertEquals(0, json.get("total").asLong());
        assertEquals(0, json.get("positive").asLong());
        assertEquals(0, json.get("positivePercent").asLong());
    }
}