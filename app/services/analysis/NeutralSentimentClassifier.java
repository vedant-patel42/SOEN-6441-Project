package services.analysis;

import models.Post;
import models.Sentiment;

/**
 * Temporary classifier that marks every post as neutral.
 *
 * <p>It lets the statistics panel work before the sentiment analysis task
 * (4.3 b) is merged. Once it is, the binding on {@link SentimentClassifier}
 * moves to the real analyzer and this class and its test are deleted.</p>
 *
 * @author Om Patel
 */
public class NeutralSentimentClassifier implements SentimentClassifier {

    /**
     * Returns {@link Sentiment#NEUTRAL} for every post.
     *
     * @param post the post to classify
     * @return always {@link Sentiment#NEUTRAL}
     * @author Om Patel
     */
    @Override
    public Sentiment classify(Post post) {
        return Sentiment.NEUTRAL;
    }
}
