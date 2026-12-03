package actors;

import java.util.List;
import java.util.Map;

import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;

import models.Post;
import models.Sentiment;
import services.SentimentAnalyzer;

/**
 * Pekko Typed actor responsible for computing both overall timeline sentiment
 * (>70% threshold) and individual post sentiments for a batch of Mastodon posts.
 *
 * @author Maliheh Sharafi
 */
public class SentimentActor extends AbstractBehavior<SentimentActor.Command> {

    /**
     * Marker interface for all command messages accepted by
     * {@link SentimentActor}.
     *
     * @author Maliheh Sharafi
     */
    public interface Command {
    }

    /**
     * Request message asking {@link SentimentActor} to evaluate a batch of posts
     * and reply to the requesting actor.
     *
     * @param posts   list of Mastodon posts to analyze
     * @param replyTo actor reference to receive the {@link SentimentResult}
     * @author Maliheh Sharafi
     */
    public record AnalyzePostsRequest(List<Post> posts,
                                      ActorRef<SentimentResult> replyTo) implements Command {
    }

    /**
     * Response message containing overall timeline sentiment and per-post
     * sentiment mappings.
     *
     * @param overallSentiment aggregate sentiment (>70% threshold rule)
     * @param postSentiments   map of post ID to individual post sentiment
     * @author Maliheh Sharafi
     */
    public record SentimentResult(Sentiment overallSentiment,
                                  Map<String, Sentiment> postSentiments) {
    }

    /**
     * Service used to evaluate overall and per-post sentiment.
     */
    private final SentimentAnalyzer sentimentAnalyzer;

    /**
     * Factory method creating a new {@link SentimentActor} behavior.
     *
     * @param sentimentAnalyzer service containing the sentiment dictionaries
     *                          and stream logic
     * @return configured {@link Behavior} for {@link SentimentActor}
     * @author Maliheh Sharafi
     */
    public static Behavior<Command> create(
            SentimentAnalyzer sentimentAnalyzer) {
        return Behaviors.setup(
                context -> new SentimentActor(context, sentimentAnalyzer));
    }

    /**
     * Constructs a {@link SentimentActor} instance within the given actor
     * context.
     *
     * @param context           actor execution context
     * @param sentimentAnalyzer service used for sentiment analysis
     * @author Maliheh Sharafi
     */
    private SentimentActor(ActorContext<Command> context,
                           SentimentAnalyzer sentimentAnalyzer) {
        super(context);
        this.sentimentAnalyzer = sentimentAnalyzer;
    }

    /**
     * Defines the message handlers supported by {@link SentimentActor}.
     *
     * @return {@link Receive} handler mapping incoming commands to behaviors
     * @author Maliheh Sharafi
     */
    @Override
    public Receive<Command> createReceive() {
        return newReceiveBuilder()
                .onMessage(AnalyzePostsRequest.class, this::onAnalyzePosts)
                .build();
    }

    /**
     * Handles an {@link AnalyzePostsRequest} by computing both the overall
     * timeline sentiment and individual post sentiments, then sending the
     * result back to {@code replyTo}.
     *
     * @param request incoming sentiment analysis request
     * @return the current actor behavior
     * @author Maliheh Sharafi
     */
    private Behavior<Command> onAnalyzePosts(AnalyzePostsRequest request) {
        Sentiment overall = sentimentAnalyzer.analyzePosts(request.posts());
        Map<String, Sentiment> perPost = sentimentAnalyzer
                .analyzePostsById(request.posts());
        request.replyTo().tell(new SentimentResult(overall, perPost));
        return this;
    }
}