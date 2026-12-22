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

import java.net.URL;

import org.jboss.arquillian.container.test.api.RunAsClient;
import org.jboss.arquillian.integration.test.common.lifecycle.TraceStep;
import org.jboss.arquillian.integration.test.lifecycle.api.AbstractEnvironmentVariableTest;
import org.jboss.arquillian.integration.test.lifecycle.api.ArquillianIntegrationTest;
import org.jboss.arquillian.integration.test.lifecycle.api.ContainerJvmState;
import org.jboss.arquillian.integration.test.lifecycle.api.JvmStateResource;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junitpioneer.jupiter.SetEnvironmentVariable;

/**
 * Verifies that JUnit Pioneer's {@link SetEnvironmentVariable} works with {@link RunAsClient @RunAsClient} tests: the
 * variable is set in the JVM that runs the test body and is restored once that test has finished.
 * Since no part of such a test executes in the container, the variable must not appear there either, which the last
 * test pins by asking the deployment while the client still holds the variable.
 */
@ArquillianIntegrationTest({
        @TraceStep(name = "deployment", runsWhere = CLIENT, order = 0),
        @TraceStep(name = "before_all", runsWhere = CLIENT, order = 1),
        @TraceStep(name = "before_each", runsWhere = CLIENT, order = 2),
        @TraceStep(name = "environment_variable_test", runsWhere = CLIENT, order = 3),
        @TraceStep(name = "after_each", runsWhere = CLIENT, order = 4),
        @TraceStep(name = "before_each", runsWhere = CLIENT, order = 5),
        @TraceStep(name = "environment_variable_restored_test", runsWhere = CLIENT, order = 6),
        @TraceStep(name = "after_each", runsWhere = CLIENT, order = 7),
        @TraceStep(name = "before_each", runsWhere = CLIENT, order = 8),
        @TraceStep(name = "environment_variable_container_test", runsWhere = CLIENT, order = 9),
        @TraceStep(name = "after_each", runsWhere = CLIENT, order = 10),
        @TraceStep(name = "after_all", runsWhere = CLIENT, order = 11),
})
@RunAsClient
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ClientSideEnvironmentVariableTest extends AbstractEnvironmentVariableTest {

    @ArquillianResource
    private URL url;

    @BeforeAll
    static void beforeAll() {
        appendToFile("before_all");
    }

    @BeforeEach
    void beforeEach() {
        Assertions.assertNotNull(url, "The URL should have been injected before each test");
        appendToFile("before_each");
    }

    @Order(1)
    @Test
    @SetEnvironmentVariable(key = VARIABLE_KEY, value = VALUE)
    void environmentVariableIsSetWhereTheTestRuns() {
        appendToFile("environment_variable_test");
        Assertions.assertEquals(VALUE, System.getenv(VARIABLE_KEY));
    }

    @Order(2)
    @Test
    void environmentVariableIsRestoredAfterwards() {
        appendToFile("environment_variable_restored_test");
        Assertions.assertNull(System.getenv(VARIABLE_KEY));
    }

    @Order(3)
    @Test
    @SetEnvironmentVariable(key = VARIABLE_KEY, value = VALUE)
    void environmentVariableDoesNotReachTheContainer() {
        appendToFile("environment_variable_container_test");
        Assertions.assertEquals(VALUE, System.getenv(VARIABLE_KEY),
                "The client JVM runs the test body, so it must see the variable");
        // Nothing of this test runs in the container, so Pioneer never executes there and the deployment, which is
        // asked over HTTP while the client still holds the variable, must report it as absent
        Assertions.assertEquals(JvmStateResource.ABSENT, ContainerJvmState.environmentVariable(url, VARIABLE_KEY),
                "Pioneer must not have set the variable in the container JVM");
    }

    @AfterEach
    void afterEach() {
        appendToFile("after_each");
    }

    @AfterAll
    static void afterAll() {
        appendToFile("after_all");
    }
}
