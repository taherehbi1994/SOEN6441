package models;

/**
 * Model representing the sentiment classification of a Mastodon post or timeline.
 * Encapsulates the specific emoticon representations mandated by the project specification.
 *
 * @author Maliheh Sharafi
 */
public enum Sentiment {
    HAPPY(":-)", "Happy"),
    SAD(":-(", "Sad"),
    NEUTRAL(":-|", "Neutral");

    private final String emoticon;
    private final String label;

    /**
     * Constructs a Sentiment enum constant.
     *
     * @param emoticon the exact textual emoticon representation
     * @param label human-readable label
     * @author Maliheh Sharafi
     */
    Sentiment(String emoticon, String label) {
        this.emoticon = emoticon;
        this.label = label;
    }

    /**
     * Gets the emoticon representation.
     *
     * @return emoticon string (":-)", ":-(", or ":-|")
     * @author Maliheh Sharafi
     */
    public String getEmoticon() {
        return emoticon;
    }

    /**
     * Gets the readable label.
     *
     * @return readable label string
     * @author Maliheh Sharafi
     */
    public String getLabel() {
        return label;
    }

    /**
     * Computes the sentiment from positive and negative counts using the 70% threshold rule.
     *
     * @param happyCount number of positive tokens/posts
     * @param sadCount number of negative tokens/posts
     * @return Sentiment.HAPPY if happy > 70%, Sentiment.SAD if sad > 70%, otherwise Sentiment.NEUTRAL
     * @author Maliheh Sharafi
     */
    public static Sentiment fromCounts(long happyCount, long sadCount) {
        long totalDecisive = happyCount + sadCount;
        if (totalDecisive == 0) {
            return NEUTRAL;
        }

        double happyRatio = (double) happyCount / totalDecisive;
        double sadRatio = (double) sadCount / totalDecisive;

        if (happyRatio > 0.70) {
            return HAPPY;
        } else if (sadRatio > 0.70) {
            return SAD;
        } else {
            return NEUTRAL;
        }
    }
}