package actors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import java.util.Collections;
import java.util.List;

import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import actors.SentimentActor.AnalyzePostsRequest;
import actors.SentimentActor.SentimentResult;
import models.Account;
import models.Post;
import models.Sentiment;
import services.SentimentAnalyzer;

/**
 * Unit tests for {@link SentimentActor} using Pekko Typed {@link ActorTestKit}.
 *
 * @author Maliheh Sharafi
 */
public class SentimentActorTest {

    /**
     * Shared Pekko Typed test kit used to spawn actors and test probes.
     */
    private static ActorTestKit testKit;

    /**
     * Sentiment analysis service injected into {@link SentimentActor} instances.
     */
    private static SentimentAnalyzer analyzer;

    /**
     * Initializes the {@link ActorTestKit} and {@link SentimentAnalyzer} once
     * before running the test suite.
     *
     * @author Maliheh Sharafi
     */
    @BeforeClass
    public static void setupClass() {
        testKit = ActorTestKit.create();
        analyzer = new SentimentAnalyzer();
    }

    /**
     * Shuts down the {@link ActorTestKit} after all tests in the suite have
     * completed.
     *
     * @author Maliheh Sharafi
     */
    @AfterClass
    public static void teardownClass() {
        testKit.shutdownTestKit();
    }

    /**
     * Tests that when strictly more than 70% of posts are positive,
     * {@link SentimentActor} replies with {@link Sentiment#HAPPY} overall and
     * maps each post ID to its individual sentiment.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzePostsRequest_HappyOver70Percent_ReturnsOverallHappyAndPerPostMap() {
        ActorRef<SentimentActor.Command> sentimentActor = testKit
                .spawn(SentimentActor.create(analyzer));
        TestProbe<SentimentResult> probe = testKit.createTestProbe();

        Account author = new Account("1", "user", "user", "User", false, false);
        Post p1 = new Post("1", author, Instant.now(), "en",
                "Great awesome Java release!", "", "public");
        Post p2 = new Post("2", author, Instant.now(), "en",
                "Love this wonderful feature :)", "", "public");
        Post p3 = new Post("3", author, Instant.now(), "en",
                "Fantastic performance!", "", "public");
        Post p4 = new Post("4", author, Instant.now(), "en",
                "Deploying service today", "", "public");

        sentimentActor.tell(
                new AnalyzePostsRequest(List.of(p1, p2, p3, p4), probe.ref()));

        SentimentResult response = probe.receiveMessage();
        assertEquals(Sentiment.HAPPY, response.overallSentiment());
        assertEquals(4, response.postSentiments().size());
        assertEquals(Sentiment.HAPPY, response.postSentiments().get("1"));
        assertEquals(Sentiment.NEUTRAL, response.postSentiments().get("4"));
    }

    /**
     * Tests that when neither happy nor sad posts exceed 70%,
     * {@link SentimentActor} replies with {@link Sentiment#NEUTRAL} overall
     * while preserving each post's individual sentiment in the map.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzePostsRequest_MixedBelow70Percent_ReturnsOverallNeutralAndPerPostMap() {
        ActorRef<SentimentActor.Command> sentimentActor = testKit
                .spawn(SentimentActor.create(analyzer));
        TestProbe<SentimentResult> probe = testKit.createTestProbe();

        Account author = new Account("1", "user", "user", "User", false, false);
        Post happy = new Post("1", author, Instant.now(), "en",
                "Great awesome day!", "", "public");
        Post sad = new Post("2", author, Instant.now(), "en",
                "Terrible awful bug", "", "public");

        sentimentActor.tell(
                new AnalyzePostsRequest(List.of(happy, sad), probe.ref()));

        SentimentResult response = probe.receiveMessage();
        assertEquals(Sentiment.NEUTRAL, response.overallSentiment());
        assertEquals(Sentiment.HAPPY, response.postSentiments().get("1"));
        assertEquals(Sentiment.SAD, response.postSentiments().get("2"));
    }

    /**
     * Tests that an empty post list yields {@link Sentiment#NEUTRAL} overall
     * and an empty per-post sentiment map.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testAnalyzePostsRequest_EmptyList_ReturnsNeutralAndEmptyMap() {
        ActorRef<SentimentActor.Command> sentimentActor = testKit
                .spawn(SentimentActor.create(analyzer));
        TestProbe<SentimentResult> probe = testKit.createTestProbe();

        sentimentActor.tell(new AnalyzePostsRequest(Collections.emptyList(),
                probe.ref()));

        SentimentResult response = probe.receiveMessage();
        assertEquals(Sentiment.NEUTRAL, response.overallSentiment());
        assertTrue(response.postSentiments().isEmpty());
    }
}