package services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import models.Post;
import org.junit.Test;

/**
 * Unit tests for {@link PostMapper}.
 *
 * <p>Designed by partitioning the shapes a Mastodon response can take: a
 * complete status, a status missing each optional field, a field present as
 * JSON {@code null} rather than absent, a status with no {@code id}, a payload
 * that is not an object, a payload that is not an array, and an array
 * containing one unmappable entry among good ones.</p>
 *
 * <p>The {@code null}-versus-absent distinction is tested separately because
 * Jackson represents them differently - {@code get} returns Java {@code null}
 * for an absent field and a {@code NullNode} for one present as JSON
 * {@code null} - and {@code NullNode.asText()} yields the string
 * {@code "null"}, which would otherwise be displayed to the user. Live
 * Mastodon responses contain both.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "JUnit tests
 * for a Jackson-based Mastodon status mapper, partitioned by absent, null and
 * malformed fields". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class PostMapperTest {

    /** Jackson parser used to build the test fixtures. */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * Parses a JSON fixture.
     *
     * @param json the JSON text
     * @return the parsed tree
     * @throws Exception when the fixture itself is not valid JSON
     */
    private static JsonNode json(String json) throws Exception {
        return MAPPER.readTree(json);
    }

    /** A complete status maps every field across to the domain object. */
    @Test
    public void mapsACompleteStatus() throws Exception {
        Post post = PostMapper.toPost(json("{"
                + "\"id\":\"117550212929159759\","
                + "\"created_at\":\"2026-11-03T02:45:03.342Z\","
                + "\"language\":\"en\","
                + "\"visibility\":\"public\","
                + "\"url\":\"https://mastodon.social/@nearskill/117550212929159759\","
                + "\"content\":\"<p>Java is fun</p>\","
                + "\"account\":{\"acct\":\"nearskill\",\"display_name\":\"Nearskill\"}"
                + "}"));

        assertEquals("117550212929159759", post.getId());
        assertEquals("nearskill", post.getAuthorAcct());
        assertEquals("Nearskill", post.getAuthorDisplayName());
        assertEquals(Instant.parse("2026-11-03T02:45:03.342Z"), post.getCreatedAt());
        assertEquals("en", post.getLanguage());
        assertEquals("public", post.getVisibility());
        assertEquals("https://mastodon.social/@nearskill/117550212929159759", post.getUrl());
        assertEquals("Java is fun.", post.getContentText());
    }

    /**
     * The content field is converted to plain text during mapping, so a
     * {@link Post} never holds raw HTML and no view can render markup by
     * accident.
     */
    @Test
    public void stripsHtmlFromTheContent() throws Exception {
        Post post = PostMapper.toPost(json("{\"id\":\"1\","
                + "\"content\":\"<p>Read <a href=\\\"x\\\"><span class=\\\"invisible\\\">https://"
                + "</span><span>example.com/a</span></a></p>\"}"));

        assertEquals("Read https://example.com/a.", post.getContentText());
    }

    /** Partition: a timestamp with whole seconds, which Mastodon also emits. */
    @Test
    public void parsesATimestampWithoutMilliseconds() throws Exception {
        Post post = PostMapper.toPost(json(
                "{\"id\":\"1\",\"created_at\":\"2026-11-03T02:45:03.000Z\"}"));

        assertEquals(Instant.parse("2026-11-03T02:45:03.000Z"), post.getCreatedAt());
    }

    /** Partition: an unparseable timestamp degrades rather than failing the post. */
    @Test
    public void unparseableTimestampBecomesEpoch() throws Exception {
        Post post = PostMapper.toPost(json("{\"id\":\"1\",\"created_at\":\"yesterday\"}"));

        assertEquals(Instant.EPOCH, post.getCreatedAt());
        assertEquals("unknown", post.getCreatedAtDisplay());
    }

    /** Partition: every optional field absent. The defaults on Post apply. */
    @Test
    public void toleratesEveryOptionalFieldBeingAbsent() throws Exception {
        Post post = PostMapper.toPost(json("{\"id\":\"1\"}"));

        assertEquals("1", post.getId());
        assertEquals("", post.getAuthorAcct());
        assertEquals("unknown", post.getLanguage());
        assertEquals("", post.getContentText());
        assertEquals("", post.getUrl());
        assertEquals("", post.getVisibility());
        assertEquals(Instant.EPOCH, post.getCreatedAt());
    }

    /**
     * Partition: a field present as JSON {@code null}.
     *
     * <p>Without the {@code isNull} check this would read as the literal string
     * {@code "null"} and be shown to the user as the post's language.</p>
     */
    @Test
    public void toleratesFieldsPresentAsJsonNull() throws Exception {
        Post post = PostMapper.toPost(json(
                "{\"id\":\"1\",\"language\":null,\"url\":null,\"content\":null}"));

        assertEquals("unknown", post.getLanguage());
        assertEquals("", post.getUrl());
        assertEquals("", post.getContentText());
    }

    /** Partition: the nested account object absent entirely. */
    @Test
    public void toleratesAMissingAccountObject() throws Exception {
        Post post = PostMapper.toPost(json("{\"id\":\"1\"}"));

        assertEquals("", post.getAuthorAcct());
        assertEquals("", post.getAuthorDisplayName());
    }

    /**
     * Partition: an account with an empty display name falls back to the
     * handle, which is what {@link Post} does rather than showing a blank.
     */
    @Test
    public void emptyDisplayNameFallsBackToTheHandle() throws Exception {
        Post post = PostMapper.toPost(json("{\"id\":\"1\","
                + "\"account\":{\"acct\":\"habr@zhub.link\",\"display_name\":\"\"}}"));

        assertEquals("habr@zhub.link", post.getAuthorDisplayName());
    }

    /** Partition: a status with no id is fatal; it cannot be identified or cached. */
    @Test
    public void statusWithoutAnIdIsRejected() throws Exception {
        JsonNode status = json("{\"language\":\"en\"}");

        MalformedPostException thrown =
                assertThrows(MalformedPostException.class, () -> PostMapper.toPost(status));
        assertEquals("status had no id", thrown.getMessage());
    }

    /** Partition: a null node. */
    @Test
    public void nullStatusIsRejected() {
        MalformedPostException thrown =
                assertThrows(MalformedPostException.class, () -> PostMapper.toPost(null));
        assertEquals("status was not a JSON object", thrown.getMessage());
    }

    /** Partition: a payload that is a value rather than an object. */
    @Test
    public void nonObjectStatusIsRejected() throws Exception {
        JsonNode status = json("\"just a string\"");

        assertThrows(MalformedPostException.class, () -> PostMapper.toPost(status));
    }

    /** An array of valid statuses maps in the order Mastodon returned them. */
    @Test
    public void mapsAnArrayInOrder() throws Exception {
        List<Post> posts = PostMapper.toPosts(json(
                "[{\"id\":\"20\"},{\"id\":\"10\"},{\"id\":\"5\"}]"));

        assertEquals(3, posts.size());
        assertEquals("20", posts.get(0).getId());
        assertEquals("10", posts.get(1).getId());
        assertEquals("5", posts.get(2).getId());
    }

    /** Partition: an empty array is a valid, empty result rather than a failure. */
    @Test
    public void mapsAnEmptyArray() throws Exception {
        assertTrue(PostMapper.toPosts(json("[]")).isEmpty());
    }

    /**
     * Partition: an array containing one unmappable entry.
     *
     * <p>A hashtag timeline is federated from servers we do not control, so one
     * malformed status must not deny the user the others.</p>
     */
    @Test
    public void skipsAnUnmappableEntryAndKeepsTheRest() throws Exception {
        List<Post> posts = PostMapper.toPosts(json(
                "[{\"id\":\"20\"},{\"language\":\"en\"},{\"id\":\"5\"}]"));

        assertEquals(2, posts.size());
        assertEquals("20", posts.get(0).getId());
        assertEquals("5", posts.get(1).getId());
    }

    /** Partition: a null payload. */
    @Test
    public void nullArrayIsRejected() {
        MalformedPostException thrown =
                assertThrows(MalformedPostException.class, () -> PostMapper.toPosts(null));
        assertEquals("tag timeline response was not a JSON array", thrown.getMessage());
    }

    /**
     * Partition: a payload that is an object rather than an array, which is
     * what Mastodon returns for an error response.
     */
    @Test
    public void nonArrayPayloadIsRejected() throws Exception {
        JsonNode payload = json("{\"error\":\"The access token is invalid\"}");

        assertThrows(MalformedPostException.class, () -> PostMapper.toPosts(payload));
    }
}
