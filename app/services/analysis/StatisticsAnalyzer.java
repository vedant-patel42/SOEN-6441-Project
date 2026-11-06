package services.analysis;

import models.Post;
import models.PostStatistics;
import models.Sentiment;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Computes the statistics shown at the top of the search results (task 4.3 c).
 *
 * <p>Each post is classified with the injected {@link SentimentClassifier},
 * and the posts are then counted per sentiment using Java Streams. If the
 * classifier fails on a post (it throws or returns {@code null}), that post
 * counts as neutral and is also recorded as failed, so one bad post never
 * breaks the whole page (section 5.2).</p>
 *
 * @author Om Patel
 */
@Singleton
public class StatisticsAnalyzer {
    private final SentimentClassifier classifier;

    /**
     * Creates an analyzer that uses the given classifier.
     *
     * @param classifier decides the sentiment of each post
     * @author Om Patel
     */
    @Inject
    public StatisticsAnalyzer(SentimentClassifier classifier) {
        this.classifier = Objects.requireNonNull(classifier, "classifier must not be null");
    }

    /**
     * Counts the posts per sentiment.
     *
     * @param posts the posts retrieved for a search; may be {@code null} or
     *              contain {@code null} entries, which are ignored
     * @return the statistics for the non-null posts
     * @author Om Patel
     */
    public PostStatistics analyze(List<Post> posts) {
        if (posts == null || posts.isEmpty()) {
            return PostStatistics.empty();
        }

        List<Optional<Sentiment>> results = posts.stream()
                .filter(Objects::nonNull)
                .map(this::safeClassify)
                .collect(Collectors.toList());

        long failed = results.stream()
                .filter(Optional::isEmpty)
                .count();

        Map<Sentiment, Long> counts = results.stream()
                .map(result -> result.orElse(Sentiment.NEUTRAL))
                .collect(Collectors.groupingBy(
                        Function.identity(),
                        () -> new EnumMap<>(Sentiment.class),
                        Collectors.counting()));

        return new PostStatistics(
                results.size(),
                counts.getOrDefault(Sentiment.HAPPY, 0L),
                counts.getOrDefault(Sentiment.SAD, 0L),
                counts.getOrDefault(Sentiment.NEUTRAL, 0L),
                failed);
    }

    /**
     * Classifies one post without letting a classifier failure escape.
     *
     * @param post the post to classify
     * @return the sentiment, or {@link Optional#empty()} if the classifier
     *         threw an exception or returned {@code null}
     * @author Om Patel
     */
    private Optional<Sentiment> safeClassify(Post post) {
        try {
            return Optional.ofNullable(classifier.classify(post));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
