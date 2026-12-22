/*
 * JBoss, Home of Professional Open Source
 * Copyright 2026 Red Hat Inc. and/or its affiliates and other contributors
 * by the @authors tag. See the copyright.txt in the distribution for a
 * full listing of individual contributors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * http://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.jboss.arquillian.integration.test.lifecycle.server;

import static org.jboss.arquillian.integration.test.common.lifecycle.RunsWhere.CLIENT;
import static org.jboss.arquillian.integration.test.common.lifecycle.RunsWhere.SERVER;
import static org.jboss.arquillian.integration.test.lifecycle.api.FileWriterExtension.appendToFile;
import static org.jboss.arquillian.integration.test.lifecycle.api.TestOutcomeRecorder.Outcome.ABORTED;
import static org.jboss.arquillian.integration.test.lifecycle.api.TestOutcomeRecorder.Outcome.SUCCESSFUL;

import java.net.URL;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.jboss.arquillian.integration.test.common.lifecycle.RunsWhere;
import org.jboss.arquillian.integration.test.common.lifecycle.TraceStep;
import org.jboss.arquillian.integration.test.lifecycle.api.AbstractRetryingTest;
import org.jboss.arquillian.integration.test.lifecycle.api.ArquillianIntegrationTest;
import org.jboss.arquillian.integration.test.lifecycle.api.TestOutcomeRecorder;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junitpioneer.jupiter.RetryingTest;

/**
 * Verifies that JUnit Pioneer's {@link RetryingTest} works inside a {@link Nested @Nested} class in the container:
 * every attempt gets its own Arquillian lifecycle, the {@code @BeforeEach} and {@code @AfterEach} of the enclosing
 * class and of the nested class both run for every attempt and in that order, the resources of both instances are
 * injected for every attempt, and the deployment declared on the enclosing class is created only once rather than
 * once per attempt.
 * <p>
 * This test is {@link Disabled @Disabled} because it currently fails for the same reason
 * {@link org.jboss.arquillian.integration.test.lifecycle.server.ServerSideRetryingTestTest} does, documenting
 * <a href="https://github.com/arquillian/arquillian-core/issues/956">arquillian/arquillian-core#956</a>: the client
 * receives the first attempt of the template as aborted, so JUnit Pioneer's retrier treats it as a failed assumption
 * and provides no further invocations. Nesting makes no difference to that, which is itself worth pinning: the
 * collapse comes from the client side mapping of the template, not from how the test class is structured.
 */
@ArquillianIntegrationTest({
        @TraceStep(name = "deployment", runsWhere = CLIENT, order = 0),
        @TraceStep(name = "before_all", runsWhere = CLIENT, order = 1),
        @TraceStep(name = "inner_before_all", runsWhere = CLIENT, order = 2),
        // The nested flaky test fails twice and succeeds on the third attempt
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 3),
        @TraceStep(name = "inner_before_each", runsWhere = SERVER, order = 4),
        @TraceStep(name = "nested_flaky_test", runsWhere = SERVER, order = 5),
        @TraceStep(name = "inner_after_each", runsWhere = SERVER, order = 6),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 7),
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 8),
        @TraceStep(name = "inner_before_each", runsWhere = SERVER, order = 9),
        @TraceStep(name = "nested_flaky_test", runsWhere = SERVER, order = 10),
        @TraceStep(name = "inner_after_each", runsWhere = SERVER, order = 11),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 12),
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 13),
        @TraceStep(name = "inner_before_each", runsWhere = SERVER, order = 14),
        @TraceStep(name = "nested_flaky_test", runsWhere = SERVER, order = 15),
        @TraceStep(name = "inner_after_each", runsWhere = SERVER, order = 16),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 17),
        @TraceStep(name = "inner_after_all", runsWhere = CLIENT, order = 18),
        @TraceStep(name = "after_all", runsWhere = CLIENT, order = 19),
})
@ExtendWith(TestOutcomeRecorder.class)
@Disabled("In-container @RetryingTest runs only the first attempt and never retries, "
        + "see https://github.com/arquillian/arquillian-core/issues/956")
class ServerSideNestedRetryingTestTest extends AbstractRetryingTest {

    private static final AtomicInteger NESTED_FLAKY_ATTEMPTS = new AtomicInteger();

    @ArquillianResource
    private URL url;

    @BeforeAll
    static void beforeAll() {
        appendToFile("before_all");
    }

    @BeforeEach
    void beforeEach() {
        Assertions.assertNotNull(url, "The URL should have been injected before each attempt");
        appendToFile("before_each");
    }

    @AfterEach
    void afterEach() {
        appendToFile("after_each");
    }

    @AfterAll
    static void afterAll() {
        appendToFile("after_all");
        if (RunsWhere.isRunningOnClient()) {
            Assertions.assertEquals(Map.of(
                    "nestedFlakyTest [1]", ABORTED,
                    "nestedFlakyTest [2]", ABORTED,
                    "nestedFlakyTest [3]", SUCCESSFUL),
                    TestOutcomeRecorder.outcomes(InnerTest.class));
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    class InnerTest {

        @ArquillianResource
        private URL innerUrl;

        @BeforeAll
        void innerBeforeAll() {
            appendToFile("inner_before_all");
        }

        @BeforeEach
        void innerBeforeEach() {
            appendToFile("inner_before_each");
        }

        @RetryingTest(3)
        void nestedFlakyTest(@ArquillianResource URL parameterUrl) {
            appendToFile("nested_flaky_test");
            Assertions.assertNotNull(url,
                    "The URL should have been injected into the enclosing instance of each attempt");
            Assertions.assertNotNull(innerUrl,
                    "The URL should have been injected into the nested instance of each attempt");
            Assertions.assertNotNull(parameterUrl,
                    "The URL should have been injected as a parameter of each attempt");
            int attempt = NESTED_FLAKY_ATTEMPTS.incrementAndGet();
            if (attempt < 3) {
                Assertions.fail("Simulated failure of attempt " + attempt);
            }
        }

        @AfterEach
        void innerAfterEach() {
            appendToFile("inner_after_each");
        }

        @AfterAll
        void innerAfterAll() {
            appendToFile("inner_after_all");
        }
    }
}
