package actors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.apache.pekko.actor.testkit.typed.javadsl.ActorTestKit;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import com.fasterxml.jackson.databind.JsonNode;

import actors.SupervisorActor.CreateUserSession;
import actors.SupervisorActor.UserSessionCreated;
import models.Account;
import models.Post;
import services.SearchService;

/**
 * Unit tests for {@link SupervisorActor} using Pekko Typed
 * {@link ActorTestKit}, verifying child creation and restart supervision on
 * runtime exceptions.
 *
 * @author Maliheh Sharafi
 */
public class SupervisorActorTest {

    /**
     * Shared Pekko Typed test kit used to spawn actors and test probes.
     */
    private static ActorTestKit testKit;

    /**
     * Initializes the {@link ActorTestKit} before running the test suite.
     *
     * @author Maliheh Sharafi
     */
    @BeforeClass
    public static void setupClass() {
        testKit = ActorTestKit.create();
    }

    /**
     * Shuts down the {@link ActorTestKit} after all tests complete.
     *
     * @author Maliheh Sharafi
     */
    @AfterClass
    public static void teardownClass() {
        testKit.shutdownTestKit();
    }

    /**
     * Tests that {@link SupervisorActor} creates a supervised {@link UserActor}
     * child that can process hashtag searches and emit JSON posts.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testCreateUserSession_SpawnsWorkingSupervisedUserActor() {
        SearchService mockSearchService = mock(SearchService.class);
        Account author = new Account("1", "dev", "dev", "Dev", false, false);
        Post post = new Post("101", author, Instant.now(), "en",
                "Hello Mastodon", "", "public");
        when(mockSearchService.fetchNewerPosts(eq("java"), any()))
                .thenReturn(CompletableFuture.completedFuture(List.of(post)));

        ActorRef<SupervisorActor.Command> supervisor = testKit
                .spawn(SupervisorActor.create(mockSearchService));
        TestProbe<JsonNode> wsOutProbe = testKit.createTestProbe();
        TestProbe<UserSessionCreated> replyProbe = testKit.createTestProbe();

        supervisor.tell(new CreateUserSession("sess-1", wsOutProbe.ref(),
                replyProbe.ref()));

        UserSessionCreated created = replyProbe.receiveMessage();
        assertNotNull(created.userActor());

        created.userActor().tell(new UserActor.Search("java"));
        JsonNode json = wsOutProbe.receiveMessage();
        assertEquals("posts", json.get("type").asText());
        assertEquals("java", json.get("hashtag").asText());
    }

    /**
     * Tests that {@link SupervisorActor#superviseChild(Behavior)} restarts a
     * failing child actor when an exception occurs (such as a Mastodon REST API
     * error) so it continues handling subsequent messages.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testSuperviseChild_RestartsChildOnException() {
        TestProbe<String> probe = testKit.createTestProbe();

        Behavior<String> flakyChild = Behaviors.receiveMessage(msg -> {
            if ("fail".equals(msg)) {
                throw new RuntimeException(
                        "Simulated Mastodon REST API failure");
            }
            probe.ref().tell("processed:" + msg);
            return Behaviors.same();
        });

        ActorRef<String> supervised = testKit
                .spawn(SupervisorActor.superviseChild(flakyChild));

        supervised.tell("fail");
        supervised.tell("recover");

        assertEquals("processed:recover", probe.receiveMessage());
    }
}