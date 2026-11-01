package models;

/**
 * Model representing the sentiment classification of a Mastodon post or timeline.
 * Encapsulates the specific emoticon representations mandated by the project specification.
 *
 * @author Maliheh Sharafi
 */
public enum Sentiment {
    HAPPY(":-)", "Happy", "sentiment-happy", "#16a34a", "😊"),
    SAD(":-(", "Sad", "sentiment-sad", "#dc2626", "🙁"),
    NEUTRAL(":-|", "Neutral", "sentiment-neutral", "#64748b", "😐");

    private final String emoticon;
    private final String label;
    private final String cssClass;
    private final String color;
    private final String emoji;

    /**
     * Constructs a Sentiment enum constant with its display metadata.
     *
     * @param emoticon exact textual emoticon required by specifications
     * @param label human-readable name of the sentiment
     * @param cssClass CSS styling class name
     * @param color hex color string for front-end rendering
     * @param emoji Unicode graphical emoji symbol
     * @author Maliheh Sharafi
     */
    Sentiment(String emoticon, String label, String cssClass, String color, String emoji) {
        this.emoticon = emoticon;
        this.label = label;
        this.cssClass = cssClass;
        this.color = color;
        this.emoji = emoji;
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
     * Returns the CSS class assigned to this sentiment.
     *
     * @return CSS class name string
     * @author Maliheh Sharafi
     */
    public String getCssClass() { return cssClass; }

    /**
     * Returns the hex color string assigned to this sentiment.
     *
     * @return hex color code string
     * @author Maliheh Sharafi
     */
    public String getColor() { return color; }

    /**
     * Returns the Unicode emoji representation of the sentiment.
     *
     * @return emoji string
     * @author Maliheh Sharafi
     */
    public String getEmoji() { return emoji; }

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