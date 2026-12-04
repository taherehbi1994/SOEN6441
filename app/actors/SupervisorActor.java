package actors;

import java.time.Duration;

import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.SupervisorStrategy;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;

import com.fasterxml.jackson.databind.JsonNode;

import services.SearchService;

/**
 * Top-level Pekko Typed supervisor actor responsible for spawning and
 * supervising child actors (such as {@link UserActor}) and handling runtime
 * failures or Mastodon REST API exceptions using a restart supervision
 * strategy.
 *
 * @author Maliheh Sharafi
 */
public class SupervisorActor extends AbstractBehavior<SupervisorActor.Command> {

    /**
     * Marker interface for all command messages accepted by
     * {@link SupervisorActor}.
     *
     * @author Maliheh Sharafi
     */
    public interface Command {
    }

    /**
     * Request message asking {@link SupervisorActor} to spawn a supervised
     * {@link UserActor} for a WebSocket client session.
     *
     * @param sessionId unique identifier for the WebSocket session
     * @param out       outgoing WebSocket actor reference for JSON messages
     * @param replyTo   actor reference receiving the spawned {@link UserActor}
     * @author Maliheh Sharafi
     */
    public record CreateUserSession(String sessionId, ActorRef<JsonNode> out,
                                    ActorRef<UserSessionCreated> replyTo) implements Command {
    }

    /**
     * Response message containing the supervised {@link UserActor} reference.
     *
     * @param userActor supervised child {@link UserActor} reference
     * @author Maliheh Sharafi
     */
    public record UserSessionCreated(ActorRef<UserActor.Command> userActor) {
    }

    /**
     * Service used by supervised {@link UserActor} children to query Mastodon.
     */
    private final SearchService searchService;

    /**
     * Factory method creating a supervised {@link SupervisorActor} behavior that
     * restarts on unexpected failures.
     *
     * @param searchService Mastodon search service passed to child actors
     * @return configured {@link Behavior} for {@link SupervisorActor}
     * @author Maliheh Sharafi
     */
    public static Behavior<Command> create(SearchService searchService) {
        Behavior<Command> behavior = Behaviors.setup(
                context -> new SupervisorActor(context, searchService));
        return Behaviors.supervise(behavior)
                .onFailure(Exception.class, SupervisorStrategy.restart());
    }

    /**
     * Helper method wrapping any child {@link Behavior} with a bounded
     * exponential-backoff restart strategy to handle transient Mastodon REST
     * API or network exceptions safely.
     *
     * @param <T>           message protocol type of the child actor
     * @param childBehavior raw child behavior to supervise
     * @return supervised {@link Behavior} that restarts on {@link Exception}
     * @author Maliheh Sharafi
     */
    public static <T> Behavior<T> superviseChild(Behavior<T> childBehavior) {
        return Behaviors.supervise(childBehavior).onFailure(
                Exception.class,
                SupervisorStrategy.restartWithBackoff(
                                Duration.ofMillis(200), Duration.ofSeconds(5), 0.2)
                        .withMaxRestarts(5));
    }

    /**
     * Constructs a {@link SupervisorActor} instance within the given actor
     * context.
     *
     * @param context       actor execution context
     * @param searchService Mastodon search service passed to child actors
     * @author Maliheh Sharafi
     */
    private SupervisorActor(ActorContext<Command> context,
                            SearchService searchService) {
        super(context);
        this.searchService = searchService;
    }

    /**
     * Defines the message handlers supported by {@link SupervisorActor}.
     *
     * @return {@link Receive} handler mapping incoming commands to behaviors
     * @author Maliheh Sharafi
     */
    @Override
    public Receive<Command> createReceive() {
        return newReceiveBuilder()
                .onMessage(CreateUserSession.class, this::onCreateUserSession)
                .build();
    }

    /**
     * Spawns a supervised {@link UserActor} child for a new WebSocket session
     * and replies with its {@link ActorRef}.
     *
     * @param command session creation request
     * @return the current actor behavior
     * @author Maliheh Sharafi
     */
    private Behavior<Command> onCreateUserSession(CreateUserSession command) {
        Behavior<UserActor.Command> supervisedUserBehavior = superviseChild(
                UserActor.create(searchService, command.out()));
        ActorRef<UserActor.Command> userActor = getContext().spawn(
                supervisedUserBehavior, "user-session-" + command.sessionId());
        command.replyTo().tell(new UserSessionCreated(userActor));
        return this;
    }
}