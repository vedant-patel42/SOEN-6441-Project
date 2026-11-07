package controllers;

import models.Post;
import models.SearchViewModel;
import play.mvc.Controller;
import play.mvc.Result;
import services.MastodonClient;
import services.MastodonConfig;
import services.analysis.AuthorAnalyzer;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.ReadabilityScore;
import services.analysis.StatisticsAnalyzer;

import javax.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.regex.Pattern;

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

    /** Ranks authors by number of posts (individual task 4.3 d, Jeyasurya Chandrasekaran). */
    private final AuthorAnalyzer authorAnalyzer;

    /** A valid Mastodon hashtag: letters, digits and underscores, without '#'. */
    private static final Pattern VALID_HASHTAG = Pattern.compile("[\\p{L}\\p{N}_]+");

    @Inject
    public MawaController(MastodonConfig config, MastodonClient client, ReadabilityAnalyzer readabilityAnalyzer,
                          StatisticsAnalyzer statisticsAnalyzer, AuthorAnalyzer authorAnalyzer){
        this.client = client;
        this.config = config;
        this.readabilityAnalyzer = readabilityAnalyzer;
        this.statisticsAnalyzer = statisticsAnalyzer;
        this.authorAnalyzer = authorAnalyzer;
    }

    public CompletionStage<Result> index() {
        return CompletableFuture.completedFuture(
                ok(views.html.index.render("","")));
    }

    public CompletionStage<Result> search(String hashtag) {
        if (hashtag == null || hashtag.isBlank()) {
            return CompletableFuture.completedFuture(
                    ok(views.html.index.render("", "Please enter a hashtag.")));
        }

        if (!config.isConfigured()) {
            return CompletableFuture.completedFuture(
                    ok(views.html.index.render(hashtag,
                            "No Mastodon access token is configured. "
                                    + "Set MASTODON_INSTANCE and MASTODON_ACCESS_TOKEN, "
                                    + "then restart sbt.")));
        }

        String tag = hashtag.trim();

        return client.fetchHashtagTimeline(tag)
                .thenApply((List<Post> posts) -> ok(views.html.search.render(viewModel(tag, posts), statisticsAnalyzer.analyze(posts))));
    }

    /**
     * Shows the authors who contributed the most posts for a hashtag
     * (individual task 4.3 d, Author Analysis). The ranking itself is computed by
     * {@link AuthorAnalyzer}; this action only validates input, picks the view and
     * sets the HTTP status. It is non-blocking: the result is a chained CompletionStage.
     *
     * <p>GenAI disclosure: drafted with Claude (Anthropic), reviewed by the author.</p>
     *
     * @param hashtag hashtag without the '#'
     * @return 200 with the ranking (or an empty-state message), 400 for a missing or
     *         invalid hashtag, 503 if no token is configured or Mastodon cannot be reached
     * @author Jeyasurya Chandrasekaran
     */
    public CompletionStage<Result> authors(String hashtag) {
        String tag = (hashtag == null) ? "" : hashtag.trim();

        if (!VALID_HASHTAG.matcher(tag).matches()) {
            return CompletableFuture.completedFuture(badRequest(views.html.index.render(tag,
                    "Please enter a valid hashtag: letters, digits or underscores, without #.")));
        }

        if (!config.isConfigured()) {
            return CompletableFuture.completedFuture(status(SERVICE_UNAVAILABLE,
                    views.html.index.render(tag,
                            "No Mastodon access token is configured. "
                                    + "Set MASTODON_INSTANCE and MASTODON_ACCESS_TOKEN, "
                                    + "then restart sbt.")));
        }

        return client.fetchHashtagTimeline(tag)
                .thenApply(posts -> ok(views.html.authors.render(
                        tag, authorAnalyzer.topAuthors(posts), "")))
                .exceptionally(error -> status(SERVICE_UNAVAILABLE, views.html.authors.render(
                        tag, List.of(),
                        "Unable to retrieve posts from Mastodon. Please try again later.")));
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