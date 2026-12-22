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
package org.jboss.arquillian.junit5.container;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jboss.arquillian.junit5.IdentifiedTestException;
import org.jboss.arquillian.junit5.container.fixtures.ClassWithArquillianExtensionAndRetryingTest;
import org.jboss.arquillian.junit5.container.fixtures.ClassWithRetryingTest;
import org.jboss.arquillian.junit5.container.fixtures.ClassWithRetryingTestAndFailingAfterEach;
import org.jboss.arquillian.junit5.container.fixtures.ClassWithRetryingTestAndFailingBeforeEach;
import org.jboss.arquillian.junit5.container.fixtures.ClassWithRetryingTestOnSpecificExceptions;
import org.jboss.arquillian.junit5.extension.RunModeEvent;
import org.jboss.arquillian.test.spi.TestMethodExecutor;
import org.jboss.arquillian.test.spi.TestResult;
import org.jboss.arquillian.test.spi.TestRunnerAdaptor;
import org.jboss.arquillian.test.spi.event.suite.TestLifecycleEvent;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.platform.launcher.listeners.TestExecutionSummary;
import org.opentest4j.MultipleFailuresError;
import org.opentest4j.TestAbortedException;

/**
 * Pins how a JUnit Pioneer {@code @RetryingTest} is reported: what the container collects for the individual attempts,
 * and what the client makes of it once the whole template has run in the container.
 */
public class JUnitJupiterRetryingTestCase extends JUnitTestBaseClass {

    @Test
    public void shouldCollectEveryAttemptWhenTheRetriesRunInTheContainer() {
        Class<?> fixture = ClassWithRetryingTest.class;

        TestResult result = new JUnitJupiterTestRunner().execute(fixture, "alwaysFails");

        // Pioneer aborts every attempt it is going to retry and only fails the last one, so the container reports a
        // failure that carries one entry per attempt
        Assertions.assertEquals(TestResult.Status.FAILED, result.getStatus());
        Map<String, Throwable> collected = collectedExceptions(result);
        Assertions.assertEquals(Set.of(invocation(fixture, 1), invocation(fixture, 2), invocation(fixture, 3)),
                collected.keySet());
        Assertions.assertInstanceOf(TestAbortedException.class, collected.get(invocation(fixture, 1)));
        Assertions.assertInstanceOf(TestAbortedException.class, collected.get(invocation(fixture, 2)));
        Assertions.assertInstanceOf(MultipleFailuresError.class, collected.get(invocation(fixture, 3)));
    }

    @Test
    public void shouldAbortEveryRetriedAttemptAndFailTheLastOneOnTheClient() throws Exception {
        // given the attempts run on the client, one Arquillian round trip per attempt
        TestRunnerAdaptor adaptor = mock(TestRunnerAdaptor.class);
        executeAllLifeCycles(adaptor);

        // when
        TestExecutionSummary result = run(adaptor, ClassWithArquillianExtensionAndRetryingTest.class);

        // then the two retried attempts are aborted and the last one fails
        Assertions.assertEquals(2, result.getTestsAbortedCount());
        Assertions.assertEquals(1, result.getTestsFailedCount());
        Assertions.assertEquals(0, result.getTestsSucceededCount());
    }

    /**
     * {@link Disabled @Disabled} because it currently fails, documenting
     * <a href="https://github.com/arquillian/arquillian-core/issues/956">arquillian/arquillian-core#956</a>: today the
     * client reports 1 aborted and 0 failed, because it receives attempt 1 as an abort and Pioneer's retrier stops
     * there.
     */
    @Test
    @Disabled("The client collapses an in-container @RetryingTest to its first attempt, "
            + "see https://github.com/arquillian/arquillian-core/issues/956")
    public void shouldReportTheSameOutcomesWhenTheRetriesRunInTheContainer() throws Exception {
        // given the whole template ran in the container, which collected an abort per retried attempt and a failure
        // for the last one, the same shape shouldCollectEveryAttemptWhenTheRetriesRunInTheContainer observed for
        // ClassWithRetryingTest
        TestRunnerAdaptor adaptor = mock(TestRunnerAdaptor.class);
        executeInContainer(adaptor);
        Class<?> fixture = ClassWithArquillianExtensionAndRetryingTest.class;
        doAnswer(invocation -> TestResult.failed(new IdentifiedTestException(Map.of(
                invocation(fixture, 1),
                new TestAbortedException("Test execution #1 (of up to 3) failed ~> will retry in 0 ms..."),
                invocation(fixture, 2),
                new TestAbortedException("Test execution #2 (of up to 3) failed ~> will retry in 0 ms..."),
                invocation(fixture, 3),
                new MultipleFailuresError("Test execution #3 (of up to 3 with at least 1 successes) failed",
                        List.of(new AssertionError("Always fails")))))))
                .when(adaptor).test(any(TestMethodExecutor.class));

        // when
        TestExecutionSummary result = run(adaptor, fixture);

        // then the client must report the same outcomes as it does for the client side run, off a single round trip
        Assertions.assertEquals(2, result.getTestsAbortedCount());
        Assertions.assertEquals(1, result.getTestsFailedCount());
        Assertions.assertEquals(0, result.getTestsSucceededCount());
        // The counts alone do not say which attempt got which outcome, so pin the failure to the last attempt and to
        // the exception the container collected for it. The summary exposes no identity for the aborted attempts,
        // only their count, so those stay pinned by the count above.
        Assertions.assertEquals(1, result.getFailures().size());
        TestExecutionSummary.Failure failure = result.getFailures().get(0);
        Assertions.assertEquals("[3]", failure.getTestIdentifier().getDisplayName());
        Assertions.assertTrue(failure.getException().getMessage().contains("Test execution #3"),
                "Attempt 3: expected the failure of the last attempt, but was: "
                        + failure.getException().getMessage());
        Assertions.assertTrue(failure.getException().getMessage().contains("Always fails"),
                "Attempt 3: expected the assertion error of the test body, but was: "
                        + failure.getException().getMessage());
        verify(adaptor, times(1)).test(any(TestMethodExecutor.class));
    }

