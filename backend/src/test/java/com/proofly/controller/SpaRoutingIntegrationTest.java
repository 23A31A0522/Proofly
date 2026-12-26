package com.proofly.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Serving the frontend from this jar means permitting unauthenticated GETs
 * for paths that are not under /api. That is a widening of the security
 * rules, and the failure mode is silent: open one path too many and an
 * endpoint is public with nothing to indicate it.
 *
 * These tests pin both halves -- the application's own routes must be
 * reachable without a token, and nothing under /api may be.
 */
class SpaRoutingIntegrationTest extends AbstractIntegrationTest {

    @Autowired private MockMvc mockMvc;

    @Test
    @DisplayName("the app's own routes are reachable without a token")
    void spaRoutesAreNotAuthenticated() throws Exception {
        for (String route : new String[]{
                "/", "/login", "/documents", "/documents/42", "/approvals", "/users", "/audit"}) {

            // 401 would mean the browser is asked to authenticate before it
            // can load the page that asks the user to authenticate. Any other
            // status is fine here: without a built frontend on the test
            // classpath the forward to index.html has nothing to serve.
            mockMvc.perform(get(route))
                    .andExpect(status().is(not401()));
        }
    }

    @Test
    @DisplayName("the API is still closed to anonymous callers")
    void apiRemainsProtected() throws Exception {
        for (String endpoint : new String[]{
                "/api/documents", "/api/users", "/api/users/me", "/api/approvals",
                "/api/audit-logs", "/api/notifications", "/api/users/reviewers"}) {

            mockMvc.perform(get(endpoint))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    @DisplayName("an unknown /api path is not answered with the frontend")
    void unknownApiPathIsNotSwallowedByTheSpa() throws Exception {
        // A wildcard SPA forward would answer this with index.html and 200,
        // turning every mistyped endpoint into a silent success.
        mockMvc.perform(get("/api/does-not-exist"))
                .andExpect(status().isUnauthorized());
    }

    private static org.hamcrest.Matcher<Integer> not401() {
        return org.hamcrest.Matchers.not(401);
    }
}
