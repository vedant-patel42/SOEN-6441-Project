package services.analysis;

import models.AuthorStat;
import models.Post;

import javax.inject.Singleton;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Finds the authors who contributed the largest number of posts for a hashtag
 * (individual task 4.3 d, Author Analysis).
 *
 * <p>The analyzer is stateless and depends only on the application-level {@link Post}
 * model, never on Mastodon JSON. It therefore works unchanged whether posts come from
 * the REST API (Delivery 1) or the streaming API (Delivery 2), where an actor can wrap it.</p>
 *
 * <p>{@link Post} already replaces a missing account with {@code ""} and a missing
 * display name with the account, so this class only has to skip null posts and posts
 * whose account is empty.</p>
 *
 * <p>GenAI disclosure: drafted with Claude (Anthropic), prompt: "write the Author Analysis
 * analyzer for the MAWA Play project using Java Streams". Reviewed by the author.</p>
 *
 * @author Jeyasurya Chandrasekaran
 */
@Singleton
public class AuthorAnalyzer {

    /** Number of authors shown on the Top Authors page. */
    public static final int DEFAULT_LIMIT = 10;

    /** Most posts first; ties broken alphabetically by account so the order is deterministic. */
    private static final Comparator<AuthorStat> BY_COUNT_DESC_THEN_ACCT =
            Comparator.comparingLong(AuthorStat::getPostCount).reversed()
                    .thenComparing(AuthorStat::getAcct);

    /**
     * Ranks authors by how many of the given posts they wrote, using the Java Streams API:
     * {@code filter} drops null posts and posts without an account, {@code groupingBy}
     * groups posts by account, {@code map} turns each group into an {@link AuthorStat},
     * {@code sorted} orders them and {@code limit} keeps the top entries.
     *
     * @param posts posts to analyze; may be null or contain null entries
     * @param limit maximum number of authors to return
     * @return authors sorted by post count (descending), then account (ascending);
     *         an empty list if {@code posts} is null or {@code limit} is not positive
     * @author Jeyasurya Chandrasekaran
     */
    public List<AuthorStat> topAuthors(List<Post> posts, int limit) {
        if (posts == null || limit <= 0) {
            return Collections.emptyList();
        }

        Map<String, List<Post>> postsByAuthor = posts.stream()
                .filter(Objects::nonNull)
                .filter(post -> !post.getAuthorAcct().isEmpty())
                .collect(Collectors.groupingBy(Post::getAuthorAcct));

        return postsByAuthor.entrySet().stream()
                .map(entry -> toAuthorStat(entry.getKey(), entry.getValue()))
                .sorted(BY_COUNT_DESC_THEN_ACCT)
                .limit(limit)
                .collect(Collectors.toList());
    }

    /**
     * Ranks authors using {@link #DEFAULT_LIMIT}.
     *
     * @param posts posts to analyze; may be null or contain null entries
     * @return the top {@link #DEFAULT_LIMIT} authors, ordered as in {@link #topAuthors(List, int)}
     * @author Jeyasurya Chandrasekaran
     */
    public List<AuthorStat> topAuthors(List<Post> posts) {
        return topAuthors(posts, DEFAULT_LIMIT);
    }

    /**
     * Builds the statistic for one author, taking the display name from the author's
     * first post.
     *
     * @param acct        the author's account
     * @param authorPosts all posts by that author; never empty because
     *                    {@code groupingBy} only creates non-empty groups
     * @return the author's statistic
     * @author Jeyasurya Chandrasekaran
     */
    private AuthorStat toAuthorStat(String acct, List<Post> authorPosts) {
        return new AuthorStat(acct, authorPosts.get(0).getAuthorDisplayName(), authorPosts.size());
    }
}
