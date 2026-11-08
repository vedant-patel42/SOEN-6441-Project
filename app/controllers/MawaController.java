package controllers;

import models.PageCursor;
import models.Pagination;
import models.Post;
import models.SearchViewModel;
import models.Sentiment;
import play.mvc.Controller;
import play.mvc.Result;
import services.MastodonClient;
import services.MastodonConfig;
import services.MastodonAuthException;
import services.MalformedPostException;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.ReadabilityScore;
import services.analysis.StatisticsAnalyzer;
import services.analysis.SentimentAnalyzer;

import javax.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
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

    @Inject
    public MawaController(MastodonConfig config, MastodonClient client, ReadabilityAnalyzer readabilityAnalyzer,
                          StatisticsAnalyzer statisticsAnalyzer, SentimentAnalyzer sentimentAnalyzer){
        this.client = client;
        this.config = config;
        this.readabilityAnalyzer = readabilityAnalyzer;
        this.statisticsAnalyzer = statisticsAnalyzer;
        this.sentimentAnalyzer = sentimentAnalyzer;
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