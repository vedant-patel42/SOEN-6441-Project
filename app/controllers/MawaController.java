package controllers;

import models.PageCursor;
import models.Pagination;
import models.Post;
import models.WordStats;
import models.SearchViewModel;
import models.WordStats;
import play.mvc.Controller;
import play.mvc.Result;
import services.MalformedPostException;
import services.MastodonAuthException;
import services.MastodonConfig;
import services.MastodonService;
import services.analysis.AuthorAnalyzer;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.ReadabilityScore;
import services.analysis.SentimentAnalyzer;
import services.analysis.StatisticsAnalyzer;

import javax.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The single controller for MAWA, as required by section 5.3.
 *
 * <p>The controller orchestrates and nothing more. It performs no HTTP, parses
 * no JSON, computes no scores, holds no cache of its own and decides no paging
 * arithmetic: it asks {@link MastodonService} for posts, hands them to the
 * analysis components and to {@link Pagination}, and chooses which template and
 * which HTTP status to respond with. Every one of those responsibilities lives
 * in a dedicated class.</p>
 *
 * <p>All five individual parts (section 4.3) are integrated here: post
 * readability, statistical analysis, sentiment analysis, author analysis and
 * word statistics.</p>
 *
 * <p>Every action is asynchronous and nothing here blocks on a future
 * (section 5.5). Mastodon failures are reported by the service completing its
 * stage exceptionally, and every action routes them through the shared
 * {@link #renderError(String, Throwable)} so that the three pages report
 * problems identically and no stack trace ever reaches the browser
 * (section 5.2).</p>
 *
 * <p>Posts are requested through {@link MastodonService} rather than from the
 * client directly, so every page - search results, pagination, author analysis,
 * word statistics and the readability details page - is served from the cache
 * when the hashtag has already been retrieved (section 5.3).</p>
 *
 * @author Vedant Patel
 * @author Om Patel
 * @author Vatsal Raviya
 * @author Ajita Jane Antony Vincent
 * @author Jeyasurya Chandrasekaran
 */
public class MawaController extends Controller {

    /** A valid Mastodon hashtag: letters, digits and underscores, without '#'. */
    private static final Pattern VALID_HASHTAG = Pattern.compile("[\\p{L}\\p{N}_]+");

    /** Used to report a missing access token, and for the page size. */
    private final MastodonConfig config;

    /** Retrieval and caching of posts. */
    private final MastodonService service;

    /** Post readability - individual part (Vedant Patel). */
    private final ReadabilityAnalyzer readabilityAnalyzer;

    /** Aggregate statistics - individual part (Om Patel). */
    private final StatisticsAnalyzer statisticsAnalyzer;

    /** Sentiment - individual part (Vatsal Raviya). */
    private final SentimentAnalyzer sentimentAnalyzer;

    /** Author ranking - individual part (Jeyasurya Chandrasekaran). */
    private final AuthorAnalyzer authorAnalyzer;

    /** Word frequencies - individual part (Ajita Jane Antony Vincent). */
    private final WordStats wordStats;

    /**
     * Creates the controller. Guice supplies every dependency.
     *
     * @param config              the Mastodon configuration
     * @param service             retrieval and caching of posts
     * @param readabilityAnalyzer computes Flesch readability scores
     * @param statisticsAnalyzer  computes the aggregate counts
     * @param sentimentAnalyzer   classifies post sentiment
     * @param authorAnalyzer      ranks authors by post count
     * @param wordStats           counts word frequencies
     */
    @Inject
    public MawaController(MastodonConfig config,
                          MastodonService service,
                          ReadabilityAnalyzer readabilityAnalyzer,
                          StatisticsAnalyzer statisticsAnalyzer,
                          SentimentAnalyzer sentimentAnalyzer,
                          AuthorAnalyzer authorAnalyzer,
                          WordStats wordStats) {
        this.config = config;
        this.service = service;
        this.readabilityAnalyzer = readabilityAnalyzer;
        this.statisticsAnalyzer = statisticsAnalyzer;
        this.sentimentAnalyzer = sentimentAnalyzer;
        this.authorAnalyzer = authorAnalyzer;
        this.wordStats = wordStats;
    }

    /**
     * Shows the empty search form.
     *
     * @return a stage completing with the landing page
     */
    public CompletionStage<Result> index() {
        return CompletableFuture.completedFuture(
                ok(views.html.index.render("", "")));
    }

    /**
     * Shows the first page of results for a hashtag.
     *
     * @param hashtag hashtag typed by the user, without '#'
     * @return the search page, or the form with a message
     * @author Om Patel
     */
    public CompletionStage<Result> search(String hashtag) {
        return search(hashtag, "", "", 1);
    }

    /**
     * Shows one page of results for a hashtag (section 5.1: pagination).
     *
     * <p>{@code maxId}, {@code minId} and {@code page} come from the
     * "Previous / Next" links; invalid values fall back to the first page
     * (see {@link PageCursor#of}).</p>
     *
     * @return the search page, 400 for a missing or invalid hashtag, or the form with a message
     * @param hashtag hashtag typed by the user, without '#'
     * @param maxId   Mastodon {@code max_id} for older posts, may be empty
     * @param minId   Mastodon {@code min_id} for newer posts, may be empty
     * @param page    page number shown to the user
     * @return the search page, the form with a message, or an error page
     * @author Om Patel
     * @author Vedant Patel
     */
    public CompletionStage<Result> search(String hashtag, String maxId, String minId, int page) {
        if (hashtag == null || hashtag.isBlank()) {
            return CompletableFuture.completedFuture(
                    badRequest(views.html.index.render("", "Please enter a hashtag.")));
        }

        if (!config.isConfigured()) {
            return CompletableFuture.completedFuture(
                    internalServerError(views.html.index.render(hashtag,
                            "No Mastodon access token is configured. "
                                    + "Set MASTODON_INSTANCE and MASTODON_ACCESS_TOKEN, "
                                    + "then restart sbt.")));
        }

        String tag = normalize(hashtag);

        if (!VALID_HASHTAG.matcher(tag).matches()) {
            return CompletableFuture.completedFuture(badRequest(views.html.index.render(tag,
                    "Please enter a valid hashtag: letters, digits or underscores, without #.")));
        }
        PageCursor cursor = PageCursor.of(maxId, minId, page);

        return service.search(tag, cursor)
                .handle((List<Post> posts, Throwable error) -> {
                    if (error != null) {
                        return renderError(tag, error);
                    }
                    return ok(views.html.search.render(
                            viewModel(tag, posts),
                            statisticsAnalyzer.analyze(posts),
                            posts.stream().map(sentimentAnalyzer::classify)
                                    .collect(Collectors.toList()),
                            sentimentAnalyzer.overallSentiment(posts),
                            Pagination.of(cursor, posts, config.getPageSize())));
                });
    }

    /**
     * Shows the authors who contributed the most posts for a hashtag
     * (individual part: author analysis).
     *
     * <p>The ranking itself is computed by {@link AuthorAnalyzer}; this action
     * only validates input, picks the view and sets the HTTP status. The posts
     * come from {@link MastodonService}, so a hashtag already searched is served
     * from the cache rather than fetched again (section 5.3).</p>
     *
     * <p>The ranking covers the page just returned rather than
     * {@link MastodonService#cachedPostsFor}, which would span every page
     * viewed. Both are defensible readings of the requirement; this one is what
     * the page has always shown, and it keeps the ranking independent of how
     * much of the timeline the user happens to have paged through.</p>
     *
     * @param hashtag hashtag without the '#'
     * @return 200 with the ranking, 400 for an invalid hashtag, 500 when no
     *         token is configured or authentication fails, 502 when Mastodon
     *         cannot be reached or answers unexpectedly
     * @author Jeyasurya Chandrasekaran
     */
    public CompletionStage<Result> authors(String hashtag) {
        String tag = normalize(hashtag);

        if (!VALID_HASHTAG.matcher(tag).matches()) {
            return CompletableFuture.completedFuture(badRequest(views.html.index.render(tag,
                    "Please enter a valid hashtag: letters, digits or underscores, without #.")));
        }

        if (!config.isConfigured()) {
            return CompletableFuture.completedFuture(internalServerError(
                    views.html.index.render(tag,
                            "No Mastodon access token is configured. "
                                    + "Set MASTODON_INSTANCE and MASTODON_ACCESS_TOKEN, "
                                    + "then restart sbt.")));
        }

        return service.search(tag, PageCursor.first())
                .handle((List<Post> posts, Throwable error) -> {
                    if (error != null) {
                        return renderError(tag, error);
                    }
                    return ok(views.html.authors.render(
                            tag, authorAnalyzer.topAuthors(posts)));
                });
    }

    /**
     * Displays word statistics for a previously searched hashtag (individual
     * part: word statistics).
     *
     * <p>Reads from {@link MastodonService#cachedPostsFor}, so the figures cover
     * every post retrieved for the hashtag so far - across all pages viewed -
     * and no API request is issued (section 5.3). A hashtag that has not been
     * searched yields 404 with an explanation rather than a silent empty
     * table.</p>
     *
     * @param hashtag hashtag searched by the user
     * @return the word statistics page, 400 for an invalid hashtag, or 404 when
     *         the hashtag has not been searched yet
     * @author Ajita Jane Antony Vincent
     */
    public CompletionStage<Result> wordStats(String hashtag) {
        String tag = normalize(hashtag);

        if (!VALID_HASHTAG.matcher(tag).matches()) {
            return CompletableFuture.completedFuture(
                    badRequest("Please enter a valid hashtag."));
        }

        List<Post> posts = service.cachedPostsFor(tag);

        if (posts.isEmpty()) {
            return CompletableFuture.completedFuture(
                    notFound("Please search for this hashtag first."));
        }

        Map<String, Long> stats = wordStats.calculateWordStats(posts);

        return CompletableFuture.completedFuture(
                ok(views.html.wordStats.render(tag, stats)));
    }

    /**
     * Shows one post on its own page, with its readability scores.
     *
     * <p>Individual part: post readability (Vedant Patel). Section 4.3 requires
     * the item details to be shown on a new page when a result item is
     * clicked.</p>
     *
     * <p>The post is read from the cache populated by the search that listed
     * it, so opening this page issues no further API request (section 5.3).
     * When no hashtag is supplied - as happens on a bookmarked or shared link -
     * {@link MastodonService#cachedPost} widens the search to every cached
     * hashtag. A post that is not cached yields 404 with a message rather than
     * a re-fetch.</p>
     *
     * @param id      Mastodon status id, from the path
     * @param hashtag hashtag the post was listed under; may be empty
     * @return a stage completing with the details page, or 404
     * @author Vedant Patel
     */
    public CompletionStage<Result> postDetails(String id, String hashtag) {
        String tag = normalize(hashtag);
        Optional<Post> post = service.cachedPost(tag, id);

        if (post.isEmpty()) {
            return CompletableFuture.completedFuture(
                    notFound(views.html.index.render(tag,
                            "That post is no longer available. Please run the search again.")));
        }

        ReadabilityScore score = readabilityAnalyzer.analyzePost(post.get());

        return CompletableFuture.completedFuture(
                ok(views.html.postDetails.render(post.get(), score, tag)));
    }

    /**
     * Renders a friendly error page with an appropriate HTTP status when the
     * Mastodon call fails (section 5.2), instead of a stack trace. The hashtag
     * is kept in the box so the user can retry.
     *
     * @param hashtag the hashtag to pre-fill
     * @param error   the failure reported by the asynchronous call
     * @return the form page carrying a message and a 4xx/5xx status
     * @author Vatsal Raviya
     */
    private Result renderError(String hashtag, Throwable error) {
        Throwable cause = unwrap(error);
        if (cause instanceof MastodonAuthException) {
            return internalServerError(views.html.index.render(hashtag,
                    "Authentication with Mastodon failed. Check the access token and try again."));
        }
        if (cause instanceof MalformedPostException) {
            return status(502, views.html.index.render(hashtag,
                    "Received an unexpected response from Mastodon. Please try again later."));
        }
        return status(502, views.html.index.render(hashtag,
                "Unable to retrieve posts from Mastodon. Please try again later."));
    }

    /**
     * Unwraps the {@link CompletionException} that an asynchronous stage wraps a
     * thrown exception in, so the real failure type can be matched.
     *
     * <p>Package-private and static rather than private, so that
     * {@code MawaControllerUnwrapTest} can exercise both of its branches
     * directly. The second branch - a throwable that is <em>not</em> a
     * {@code CompletionException} - cannot be reached through any action:
     * {@link MastodonService} builds its result with {@code thenApply}, and a
     * dependent stage always wraps the failure before {@code handle} sees it.
     * The branch is nonetheless worth keeping, because a future caller that
     * passes an unwrapped throwable would otherwise get a {@code null} from
     * {@code getCause()} and a confusing failure far from its origin.</p>
     *
     * @param error the throwable reported by the stage
     * @return the wrapped cause when {@code error} is a CompletionException,
     *         otherwise {@code error} itself
     * @author Vatsal Raviya
     */
    static Throwable unwrap(Throwable error) {
        if (error instanceof CompletionException) {
            return error.getCause();
        }
        return error;
    }

    /**
     * Trims a hashtag and lowercases it.
     *
     * <p>Mastodon hashtags are case-insensitive, so {@code #Java} and
     * {@code #java} are the same timeline. Normalising here means the search,
     * the author page, the word statistics page and the details page all
     * produce the same cache key, so a search for {@code Java} followed by a
     * visit to the word statistics page is a cache hit rather than a second
     * API call (section 5.3).</p>
     *
     * @param hashtag raw value from the query string, may be {@code null}
     * @return the normalised hashtag, never {@code null}
     * @author Vedant Patel
     */
    private String normalize(String hashtag) {
        if (hashtag == null) {
            return "";
        }
        return hashtag.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Assembles the readability part of the view model.
     *
     * <p>A {@link LinkedHashMap} keeps the per-post scores in the order
     * Mastodon returned them, which keeps the map readable when debugging. The
     * template looks scores up by status id, so the order does not affect what
     * is rendered.</p>
     *
     * @param hashtag the hashtag that was searched
     * @param posts   the posts retrieved for it
     * @return the assembled view model
     * @author Vedant Patel
     */
    private SearchViewModel viewModel(String hashtag, List<Post> posts) {
        Map<String, ReadabilityScore> perPost = new LinkedHashMap<>();
        for (Post post : posts) {
            perPost.put(post.getId(), readabilityAnalyzer.analyzePost(post));
        }

        return new SearchViewModel(
                hashtag,
                posts,
                readabilityAnalyzer.analyzeOverview(posts),
                perPost);
    }
}
