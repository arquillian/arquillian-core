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
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junitpioneer.jupiter.RetryingTest;

/**
 * Verifies that JUnit Pioneer's {@link RetryingTest} works in the container: each attempt gets its own Arquillian
 * lifecycle (enrichment, {@code @BeforeEach} and {@code @AfterEach}), the deployment is created only once, failed
 * attempts are reported as aborted, only the exception types listed by {@code onExceptions} are retried, and the
 * retries stop as soon as the required number of attempts has succeeded.
 * <p>
 * This test is {@link Disabled @Disabled} because it currently fails, documenting
 * <a href="https://github.com/arquillian/arquillian-core/issues/956">arquillian/arquillian-core#956</a>: the client
 * receives the first attempt of each template as aborted, so JUnit Pioneer's retrier treats it as a failed assumption
 * and provides no further invocations. The later attempts never run on the client at all, and the outcome map comes
 * back holding only the first invocation of each template.
 */
@ArquillianIntegrationTest({
        @TraceStep(name = "deployment", runsWhere = CLIENT, order = 0),
        @TraceStep(name = "before_all", runsWhere = CLIENT, order = 1),
        // The flaky test fails twice and succeeds on the third attempt
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 2),
        @TraceStep(name = "flaky_test", runsWhere = SERVER, order = 3),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 4),
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 5),
        @TraceStep(name = "flaky_test", runsWhere = SERVER, order = 6),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 7),
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 8),
        @TraceStep(name = "flaky_test", runsWhere = SERVER, order = 9),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 10),
        // The second flaky test fails once and succeeds on the second attempt
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 11),
        @TraceStep(name = "flaky_on_first_attempt_test", runsWhere = SERVER, order = 12),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 13),
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 14),
        @TraceStep(name = "flaky_on_first_attempt_test", runsWhere = SERVER, order = 15),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 16),
        // The test requiring two successes fails once and stops once two attempts have succeeded
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 17),
        @TraceStep(name = "two_successes_required_test", runsWhere = SERVER, order = 18),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 19),
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 20),
        @TraceStep(name = "two_successes_required_test", runsWhere = SERVER, order = 21),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 22),
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 23),
        @TraceStep(name = "two_successes_required_test", runsWhere = SERVER, order = 24),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 25),
        // The test retried only on a listed exception throws one and succeeds on the second attempt
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 26),
        @TraceStep(name = "retried_only_on_expected_exception_test", runsWhere = SERVER, order = 27),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 28),
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 29),
        @TraceStep(name = "retried_only_on_expected_exception_test", runsWhere = SERVER, order = 30),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 31),
        // The stable test succeeds on the first attempt and is not retried
        @TraceStep(name = "before_each", runsWhere = SERVER, order = 32),
        @TraceStep(name = "stable_test", runsWhere = SERVER, order = 33),
        @TraceStep(name = "after_each", runsWhere = SERVER, order = 34),
        @TraceStep(name = "after_all", runsWhere = CLIENT, order = 35),
})
@ExtendWith(TestOutcomeRecorder.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@Disabled("In-container @RetryingTest runs only the first attempt and never retries, "
        + "see https://github.com/arquillian/arquillian-core/issues/956")
class ServerSideRetryingTestTest extends AbstractRetryingTest {

    private static final AtomicInteger FLAKY_ATTEMPTS = new AtomicInteger();
    private static final AtomicInteger FIRST_ATTEMPT_FAILURES = new AtomicInteger();
    private static final AtomicInteger TWO_SUCCESSES_ATTEMPTS = new AtomicInteger();
    private static final AtomicInteger EXPECTED_EXCEPTION_ATTEMPTS = new AtomicInteger();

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

    @Order(1)
    @RetryingTest(3)
    void flakyTest(@ArquillianResource URL parameterUrl) {
        appendToFile("flaky_test");
        Assertions.assertNotNull(url, "The URL should have been injected into the instance of each attempt");
        Assertions.assertNotNull(parameterUrl, "The URL should have been injected as a parameter of each attempt");
        int attempt = FLAKY_ATTEMPTS.incrementAndGet();
        if (attempt < 3) {
            Assertions.fail("Simulated failure of attempt " + attempt);
        }
    }

    @Order(2)
    @RetryingTest(3)
    void flakyOnFirstAttemptTest(@ArquillianResource URL parameterUrl) {
        appendToFile("flaky_on_first_attempt_test");
        Assertions.assertNotNull(url, "The URL should have been injected into the instance of each attempt");
        Assertions.assertNotNull(parameterUrl, "The URL should have been injected as a parameter of each attempt");
        if (FIRST_ATTEMPT_FAILURES.incrementAndGet() == 1) {
            Assertions.fail("Simulated failure of the first attempt");
        }
    }

    @Order(3)
    @RetryingTest(maxAttempts = 4, minSuccess = 2)
    void twoSuccessesRequiredTest(@ArquillianResource URL parameterUrl) {
        appendToFile("two_successes_required_test");
        Assertions.assertNotNull(url, "The URL should have been injected into the instance of each attempt");
        Assertions.assertNotNull(parameterUrl, "The URL should have been injected as a parameter of each attempt");
        if (TWO_SUCCESSES_ATTEMPTS.incrementAndGet() == 1) {
            Assertions.fail("Simulated failure of the first attempt");
        }
    }

    @Order(4)
    @RetryingTest(value = 3, onExceptions = IllegalStateException.class)
    void retriedOnlyOnExpectedExceptionTest(@ArquillianResource URL parameterUrl) {
        appendToFile("retried_only_on_expected_exception_test");
        Assertions.assertNotNull(url, "The URL should have been injected into the instance of each attempt");
        Assertions.assertNotNull(parameterUrl, "The URL should have been injected as a parameter of each attempt");
        if (EXPECTED_EXCEPTION_ATTEMPTS.incrementAndGet() == 1) {
            throw new IllegalStateException("Simulated failure of the first attempt");
        }
    }

    @Order(5)
    @RetryingTest(3)
    void stableTest(@ArquillianResource URL parameterUrl) {
        appendToFile("stable_test");
        Assertions.assertNotNull(url, "The URL should have been injected into the instance");
        Assertions.assertNotNull(parameterUrl, "The URL should have been injected as a parameter");
    }

    @AfterEach
    void afterEach() {
        appendToFile("after_each");
    }

    @AfterAll
    static void afterAll() {
        appendToFile("after_all");
        if (RunsWhere.isRunningOnClient()) {
            Assertions.assertEquals(Map.ofEntries(
                    Map.entry("flakyTest [1]", ABORTED),
                    Map.entry("flakyTest [2]", ABORTED),
                    Map.entry("flakyTest [3]", SUCCESSFUL),
                    Map.entry("flakyOnFirstAttemptTest [1]", ABORTED),
                    Map.entry("flakyOnFirstAttemptTest [2]", SUCCESSFUL),
                    Map.entry("twoSuccessesRequiredTest [1]", ABORTED),
                    Map.entry("twoSuccessesRequiredTest [2]", SUCCESSFUL),
                    Map.entry("twoSuccessesRequiredTest [3]", SUCCESSFUL),
                    Map.entry("retriedOnlyOnExpectedExceptionTest [1]", ABORTED),
                    Map.entry("retriedOnlyOnExpectedExceptionTest [2]", SUCCESSFUL),
                    Map.entry("stableTest [1]", SUCCESSFUL)),
                    TestOutcomeRecorder.outcomes(ServerSideRetryingTestTest.class));
        }
    }
}
