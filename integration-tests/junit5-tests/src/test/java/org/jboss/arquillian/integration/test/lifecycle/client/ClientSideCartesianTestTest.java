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
package org.jboss.arquillian.integration.test.lifecycle.client;

import static org.jboss.arquillian.integration.test.common.lifecycle.RunsWhere.CLIENT;
import static org.jboss.arquillian.integration.test.lifecycle.api.FileWriterExtension.appendToFile;
import static org.jboss.arquillian.integration.test.lifecycle.api.TestOutcomeRecorder.Outcome.ABORTED;
import static org.jboss.arquillian.integration.test.lifecycle.api.TestOutcomeRecorder.Outcome.SUCCESSFUL;

import java.net.URL;
import java.util.Map;

import org.jboss.arquillian.container.test.api.RunAsClient;
import org.jboss.arquillian.integration.test.common.lifecycle.RunsWhere;
import org.jboss.arquillian.integration.test.common.lifecycle.TraceStep;
import org.jboss.arquillian.integration.test.lifecycle.api.AbstractCartesianTest;
import org.jboss.arquillian.integration.test.lifecycle.api.ArquillianIntegrationTest;
import org.jboss.arquillian.integration.test.lifecycle.api.TestOutcomeRecorder;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junitpioneer.jupiter.cartesian.CartesianTest;

/**
 * Verifies that JUnit Pioneer's {@link CartesianTest} works with {@link RunAsClient @RunAsClient} tests: each
 * invocation of the Cartesian product gets its own Arquillian lifecycle (enrichment, {@code @BeforeEach} and
 * {@code @AfterEach}), the deployment is created only once and an invocation that fails an assumption is reported as
 * aborted while the others are reported as successful.
 */
@ArquillianIntegrationTest({
        @TraceStep(name = "deployment", runsWhere = CLIENT, order = 0),
        @TraceStep(name = "before_all", runsWhere = CLIENT, order = 1),
        // The Cartesian product of two ints and two strings is four invocations
        @TraceStep(name = "before_each", runsWhere = CLIENT, order = 2),
        @TraceStep(name = "cartesian_test", runsWhere = CLIENT, order = 3),
        @TraceStep(name = "after_each", runsWhere = CLIENT, order = 4),
        @TraceStep(name = "before_each", runsWhere = CLIENT, order = 5),
        @TraceStep(name = "cartesian_test", runsWhere = CLIENT, order = 6),
        @TraceStep(name = "after_each", runsWhere = CLIENT, order = 7),
        @TraceStep(name = "before_each", runsWhere = CLIENT, order = 8),
        @TraceStep(name = "cartesian_test", runsWhere = CLIENT, order = 9),
        @TraceStep(name = "after_each", runsWhere = CLIENT, order = 10),
        @TraceStep(name = "before_each", runsWhere = CLIENT, order = 11),
        @TraceStep(name = "cartesian_test", runsWhere = CLIENT, order = 12),
        @TraceStep(name = "after_each", runsWhere = CLIENT, order = 13),
        // The aborting Cartesian test is two invocations
        @TraceStep(name = "before_each", runsWhere = CLIENT, order = 14),
        @TraceStep(name = "aborting_cartesian_test", runsWhere = CLIENT, order = 15),
        @TraceStep(name = "after_each", runsWhere = CLIENT, order = 16),
        // Invocation 2 aborts before tracing anything itself
        @TraceStep(name = "before_each", runsWhere = CLIENT, order = 17),
        @TraceStep(name = "after_each", runsWhere = CLIENT, order = 18),
        @TraceStep(name = "after_all", runsWhere = CLIENT, order = 19),
})
@RunAsClient
@ExtendWith(TestOutcomeRecorder.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ClientSideCartesianTestTest extends AbstractCartesianTest {

    @ArquillianResource
    private URL url;

    @BeforeAll
    static void beforeAll() {
        appendToFile("before_all");
    }

    @BeforeEach
    void beforeEach() {
        Assertions.assertNotNull(url, "The URL should have been injected before each invocation");
        appendToFile("before_each");
    }

    @Order(1)
    @CartesianTest(name = "[{index}]")
    void cartesianTest(@CartesianTest.Values(ints = {1, 2}) int number,
            @CartesianTest.Values(strings = {"a", "b"}) String text) {
        appendToFile("cartesian_test");
        Assertions.assertNotNull(url, "The URL should have been injected into the instance of each invocation");
        Assertions.assertTrue(number == 1 || number == 2, () -> "Unexpected Cartesian value: " + number);
        Assertions.assertTrue("a".equals(text) || "b".equals(text), () -> "Unexpected Cartesian value: " + text);
    }

    @Order(2)
    @CartesianTest(name = "[{index}]")
    void abortingCartesianTest(@CartesianTest.Values(ints = {1, 2}) int number) {
        Assumptions.assumeTrue(number != 2, "Invocation 2 aborted");
        appendToFile("aborting_cartesian_test");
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
                    "cartesianTest [1]", SUCCESSFUL,
                    "cartesianTest [2]", SUCCESSFUL,
                    "cartesianTest [3]", SUCCESSFUL,
                    "cartesianTest [4]", SUCCESSFUL,
                    "abortingCartesianTest [1]", SUCCESSFUL,
                    "abortingCartesianTest [2]", ABORTED),
                    TestOutcomeRecorder.outcomes(ClientSideCartesianTestTest.class));
        }
    }
}
