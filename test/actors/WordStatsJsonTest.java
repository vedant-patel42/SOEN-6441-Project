package actors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;
/**
 * @author Ajita Jane Antony Vincent
 */
public class WordStatsJsonTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void serializesWordStatsCorrectly() throws Exception {
        Map<String, Long> frequencies = new LinkedHashMap<>();
        frequencies.put("java", 5L);
        frequencies.put("programming", 3L);
        frequencies.put("backend", 2L);

        WordStatsMessages.WordStatsResult result =
                new WordStatsMessages.WordStatsResult("java", frequencies);

        String json = WordStatsJson.toJson(result);
        JsonNode node = mapper.readTree(json);

        assertEquals("wordStats", node.get("type").asText());
        assertEquals("java", node.get("hashtag").asText());

        JsonNode words = node.get("frequencies");

        assertNotNull(words);
        assertEquals(5L, words.get("java").asLong());
        assertEquals(3L, words.get("programming").asLong());
        assertEquals(2L, words.get("backend").asLong());
        assertEquals(3, words.size());
    }

    @Test
    public void serializesEmptyFrequencies() throws Exception {
        WordStatsMessages.WordStatsResult result =
                new WordStatsMessages.WordStatsResult(
                        "java",
                        Collections.emptyMap()
                );

        String json = WordStatsJson.toJson(result);
        JsonNode node = mapper.readTree(json);

        assertEquals("wordStats", node.get("type").asText());
        assertEquals("java", node.get("hashtag").asText());
        assertTrue(node.get("frequencies").isObject());
        assertEquals(0, node.get("frequencies").size());
    }

    @Test
    public void serializesSpecialCharactersInWords() throws Exception {
        Map<String, Long> frequencies = new LinkedHashMap<>();
        frequencies.put("hello-world", 2L);
        frequencies.put("c++", 1L);

        WordStatsMessages.WordStatsResult result =
                new WordStatsMessages.WordStatsResult("java", frequencies);

        String json = WordStatsJson.toJson(result);
        JsonNode node = mapper.readTree(json);

        assertEquals(2L,
                node.get("frequencies").get("hello-world").asLong());
        assertEquals(1L,
                node.get("frequencies").get("c++").asLong());
    }
}
