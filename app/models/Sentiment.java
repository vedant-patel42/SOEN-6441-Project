package models;

/**
 * The overall sentiment of a single post.
 *
 * <p>This enum is the shared contract between the sentiment analysis task
 * (4.3 b), which decides a post's sentiment, and the statistical analysis
 * task (4.3 c), which counts posts per sentiment. Both tasks must use this
 * type rather than defining their own.</p>
 *
 * @author Om Patel
 */
public enum Sentiment {
    /** A positive post. */
    HAPPY(":-)"),
    /** A negative post. */
    SAD(":-("),
    /** A post that is neither clearly positive nor clearly negative. */
    NEUTRAL(":-|");

    private final String emoticon;

    /**
     * Creates a sentiment constant with its display emoticon.
     *
     * @param emoticon the emoticon shown for this sentiment
     * @author Om Patel
     */
    Sentiment(String emoticon) {
        this.emoticon = emoticon;
    }

    /**
     * Returns the emoticon used to display this sentiment.
     *
     * @return {@code ":-)"}, {@code ":-("} or {@code ":-|"}
     * @author Om Patel
     */
    public String getEmoticon() {
        return emoticon;
    }
}
