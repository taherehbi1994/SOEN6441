package models;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * SentimentTest
 *
 * @author Maliheh Sharafi
 * @author Amr Abdalla
 */
public class SentimentTest{
    /**
     * Tests that enum constants return their proper emoticons and display labels.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testEnumConstantsProperties() {
        assertEquals(":-)", Sentiment.HAPPY.getEmoticon());
        assertEquals("Happy", Sentiment.HAPPY.getLabel());

        assertEquals(":-(", Sentiment.SAD.getEmoticon());
        assertEquals("Sad", Sentiment.SAD.getLabel());

        assertEquals(":-|", Sentiment.NEUTRAL.getEmoticon());
        assertEquals("Neutral", Sentiment.NEUTRAL.getLabel());
    }

    /**
     * Tests that zero total tokens results in NEUTRAL.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testFromCounts_ZeroDecisiveTokens_ReturnsNeutral() {
        assertEquals(Sentiment.NEUTRAL, Sentiment.fromCounts(0, 0));
    }

    /**
     * Tests that happy ratio greater than 70% results in HAPPY.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testFromCounts_HappyAbove70Percent_ReturnsHappy() {
        assertEquals(Sentiment.HAPPY, Sentiment.fromCounts(4, 1));
        assertEquals(Sentiment.HAPPY, Sentiment.fromCounts(3, 0));
    }

    /**
     * Tests that sad ratio greater than 70% results in SAD.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testFromCounts_SadAbove70Percent_ReturnsSad() {
        assertEquals(Sentiment.SAD, Sentiment.fromCounts(1, 4));
        assertEquals(Sentiment.SAD, Sentiment.fromCounts(0, 5));
    }

    /**
     * Tests boundary condition where happy ratio is exactly 70% or below,
     * which must return NEUTRAL per the strict '> 70%' specification.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testFromCounts_AtOrBelow70Percent_ReturnsNeutral() {
        assertEquals(Sentiment.NEUTRAL, Sentiment.fromCounts(7, 3));
        assertEquals(Sentiment.NEUTRAL, Sentiment.fromCounts(3, 7));
        assertEquals(Sentiment.NEUTRAL, Sentiment.fromCounts(2, 2));
        assertEquals(Sentiment.NEUTRAL, Sentiment.fromCounts(2, 1));
    }

    /**
     * Tests the CSS class, color and emoji of each sentiment.
     *
     * @author Amr Abdalla
     */
    @Test
    public void testEnumConstantsDisplayProperties() {
        assertEquals("sentiment-happy", Sentiment.HAPPY.getCssClass());
        assertEquals("#16a34a", Sentiment.HAPPY.getColor());
        assertEquals("😊", Sentiment.HAPPY.getEmoji());

        assertEquals("sentiment-sad", Sentiment.SAD.getCssClass());
        assertEquals("#dc2626", Sentiment.SAD.getColor());
        assertEquals("🙁", Sentiment.SAD.getEmoji());

        assertEquals("sentiment-neutral", Sentiment.NEUTRAL.getCssClass());
        assertEquals("#64748b", Sentiment.NEUTRAL.getColor());
        assertEquals("😐", Sentiment.NEUTRAL.getEmoji());
    }
}
