package com.proofly.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the React application for its own client-side routes.
 *
 * In development Vite serves the frontend and proxies /api here, so this
 * class does nothing. In a deployment both halves are one jar: the built
 * frontend sits in resources/static and Spring serves it, which is what
 * removes the need for any CORS configuration -- the browser only ever
 * sees one origin.
 *
 * The routes are listed explicitly rather than caught with a wildcard. A
 * catch-all would also swallow unmatched /api paths and answer them with
 * index.html, so a typo in an endpoint would return 200 and a page of HTML
 * instead of a 404 -- which is a genuinely confusing thing to debug.
 */
@Controller
public class SpaForwardingController {

    @GetMapping({
            "/",
            "/login",
            "/documents",
            "/documents/{id:[0-9]+}",
            "/approvals",
            "/users",
            "/audit"
    })
    public String forwardToIndex() {
        return "forward:/index.html";
    }
}
