package services;

import models.Sentiment;
import org.junit.Before;
import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

/**
 * SentimentAnalyzerTest
 *
 * @author Maliheh Sharafi
 */
public class SentimentAnalyzerTest{

    private SentimentAnalyzer analyzer;

    /**
     * Initializes the SentimentAnalyzer instance before each test.
     *
     * @author Maliheh Sharafi
     */
    @Before
    public void setUp() {
        analyzer = new SentimentAnalyzer();
    }

    /**
     * Tests HTML stripping on null, empty, whitespace-only, and tagged strings.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testStripHtml() {
        assertEquals("", analyzer.stripHtml(null));
        assertEquals("", analyzer.stripHtml(""));
        assertEquals("", analyzer.stripHtml("   "));
        assertEquals("Hello world", analyzer.stripHtml("<p>Hello <b>world</b></p>"));
        assertEquals("Sample text", analyzer.stripHtml("<div class=\"content\"><span>Sample text</span></div>"));
    }

    /**
     * Tests that analyzePost returns NEUTRAL when provided with null, empty, or whitespace-only inputs.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzePost_NullOrEmptyContent_ReturnsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyzeSinglePost(null));
        assertEquals(Sentiment.NEUTRAL, analyzer.analyzeSinglePost(""));
        assertEquals(Sentiment.NEUTRAL, analyzer.analyzeSinglePost("   "));
        assertEquals(Sentiment.NEUTRAL, analyzer.analyzeSinglePost("<p>   </p>"));
    }

    /**
     * Tests that analyzePost returns NEUTRAL when content contains words but none match sentiment lexicons.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzePost_NoSentimentTokens_ReturnsNeutral() {
        String post = "<p>The package was delivered this morning at ten o'clock.</p>";
        assertEquals(Sentiment.NEUTRAL, analyzer.analyzeSinglePost(post));
    }

    /**
     * Tests that analyzePost detects happy words, emojis, and emoticons over the 70% threshold.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzePost_HappyTokensAboveThreshold_ReturnsHappy() {
        String post = "<p>This is a <b>great</b>, awesome, and wonderful joy! Only a tiny bit bad.</p>";
        assertEquals(Sentiment.HAPPY, analyzer.analyzeSinglePost(post));

        String emojiPost = "<p>Loving this update :-) ❤️ 👍</p>";
        assertEquals(Sentiment.HAPPY, analyzer.analyzeSinglePost(emojiPost));
    }

    /**
     * Tests that analyzePost detects sad words, emojis, and emoticons over the 70% threshold.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzePost_SadTokensAboveThreshold_ReturnsSad() {
        // Tokens: terrible, awful, worst, broken, good => 4 sad / 5 decisive = 80% > 70%
        String post = "<p>Terrible, awful, worst breakdown! Everything is broken. Good coffee though.</p>";
        assertEquals(Sentiment.SAD, analyzer.analyzeSinglePost(post));

        // Testing sad emoticons: :-( and 😭
        String emojiPost = "<p>Project crashed :-( 😭 💔</p>";
        assertEquals(Sentiment.SAD, analyzer.analyzeSinglePost(emojiPost));
    }

    /**
     * Tests that analyzePost returns NEUTRAL when neither happy nor sad reaches > 70%.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzePost_TiedOrUnderThreshold_ReturnsNeutral() {
        String post = "<p>Good and nice features, but bad documentation.</p>";
        assertEquals(Sentiment.NEUTRAL, analyzer.analyzeSinglePost(post));
    }

    /**
     * Tests that analyzeTimeline returns NEUTRAL when the posts collection is null or empty.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzeTimeline_NullOrEmptyList_ReturnsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyzeTimeline(null));
        assertEquals(Sentiment.NEUTRAL, analyzer.analyzeTimeline(Collections.emptyList()));
    }

    /**
     * Tests that analyzeTimeline returns NEUTRAL when all posts are evaluated as NEUTRAL.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzeTimeline_AllNeutralPosts_ReturnsNeutral() {
        List<String> posts = List.of(
                "Plain announcement text with no sentiment",
                "Regular update about server maintenance"
        );
        assertEquals(Sentiment.NEUTRAL, analyzer.analyzeTimeline(posts));
    }

    /**
     * Tests that analyzeTimeline aggregates posts and returns HAPPY when happy posts exceed 70%.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzeTimeline_HappyPostsDominant_ReturnsHappy() {
        List<String> posts = List.of(
                "great awesome wonderful happy", // HAPPY
                "nice good best joy",            // HAPPY
                "wonderful love glad",           // HAPPY
                "terrible awful bad"             // SAD
        );
        assertEquals(Sentiment.HAPPY, analyzer.analyzeTimeline(posts));
    }

    /**
     * Tests that analyzeTimeline aggregates posts and returns SAD when sad posts exceed 70%.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzeTimeline_SadPostsDominant_ReturnsSad() {
        List<String> posts = List.of(
                "terrible awful bad",   // SAD
                "hate worst broken",    // SAD
                "sad awful terrible",   // SAD
                "great awesome happy"   // HAPPY
        );
        assertEquals(Sentiment.SAD, analyzer.analyzeTimeline(posts));
    }

    /**
     * Tests that analyzeTimeline returns NEUTRAL when decisive posts do not exceed the 70% threshold.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzeTimeline_TiedPosts_ReturnsNeutral() {
        List<String> posts = List.of(
                "great awesome happy",
                "terrible awful bad"
        );
        assertEquals(Sentiment.NEUTRAL, analyzer.analyzeTimeline(posts));
    }

    /**
     * Tests that analyzePosts returns NEUTRAL when post list is null or empty
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzePost_EmptyOrNullPostList_ReturnsNeutral() {
        assertEquals(Sentiment.NEUTRAL, analyzer.analyzePosts(null));
        assertEquals(Sentiment.NEUTRAL, analyzer.analyzePosts(Collections.emptyList()));
    }
}