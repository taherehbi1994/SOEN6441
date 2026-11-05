package services;

import models.Post;
import models.Sentiment;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Service for calculating sentiment analysis on Mastodon posts using the Java Streams API.
 * Identifies happy and sad words, emojis, and emoticons.
 *
 * @author Maliheh Sharafi
 */
public class SentimentAnalyzer {
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]*>");
    private static final Pattern WORD_DELIMITER_PATTERN =
            Pattern.compile("[\\s,;.!?\"'*#()\\[\\]{}<>/\\\\_-]+");

    private static final Set<String> HAPPY_TOKENS = Set.of(
            "good", "great", "happy", "love", "awesome", "excellent","cool",
            "nice", "best", "wonderful", "glad", "joy", "smile", "uplifting", "grateful",
            ":-)", ":)", ":D", "😀", "😃", "😄", "😊", "❤️", "👍"
    );

    private static final Set<String> SAD_TOKENS = Set.of(
            "bad", "sad", "terrible", "awful", "worst", "hate",
            "poor", "upset", "angry", "broken", "unhappy",
            "grief", "grieving", "mourning", "loss", "lost", "die", "died", "death", "hurt", "tragedy",
            ":-(", ":(", "D:", "😢", "😭", "🙁", "😞", "💔", "👎"
    );

    /**
     * Strips HTML markup from raw Mastodon post content.
     *
     * @param htmlContent raw HTML string
     * @return sanitized plain text
     * @author Maliheh Sharafi
     */
    public String stripHtml(String htmlContent) {
        if (htmlContent == null || htmlContent.trim().isEmpty()) {
            return "";
        }
        return HTML_TAG_PATTERN.matcher(htmlContent).replaceAll("").trim();
    }

    /**
     * Evaluates the sentiment of an individual post text using Java Streams.
     *
     * @param postContent raw or cleaned text
     * @return Sentiment model representing the post evaluation
     * @author Maliheh Sharafi
     */
    public Sentiment analyzeSinglePost(String postContent) {
        String cleanText = stripHtml(postContent);
        if (cleanText.isEmpty()) {
            return Sentiment.NEUTRAL;
        }

        List<String> tokens = Arrays.stream(WORD_DELIMITER_PATTERN.split(cleanText))
                .map(String::trim)
                .map(String::toLowerCase)
                .filter(token -> !token.isEmpty())
                .toList();

        long happyCount = tokens.stream()
                .filter(HAPPY_TOKENS::contains)
                .count();

        long sadCount = tokens.stream()
                .filter(SAD_TOKENS::contains)
                .count();

        return Sentiment.fromCounts(happyCount, sadCount);
    }

    /**
     * Evaluates the overall aggregate sentiment across a collection of posts using Java Streams.
     *
     * @param postsContents list of post content strings
     * @return Sentiment model representing overall timeline sentiment
     * @author Maliheh Sharafi
     */
    public Sentiment analyzeTimeline(List<String> postsContents) {
        if (postsContents == null || postsContents.isEmpty()) {
            return Sentiment.NEUTRAL;
        }

        List<Sentiment> sentiments = postsContents.stream()
                .map(this::analyzeSinglePost)
                .toList();

        long happyPosts = sentiments.stream().filter(s -> s == Sentiment.HAPPY).count();
        long sadPosts = sentiments.stream().filter(s -> s == Sentiment.SAD).count();
        long totalPosts = sentiments.size();

        double happyRatio = (double) happyPosts / totalPosts;
        double sadRatio = (double) sadPosts / totalPosts;

        if (happyRatio > 0.70) {
            return Sentiment.HAPPY;
        } else if (sadRatio > 0.70) {
            return Sentiment.SAD;
        } else {
            return Sentiment.NEUTRAL;
        }
    }

    /**
     * Evaluates the overall aggregate sentiment across a list of Post domain models.
     *
     * @param posts list of Mastodon Post objects
     * @return Sentiment model representing overall timeline sentiment
     * @author Maliheh Sharafi
     */
    public Sentiment analyzePosts(List<Post> posts) {
        if (posts == null || posts.isEmpty()) {
            return Sentiment.NEUTRAL;
        }

        List<String> contents = posts.stream()
                .filter(Objects::nonNull)
                .map(Post::getContent)
                .toList();

        return analyzeTimeline(contents);
    }
}