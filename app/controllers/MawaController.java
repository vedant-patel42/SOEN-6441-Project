package controllers;

import models.PageCursor;
import models.Pagination;
import models.Post;
import models.SearchViewModel;
import models.Sentiment;
import play.mvc.Controller;
import play.mvc.Result;
import services.MastodonService;
import services.MastodonConfig;
import services.analysis.ReadabilityAnalyzer;
import services.analysis.ReadabilityScore;
import services.analysis.StatisticsAnalyzer;
import services.analysis.SentimentAnalyzer;

import javax.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.stream.Collectors;
import java.util.Optional;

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
    private final MastodonService service;
    private final ReadabilityAnalyzer readabilityAnalyzer;
    private final StatisticsAnalyzer statisticsAnalyzer;
    private final SentimentAnalyzer sentimentAnalyzer;

    @Inject
    public MawaController(MastodonConfig config, MastodonService service, ReadabilityAnalyzer readabilityAnalyzer,
                          StatisticsAnalyzer statisticsAnalyzer, SentimentAnalyzer sentimentAnalyzer){
        this.service = service;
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
        PageCursor cursor = PageCursor.of(maxId, minId, page);

        return service.search(tag, cursor)
                .thenApply((List<Post> posts) -> ok(views.html.search.render(
                        viewModel(tag, posts),
                        statisticsAnalyzer.analyze(posts),
                        posts.stream().map(sentimentAnalyzer::classify).collect(Collectors.toList()),
                        sentimentAnalyzer.overallSentiment(posts),
                        Pagination.of(cursor, posts, config.getPageSize()))));
    }

    /**
     * Shows one post on its own page, with its readability scores.
     *
     * @param id      Mastodon status id, from the path
     * @param hashtag hashtag the post was listed under; may be empty
     * @return a stage completing with the details page, or 404
     * @author Vedant Patel
     */
    public CompletionStage<Result> postDetails(String id, String hashtag) {
        String tag = (hashtag == null) ? "" : hashtag.trim();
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