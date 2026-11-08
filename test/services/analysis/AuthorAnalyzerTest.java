package services.analysis;

import models.AuthorStat;
import models.Post;
import org.junit.Before;
import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;

/**
 * Partition tests for {@link AuthorAnalyzer}: one test per equivalence class of input,
 * each comparing the complete expected result.
 *
 * <p>Partitions: null list, non-positive limit (zero boundary and negative), empty list,
 * a single author, different counts, tied counts, more authors than the limit, limit equal
 * to the number of authors, null entries, posts without an account, display-name handling,
 * and the default limit.</p>
 *
 * <p>GenAI disclosure: drafted with Claude (Anthropic), reviewed by the author.</p>
 *
 * @author Jeyasurya Chandrasekaran
 */
public class AuthorAnalyzerTest {

    /** Analyzer under test, recreated before every test. */
    private AuthorAnalyzer analyzer;

    /**
     * Creates a fresh analyzer before each test.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Before
    public void setUp() {
        analyzer = new AuthorAnalyzer();
    }

    /**
     * Builds a test post. Only the author fields matter for this analyzer.
     *
     * @param acct author account (may be null)
     * @param name author display name (may be null or blank)
     * @return a post by that author
     * @author Jeyasurya Chandrasekaran
     */
    private static Post post(String acct, String name) {
        return new Post("1", acct, name, Instant.parse("2026-11-05T10:00:00Z"), "en",
                "text", "https://mastodon.social/@x/1", "public");
    }

    /**
     * Builds a test post whose display name equals its account.
     *
     * @param acct author account
     * @return a post by that author
     * @author Jeyasurya Chandrasekaran
     */
    private static Post post(String acct) {
        return post(acct, acct);
    }

    /**
     * A null list gives an empty result.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_nullPosts_returnsEmpty() {
        assertEquals(List.of(), analyzer.topAuthors(null, 10));
    }

    /**
     * Boundary: a limit of zero gives an empty result.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_zeroLimit_returnsEmpty() {
        assertEquals(List.of(), analyzer.topAuthors(List.of(post("alice")), 0));
    }

    /**
     * A negative limit gives an empty result.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_negativeLimit_returnsEmpty() {
        assertEquals(List.of(), analyzer.topAuthors(List.of(post("alice")), -1));
    }

    /**
     * An empty list gives an empty result.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_emptyList_returnsEmpty() {
        assertEquals(List.of(), analyzer.topAuthors(List.of(), 10));
    }

    /**
     * Boundary: a limit of one keeps only the top author.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_limitOne_returnsTopAuthorOnly() {
        List<Post> posts = List.of(post("bob"), post("alice"), post("alice"));
        assertEquals(List.of(new AuthorStat("alice", "alice", 2)),
                analyzer.topAuthors(posts, 1));
    }

    /**
     * A single author's posts are all counted.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_singleAuthor_countsAllPosts() {
        List<Post> posts = List.of(post("alice"), post("alice"), post("alice"));
        assertEquals(List.of(new AuthorStat("alice", "alice", 3)),
                analyzer.topAuthors(posts, 10));
    }

    /**
     * Authors with different counts are sorted by count, descending.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_differentCounts_sortedDescending() {
        List<Post> posts = List.of(post("alice"), post("bob"), post("carol"),
                post("alice"), post("carol"), post("alice"));
        assertEquals(List.of(new AuthorStat("alice", "alice", 3),
                        new AuthorStat("carol", "carol", 2),
                        new AuthorStat("bob", "bob", 1)),
                analyzer.topAuthors(posts, 10));
    }

    /**
     * Authors with equal counts are ordered alphabetically by account.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_tiedCounts_sortedAlphabetically() {
        List<Post> posts = List.of(post("bob"), post("alice"), post("bob"), post("alice"));
        assertEquals(List.of(new AuthorStat("alice", "alice", 2),
                        new AuthorStat("bob", "bob", 2)),
                analyzer.topAuthors(posts, 10));
    }

    /**
     * With more authors than the limit, only the top ones are returned.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_moreAuthorsThanLimit_truncated() {
        List<Post> posts = List.of(post("a"), post("a"), post("a"),
                post("b"), post("b"), post("c"), post("d"));
        assertEquals(List.of(new AuthorStat("a", "a", 3), new AuthorStat("b", "b", 2)),
                analyzer.topAuthors(posts, 2));
    }

    /**
     * Boundary: a limit equal to the number of authors returns all of them.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_limitEqualsAuthorCount_returnsAll() {
        List<Post> posts = List.of(post("a"), post("b"), post("b"));
        assertEquals(List.of(new AuthorStat("b", "b", 2), new AuthorStat("a", "a", 1)),
                analyzer.topAuthors(posts, 2));
    }

    /**
     * Null entries in the list are skipped.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_nullPostInList_skipped() {
        List<Post> posts = new ArrayList<>();
        posts.add(post("alice"));
        posts.add(null);
        assertEquals(List.of(new AuthorStat("alice", "alice", 1)),
                analyzer.topAuthors(posts, 10));
    }

    /**
     * Posts without an account (Post stores a missing account as "") are skipped.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_postWithoutAccount_skipped() {
        List<Post> posts = List.of(post("alice"), post(null, "Ghost"), post("", "Nobody"));
        assertEquals(List.of(new AuthorStat("alice", "alice", 1)),
                analyzer.topAuthors(posts, 10));
    }

    /**
     * Only posts without an account gives an empty result.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_onlyPostsWithoutAccount_returnsEmpty() {
        assertEquals(List.of(), analyzer.topAuthors(List.of(post(null, null)), 10));
    }

    /**
     * A present display name is kept.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_presentDisplayName_kept() {
        assertEquals(List.of(new AuthorStat("alice", "Alice W.", 1)),
                analyzer.topAuthors(List.of(post("alice", "Alice W.")), 10));
    }

    /**
     * A blank display name shows the account (Post's fallback reaches the ranking).
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_blankDisplayName_showsAccount() {
        assertEquals(List.of(new AuthorStat("alice", "alice", 1)),
                analyzer.topAuthors(List.of(post("alice", "  ")), 10));
    }

    /**
     * The one-argument overload applies the default limit of 10.
     *
     * @author Jeyasurya Chandrasekaran
     */
    @Test
    public void topAuthors_defaultLimit_returnsAtMostTen() {
        List<Post> posts = new ArrayList<>();
        for (char c = 'a'; c <= 'l'; c++) {          // 12 authors, one post each
            posts.add(post(String.valueOf(c)));
        }
        List<AuthorStat> expected = new ArrayList<>();
        for (char c = 'a'; c <= 'j'; c++) {          // first 10 alphabetically
            expected.add(new AuthorStat(String.valueOf(c), String.valueOf(c), 1));
        }
        assertEquals(expected, analyzer.topAuthors(posts));
    }
}
