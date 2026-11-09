package services;

import models.Post;
import models.Sentiment;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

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
    private final Set<String> happyTokens;
    private final Set<String> sadTokens;

    /**
     * Initializes SentimentAnalyzer and loads dictionary files.
     *
     * @author Maliheh Sharafi
     */
    public SentimentAnalyzer() {
        Set<String> sadEmoticons = Set.of(":-(", ":(", "D:", ":-c", ":c", ";_;", "T_T", "-_-", ":'(",
                "😢", "😭", "🙁", "😞", "💔", "😿", "😔", "😟", "😕", "☹️", "😣", "😖", "😫", "😩", "🥺", "😡", "😠", "👎");

        Set<String> happyEmoticons = Set.of(":-)", ":)", ":D", ":-D", ";-)", ";)", "^_^", "^-^", "=)", "(:",
                "😀", "😃", "😄", "😁", "😆", "😊", "🥰", "😍", "🤩", "🥳", "😌", "✨", "🎉", "❤️", "💖", "💪", "👍");
        this.happyTokens = loadTokens("positive-words.txt", happyEmoticons);
        this.sadTokens = loadTokens("negative-words.txt", sadEmoticons);
    }

    /**
     * Loads tokens from a resource file and combines them with baseline emoticons using Java Streams.
     *
     * @param filename resource filename located in conf/
     * @param emoticons default symbols/emojis
     * @return unmodifiable Set of lowercased tokens
     * @author Maliheh Sharafi
     */
    private Set<String> loadTokens(String filename, Set<String> emoticons) {
        Set<String> tokens = new HashSet<>(emoticons);
        tokens.addAll(readWords(getClass().getClassLoader().getResourceAsStream(filename), filename));
        return Collections.unmodifiableSet(tokens);
    }

    /**
     * Reads a word list, one word per line, using Java Streams. Words are
     * trimmed and lowercased, and blank lines are skipped.
     * <p>
     * Package-private so that unit tests can pass a missing, blank-lined or
     * unreadable word list.
     *
     * @param is       the word list, or null if the file was not found
     * @param filename the name of the file, used in the error message
     * @return the words; empty if the list is missing or cannot be read
     * @author Maliheh Sharafi
     * @author Amr Abdalla
     */
    Set<String> readWords(InputStream is, String filename) {
        if (is == null) {
            return Collections.emptySet();
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            return reader.lines()
                    .map(String::trim)
                    .map(String::toLowerCase)
                    .filter(line -> !line.isEmpty())
                    .collect(Collectors.toSet());
        } catch (Exception e) {
            System.err.println("Error reading sentiment token file '" + filename + "': " + e.getMessage());
            return Collections.emptySet();
        }
    }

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
                .filter(happyTokens::contains)
                .count();

        long sadCount = tokens.stream()
                .filter(sadTokens::contains)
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