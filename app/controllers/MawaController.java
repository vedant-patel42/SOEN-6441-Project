package controllers;

import models.PageCursor;
import models.Pagination;
import models.Post;
import models.WordStats;
import models.SearchViewModel;
import models.Sentiment;
import play.mvc.Controller;
import play.mvc.Result;
import services.MastodonClient;
import services.MastodonConfig;
import services.MastodonAuthException;
import services.MalformedPostException;
import services.analysis.AuthorAnalyzer;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.ReadabilityScore;
import services.analysis.StatisticsAnalyzer;
import services.analysis.SentimentAnalyzer;

import javax.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The single controller for MAWA, as required by section 5.3 of the project.
 *
 * <p>At this step the controller only serves the search form and echoes back
 * what was typed. No Mastodon call happens yet: that arrives in the next step,
 * at which point these actions become asynchronous and return
 * {@code CompletionStage<Result>} as section 5.5 requires. Returning a plain
 * {@link Result} is correct for now, because nothing here waits on anything.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "minimal Play 3
 * Java controller serving a hashtag search form that echoes the submitted
 * value". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class MawaController extends Controller {
    private final MastodonConfig config;
    private final MastodonClient client;
    private final ReadabilityAnalyzer readabilityAnalyzer;
    private final StatisticsAnalyzer statisticsAnalyzer;
    private final SentimentAnalyzer sentimentAnalyzer;
    private final WordStats wordStats;

    private final ConcurrentMap<String, List<Post>> postCache =
            new ConcurrentHashMap<>();
    
    /** Ranks authors by number of posts (individual task 4.3 d, Jeyasurya Chandrasekaran). */
    private final AuthorAnalyzer authorAnalyzer;

    /** A valid Mastodon hashtag: letters, digits and underscores, without '#'. */
    private static final Pattern VALID_HASHTAG = Pattern.compile("[\\p{L}\\p{N}_]+");

    @Inject
    public MawaController(MastodonConfig config, MastodonClient client, ReadabilityAnalyzer readabilityAnalyzer,
                          StatisticsAnalyzer statisticsAnalyzer, SentimentAnalyzer sentimentAnalyzer,
                          AuthorAnalyzer authorAnalyzer,WordStats wordStats){
        this.client = client;
        this.config = config;
        this.readabilityAnalyzer = readabilityAnalyzer;
        this.statisticsAnalyzer = statisticsAnalyzer;
        this.sentimentAnalyzer = sentimentAnalyzer;
        this.authorAnalyzer = authorAnalyzer;
        this.wordStats = wordStats;
    }

    public CompletionStage<Result> index() {
        return CompletableFuture.completedFuture(
                ok(views.html.index.render("","")));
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
     * @param hashtag hashtag typed by the user, without '#'
     * @param maxId   Mastodon {@code max_id} for older posts, may be empty
     * @param minId   Mastodon {@code min_id} for newer posts, may be empty
     * @param page    page number shown to the user
     * @return the search page, or the form with a message
     * @author Om Patel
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

        String tag = hashtag.trim();
        PageCursor cursor = PageCursor.of(maxId, minId, page);

        return client.fetchHashtagTimeline(tag, cursor)
                .handle((List<Post> posts, Throwable error) -> {
                    if (error != null) {
                        return renderError(tag, error);
                    }
                    postCache.put(tag.toLowerCase(Locale.ROOT), posts);
                    return ok(views.html.search.render(
                            viewModel(tag, posts),
                            statisticsAnalyzer.analyze(posts),
                            posts.stream().map(sentimentAnalyzer::classify).collect(Collectors.toList()),
                            sentimentAnalyzer.overallSentiment(posts),
                            Pagination.of(cursor, posts, config.getPageSize())));
                });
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
     * @param error the throwable reported by the stage
     * @return the wrapped cause when {@code error} is a CompletionException,
     *         otherwise {@code error} itself
     * @author Vatsal Raviya
     */
    private Throwable unwrap(Throwable error) {
        if (error instanceof CompletionException) {
            return error.getCause();
        }
        return error;
    }

    /**
     * Shows the authors who contributed the most posts for a hashtag
     * (individual task 4.3 d, Author Analysis). The ranking itself is computed by
     * {@link AuthorAnalyzer}; this action only validates input, picks the view and
     * sets the HTTP status. Mastodon failures go through the shared
     * {@link #renderError(String, Throwable)}, so both pages report errors the same way.
     * It is non-blocking: the result is a chained CompletionStage.
     *
     * <p>GenAI disclosure: drafted with Claude (Anthropic), reviewed by the author.</p>
     *
     * @param hashtag hashtag without the '#'
     * @return 200 with the ranking (or an empty-state message), 400 for a missing or
     *         invalid hashtag, 500 if no token is configured or authentication fails,
     *         502 if Mastodon cannot be reached or answers unexpectedly
     * @author Jeyasurya Chandrasekaran
     */
    public CompletionStage<Result> authors(String hashtag) {
        String tag = (hashtag == null) ? "" : hashtag.trim();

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

        return client.fetchHashtagTimeline(tag)
                .handle((List<Post> posts, Throwable error) -> {
                    if (error != null) {
                        return renderError(tag, error);
                    }
                    return ok(views.html.authors.render(tag, authorAnalyzer.topAuthors(posts)));
                });
    }
    /**
     * Displays word statistics for a previously searched hashtag.
     *
     * @param hashtag hashtag searched by the user
     * @return Word statistics page
     * @author Ajita Jane Antony Vincent
     */
    public CompletionStage<Result> wordStats(String hashtag) {
        String tag = (hashtag == null) ? "" : hashtag.trim();
    
        if (!VALID_HASHTAG.matcher(tag).matches()) {
            return CompletableFuture.completedFuture(
                    badRequest("Please enter a valid hashtag."));
        }
    
        List<Post> posts = postCache.get(tag.toLowerCase(Locale.ROOT));
    
        if (posts == null) {
            return CompletableFuture.completedFuture(
                    notFound("Please search for this hashtag first."));
        }
    
        Map<String, Long> stats = wordStats.calculateWordStats(posts);
    
        return CompletableFuture.completedFuture(
                ok(views.html.wordStats.render(tag, stats)));
    }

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
