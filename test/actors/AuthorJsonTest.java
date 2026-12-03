package actors;

import actors.AuthorMessages.AuthorsResult;
import com.fasterxml.jackson.databind.JsonNode;
import models.AuthorStat;
import org.junit.Test;
import play.libs.Json;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for {@link AuthorJson}.
 *
 * <p>The produced text is parsed back into JSON so each field can be checked by
 * value. Equivalence classes: several authors (order kept) and no authors.</p>
 *
 * @author Jeyasurya Chandrasekaran
 */
public class AuthorJsonTest {

    /**
     * Every author appears with its account, display name and count, in order.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void containsAllAuthorsInOrder() {
        JsonNode json = Json.parse(AuthorJson.toJson(new AuthorsResult("java", List.of(
                new AuthorStat("bob", "Bob B", 3),
                new AuthorStat("alice", "Alice A", 2)))));

        assertEquals("authors", json.get("type").asText());
        assertEquals("java", json.get("hashtag").asText());
        assertEquals(3, json.size());

        JsonNode authors = json.get("authors");
        assertEquals(2, authors.size());
        assertEquals("bob", authors.get(0).get("acct").asText());
        assertEquals("Bob B", authors.get(0).get("displayName").asText());
        assertEquals(3, authors.get(0).get("postCount").asLong());
        assertEquals("alice", authors.get(1).get("acct").asText());
        assertEquals("Alice A", authors.get(1).get("displayName").asText());
        assertEquals(2, authors.get(1).get("postCount").asLong());
    }

    /**
     * No authors gives an empty array rather than a missing field.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void noAuthorsGiveAnEmptyArray() {
        JsonNode json = Json.parse(AuthorJson.toJson(new AuthorsResult("java", List.of())));

        assertEquals("authors", json.get("type").asText());
        assertEquals(0, json.get("authors").size());
        assertTrue(json.get("authors").isArray());
    }
}