    @Test
    public void shouldNotRetryWhenBeforeEachFails() throws Exception {
        // given a @BeforeEach that always fails
        TestRunnerAdaptor adaptor = mock(TestRunnerAdaptor.class);
        executeAllLifeCycles(adaptor);

        // when
        TestExecutionSummary result = run(adaptor, ClassWithRetryingTestAndFailingBeforeEach.class);

        // then there is a single invocation, reported failed: Pioneer's retrier only handles test execution
        // exceptions, so it never sees the failure and does not retry
        Assertions.assertEquals(0, result.getTestsAbortedCount());
        Assertions.assertEquals(1, result.getTestsFailedCount());
        Assertions.assertEquals(0, result.getTestsSucceededCount());
    }

    @Test
    public void shouldNotRetryWhenTheExceptionIsNotListed() throws Exception {
        // given a @RetryingTest that is retried only on an IllegalStateException but fails with an AssertionError
        TestRunnerAdaptor adaptor = mock(TestRunnerAdaptor.class);
        executeAllLifeCycles(adaptor);

        // when
        TestExecutionSummary result = run(adaptor, ClassWithRetryingTestOnSpecificExceptions.class);

        // then there is a single invocation, reported failed: the retrier rethrows an exception of an unlisted type
        // unchanged instead of turning it into an abort, and stops retrying
        Assertions.assertEquals(0, result.getTestsAbortedCount());
        Assertions.assertEquals(1, result.getTestsFailedCount());
        Assertions.assertEquals(0, result.getTestsSucceededCount());
    }

    @Test
    public void shouldFailTheAttemptWhenAfterEachFailsAfterARetriedFailure() throws Exception {
        ClassWithRetryingTestAndFailingAfterEach.ATTEMPTS.set(0);

        // given a first attempt that fails in the test method and again in @AfterEach
        TestRunnerAdaptor adaptor = mock(TestRunnerAdaptor.class);
        executeAllLifeCycles(adaptor);

        // when
        TestExecutionSummary result = run(adaptor, ClassWithRetryingTestAndFailingAfterEach.class);

        // then the first attempt is reported failed rather than aborted: the ThrowableCollector promotes the
        // @AfterEach failure over the abort the retrier threw, so the failure is not hidden
        Assertions.assertEquals(0, result.getTestsAbortedCount());
        Assertions.assertEquals(1, result.getTestsFailedCount());
        Assertions.assertEquals(1, result.getTestsSucceededCount());
    }

    private static Map<String, Throwable> collectedExceptions(TestResult result) {
        Assertions.assertInstanceOf(IdentifiedTestException.class, result.getThrowable());
        return ((IdentifiedTestException) result.getThrowable()).getCollectedExceptions();
    }

    private static String invocation(Class<?> fixture, int index) {
        return "[engine:junit-jupiter]/[class:" + fixture.getName() + "]"
                + "/[test-template:alwaysFails()]/[test-template-invocation:#" + index + "]";
    }

    /**
     * Stubs only the run mode, so that the test runs in the container and the adaptor's {@code test} stub stands in for
     * the whole container round trip.
     */
    private static void executeInContainer(TestRunnerAdaptor adaptor) throws Exception {
        doAnswer(invocation -> {
            TestLifecycleEvent event = invocation.getArgument(0);
            if (event instanceof RunModeEvent) {
                ((RunModeEvent) event).setRunAsClient(false);
            }
            return null;
        }).when(adaptor).fireCustomLifecycle(any(TestLifecycleEvent.class));
    }
}
