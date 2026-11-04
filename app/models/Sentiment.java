package models;

/**
 * The overall emotional tone of a Mastodon post's text, as required by the
 * Sentiment-analysis individual task (section 4.3 of the project).
 *
 * <p>Each constant carries the emoticon the user interface shows for it:
 * happy {@code :-)}, sad {@code :-(} or neutral {@code :-|}. Keeping the
 * emoticon on the enum means the view never hard-codes these strings.</p>
 *
 * @author Vatsal Raviya
 */
public enum Sentiment {
    /** More than 70% of the sentiment-bearing tokens were happy. */
    HAPPY(":-)"),
    /** More than 70% of the sentiment-bearing tokens were sad. */
    SAD(":-("),
    /** Neither side passed 70%, or the text carried no sentiment tokens. */
    NEUTRAL(":-|");

    /** The emoticon shown in the UI for this sentiment. */
    private final String emoticon;

    /**
     * Binds an emoticon to a sentiment constant.
     *
     * @param emoticon the emoticon string to display
     * @author Vatsal Raviya
     */
    Sentiment(String emoticon) {
        this.emoticon = emoticon;
    }

    /**
     * Returns the emoticon shown in the UI for this sentiment.
     *
     * @return the emoticon string, for example {@code ":-)"}
     * @author Vatsal Raviya
     */
    public String emoticon() {
        return emoticon;
    }
}
