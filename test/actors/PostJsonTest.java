package actors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import models.Post;
import models.Sentiment;
import org.junit.Test;
import play.libs.Json;
import services.analysis.ReadabilityScore;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

/**
 * Tests for {@link PostJson}.
 *
 * <p>These exist because the browser's one {@code onmessage} handler switches
 * on the {@code "type"} field and reads fields by name. A rename here would
 * break the page silently &mdash; no exception, just an empty feed &mdash; so
 * the field names are pinned by assertion rather than by convention.</p>
 *
 * @author Vedant Patel
 */
public class PostJsonTest {

    /**
     * Builds a post with every field populated.
     *
     * @param id status id
     * @return the post
     */
    private static Post post(String id) {
        return new Post(id, "someone", "Someone", Instant.EPOCH, "en",
                "Hello world.", "https://example.com/" + id, "public");
    }

    /** A batch of posts carries the type, the hashtag and the append flag. */
    @Test
    public void postsCarriesTheEnvelopeFields() {
        JsonNode json = Json.parse(
                PostJson.posts("java", Collections.singletonList(post("1")), true));

        assertEquals(PostJson.TYPE_POSTS, json.get("type").asText());
        assertEquals("java", json.get("hashtag").asText());
        assertTrue(json.get("append").asBoolean());
        assertEquals(1, json.get("posts").size());
    }

    /** Each post carries exactly the seven fields the page renders. */
    @Test
    public void postsSerialisesTheFieldsThePageReads() {
        JsonNode item = Json.parse(
                        PostJson.posts("java", Collections.singletonList(post("42")), false))
                .get("posts").get(0);

        assertEquals("42", item.get("id").asText());
        assertEquals("Someone", item.get("author").asText());
        assertEquals("someone", item.get("acct").asText());
        assertEquals("en", item.get("language").asText());
        assertEquals("Hello world.", item.get("text").asText());
        assertEquals("https://example.com/42", item.get("url").asText());
        assertTrue(item.has("created"));
    }

    /** The append flag passes through as false, not merely as absent. */
    @Test
    public void postsRecordsAFalseAppendFlag() {
        JsonNode json = Json.parse(
                PostJson.posts("java", Collections.singletonList(post("1")), false));

        assertFalse(json.get("append").asBoolean());
    }

    /** Boundary: an empty batch is valid JSON with an empty array. */
    @Test
    public void postsHandlesAnEmptyBatch() {
        JsonNode json = Json.parse(PostJson.posts("java", Collections.emptyList(), true));

        assertEquals(0, json.get("posts").size());
    }

    /** Several posts keep the order they were given in. */
    @Test
    public void postsPreservesOrder() {
        JsonNode array = Json.parse(
                        PostJson.posts("java", Arrays.asList(post("3"), post("2"), post("1")), true))
                .get("posts");

        assertEquals("3", array.get(0).get("id").asText());
        assertEquals("1", array.get(2).get("id").asText());
    }

    /** The history message carries the hashtags in the order given. */
    @Test
    public void historyCarriesTheHashtagsInOrder() {
        JsonNode json = Json.parse(PostJson.history(Arrays.asList("scala", "java")));

        assertEquals(PostJson.TYPE_HISTORY, json.get("type").asText());
        assertEquals(2, json.get("hashtags").size());
        assertEquals("scala", json.get("hashtags").get(0).asText());
    }

    /** Boundary: an empty history is an empty array, not a missing field. */
    @Test
    public void historyHandlesAnEmptyList() {
        JsonNode json = Json.parse(PostJson.history(Collections.emptyList()));

        assertTrue(json.has("hashtags"));
        assertEquals(0, json.get("hashtags").size());
    }

    /** A notice carries its text unchanged. */
    @Test
    public void noticeCarriesItsMessage() {
        JsonNode json = Json.parse(PostJson.notice("Please enter a hashtag."));

        assertEquals(PostJson.TYPE_NOTICE, json.get("type").asText());
        assertEquals("Please enter a hashtag.", json.get("message").asText());
    }

    /** A readability overview carries every field the panel displays. */
    @Test
    public void readabilityCarriesTheOverview() {
        JsonNode json = Json.parse(PostJson.readability(new ReadabilityActor.Result(
                "java",
                new ReadabilityScore(9, 1, 12, 80.3, 2.6),
                Collections.emptyMap())));

        assertEquals(PostJson.TYPE_READABILITY, json.get("type").asText());
        assertEquals("java", json.get("hashtag").asText());

        JsonNode overview = json.get("overview");
        assertFalse(overview.get("empty").asBoolean());
        assertEquals(9, overview.get("words").asInt());
        assertEquals(1, overview.get("sentences").asInt());
        assertEquals(12, overview.get("syllables").asInt());
        assertTrue(overview.has("gradeLevel"));
        assertTrue(overview.has("readingEase"));
        assertTrue(overview.has("label"));
    }

    /** Each post's own score is keyed by its status id. */
    @Test
    public void readabilityCarriesPerPostScoresKeyedById() {
        JsonNode json = Json.parse(PostJson.readability(new ReadabilityActor.Result(
                "java",
                new ReadabilityScore(9, 1, 12, 80.3, 2.6),
                Collections.singletonMap("42", new ReadabilityScore(3, 1, 4, 90.0, 1.0)))));

        assertEquals(3, json.get("perPost").get("42").get("words").asInt());
    }

    /** Boundary: an empty score is marked empty rather than shown as zeroes. */
    @Test
    public void readabilityMarksAnEmptyScore() {
        JsonNode json = Json.parse(PostJson.readability(new ReadabilityActor.Result(
                "java", ReadabilityScore.EMPTY,
                Collections.singletonMap("1", ReadabilityScore.EMPTY))));

        assertTrue(json.get("overview").get("empty").asBoolean());
        assertTrue(json.get("perPost").get("1").get("empty").asBoolean());
    }

    /** A sentiment result carries the overall mood and its emoticon. */
    @Test
    public void sentimentCarriesTheOverallMood() {
        JsonNode json = Json.parse(PostJson.sentiment(new SentimentActor.Result(
                "java", Sentiment.HAPPY, Collections.emptyMap())));

        assertEquals(PostJson.TYPE_SENTIMENT, json.get("type").asText());
        assertEquals("happy", json.get("overall").asText());
        assertEquals(":-)", json.get("overallEmoticon").asText());
    }

    /** Each post's own sentiment is keyed by its status id. */
    @Test
    public void sentimentCarriesPerPostMoodsKeyedById() {
        JsonNode json = Json.parse(PostJson.sentiment(new SentimentActor.Result(
                "java", Sentiment.NEUTRAL,
                Collections.singletonMap("42", Sentiment.SAD))));

        assertEquals("sad", json.get("perPost").get("42").get("name").asText());
        assertEquals(":-(", json.get("perPost").get("42").get("emoticon").asText());
    }
}
