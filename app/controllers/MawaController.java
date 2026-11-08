package controllers;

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

        return service.search(tag, Optional.empty())
                .thenApply((List<Post> posts) -> ok(views.html.search.render(
                        viewModel(tag, posts),
                        statisticsAnalyzer.analyze(posts),
                        posts.stream().map(sentimentAnalyzer::classify).collect(Collectors.toList()),
                        sentimentAnalyzer.overallSentiment(posts))));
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