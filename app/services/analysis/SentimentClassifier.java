package services.analysis;

import com.google.inject.ImplementedBy;
import models.Post;
import models.Sentiment;

/**
 * Decides the sentiment of a single post.
 *
 * <p>This is the contract between the statistical analysis task (4.3 c) and
 * the sentiment analysis task (4.3 b). Guice binds this interface to
 * {@link SentimentAnalyzer}.
 * Implementations must never return {@code null}.</p>
 *
 * @author Om Patel
 */
@ImplementedBy(SentimentAnalyzer.class)
public interface SentimentClassifier {

    /**
     * Classifies one post.
     *
     * @param post the post to classify, never {@code null}
     * @return the sentiment of the post, never {@code null}
     * @author Om Patel
     */
    Sentiment classify(Post post);
}
