package models;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Computes the Flesch Reading Ease and Flesch-Kincaid Grade Level of a post.
 *  * GenAI disclosure: AI-assisted (Claude) for parts of the code that was difficult to understand better
 *
 * @author Tahereh Bijani
 */
public final class Readability {

    private static final Pattern LINK = Pattern.compile("https?://\\S+");
    private static final Pattern WORD = Pattern.compile("[A-Za-z]+(?:'[A-Za-z]+)?");
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?]+");
    private static final Pattern VOWEL_GROUP = Pattern.compile("[aeiouy]+");

    /**
     * Not used: the class only has static methods.
     *
     * @author Tahereh Bijani
     */
    private Readability() {
    }

    /**
     * Flesch Reading Ease (higher means easier).
   
     */
    public static double readingEase(String text) {
        List<String> words = words(text);
        if (words.isEmpty()) {
            return 0;
        }
        return 206.835 - 1.015 * wordsPerSentence(text, words) - 84.6 * syllablesPerWord(words);
    }

    /**
     * Flesch-Kincaid Grade Level (school grade needed to read the text).
     */
    public static double gradeLevel(String text) {
        List<String> words = words(text);
        if (words.isEmpty()) {
            return 0;
        }
        return 0.39 * wordsPerSentence(text, words) + 11.8 * syllablesPerWord(words) - 15.59;
    }

    /**
     * The words of a text, links ignored.
     * @author Tahereh Bijani
     */
    static List<String> words(String text) {
        return WORD.matcher(withoutLinks(text)).results()
                .map(MatchResult::group)
                .collect(Collectors.toList());
    }

    /**
     * Number of sentences (at least 1).
 
     */
    static long sentences(String text) {
        long count = Arrays.stream(SENTENCE_END.split(withoutLinks(text)))
                .filter(part -> WORD.matcher(part).find())
                .count();
        return Math.max(1, count);
    }

    /**
     * Estimated syllables of a word (vowel groups, silent final "e" ignored).
 
     */
    static int syllables(String word) {
        String lower = word.toLowerCase(Locale.ROOT);
        if (lower.length() > 2 && lower.endsWith("e") && !lower.endsWith("le")) {
            lower = lower.substring(0, lower.length() - 1);
        }
        return (int) Math.max(1, VOWEL_GROUP.matcher(lower).results().count());
    }

    /**
     * Average words per sentence.
  
     */
    private static double wordsPerSentence(String text, List<String> words) {
        return (double) words.size() / sentences(text);
    }

    /**
     * Average syllables per word.

     */
    private static double syllablesPerWord(List<String> words) {
        return words.stream().mapToInt(Readability::syllables).average().orElse(0);
    }

    /**
     * The text with links replaced by spaces.
     */
    private static String withoutLinks(String text) {
        return LINK.matcher(text).replaceAll(" ");
    }
}