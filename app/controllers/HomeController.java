package controllers;

import play.mvc.Controller;
import play.mvc.Result;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Main (and only) controller of the MAWA application.
 *
 * @author Group
 */
public class HomeController extends Controller {

    /**
     * Displays the home page.
     *
     * @return a CompletionStage containing the rendered home page
     */
    public CompletionStage<Result> index() {
        return CompletableFuture.completedFuture(ok(views.html.index.render()));
    }
}