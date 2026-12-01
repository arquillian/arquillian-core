package org.jboss.arquillian.junit5.container;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.jboss.arquillian.junit5.ArquillianExtension;
import org.jboss.arquillian.junit5.IdentifiedTestException;
import org.jboss.arquillian.container.test.spi.TestRunner;
import org.jboss.arquillian.test.spi.TestResult;
import org.junit.jupiter.engine.descriptor.MethodBasedTestDescriptor;
import org.junit.platform.commons.JUnitException;
import org.junit.platform.engine.FilterResult;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.LauncherDiscoveryRequest;
import org.junit.platform.launcher.PostDiscoveryFilter;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.TestPlan;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.opentest4j.TestAbortedException;

/**
 * An Arquillian TestRunner implementation for JUnit Jupiter.
 */
public class JUnitJupiterTestRunner implements TestRunner {

    @Override
    public TestResult execute(Class<?> testClass, String methodName) {
        TestResult testResult;
        ArquillianTestMethodExecutionListener listener = new ArquillianTestMethodExecutionListener();
        try {
            final AtomicInteger matchCounter = new AtomicInteger(0);
            Launcher launcher = LauncherFactory.create();
            launcher.registerTestExecutionListeners(listener);
            LauncherDiscoveryRequest request = LauncherDiscoveryRequestBuilder.request()
                    .selectors(DiscoverySelectors.selectClass(testClass))
                    .configurationParameter(ArquillianExtension.RUNNING_INSIDE_ARQUILLIAN, "true")
                    .filters((PostDiscoveryFilter) object -> {
                        if (object instanceof MethodBasedTestDescriptor) {
                            MethodBasedTestDescriptor descriptor = (MethodBasedTestDescriptor) object;
                            Method m = descriptor.getTestMethod();
                            // Selecting a class also selects its @Nested classes, whose methods may share the name
                            if (m.getName().equals(methodName) && descriptor.getTestClass() == testClass) {
                                matchCounter.incrementAndGet();
                                return FilterResult.included("Matched method name");
                            }
                        }
                        return FilterResult.excluded("Not matched");
                    })
                    .build();
            TestPlan plan = launcher.discover(request);

            if (matchCounter.get() > 1) {
                throw new JUnitException("Method name must be unique");
            }
            if (plan.containsTests()) {
                launcher.execute(request);
                testResult = listener.getTestResult();
            } else {
                throw new JUnitException("No test method found");
            }
        } catch (Throwable t) {
            testResult = TestResult.failed(t);
        }
        testResult.setEnd(System.currentTimeMillis());
        return testResult;
    }

    private static class ArquillianTestMethodExecutionListener implements TestExecutionListener {
        // Map of test identifier to exception, in the order the tests finished
        private final Map<String, Throwable> exceptions = new LinkedHashMap<>();
        // Identifiers of the tests JUnit reported as skipped or aborted rather than failed
        private final Set<String> aborted = new HashSet<>();
        // The test execution failure or a general error if the test result has no exception but is not successful
        private Throwable fatalError;
        // Whether any container failed, as opposed to being aborted
        private boolean containerFailed;

        // The callbacks are synchronized since they may arrive concurrently when the deployment enables parallel
        // execution, e.g. for the invocations of a parameterized or repeated test
        @Override
        public synchronized void executionSkipped(TestIdentifier testIdentifier, String reason) {
            exceptions.put(testIdentifier.getUniqueId(), new TestAbortedException(reason));
            aborted.add(testIdentifier.getUniqueId());
        }

        @Override
        public synchronized void executionFinished(TestIdentifier testIdentifier,
                                                   TestExecutionResult testExecutionResult) {
            TestExecutionResult.Status status = testExecutionResult.getStatus();

            if (!testIdentifier.isTest()) {
                if (status != TestExecutionResult.Status.SUCCESSFUL) {
                    Throwable throwable = testExecutionResult.getThrowable().orElseGet(() -> new Exception("Failed"));
                    if (status == TestExecutionResult.Status.FAILED) {
                        // A failure always takes precedence over an earlier abort
                        fatalError = throwable;
                        containerFailed = true;
                    } else if (!containerFailed) {
                        // A later abort must not replace an earlier failure, or the client would report it as aborted
                        fatalError = throwable;
                    }
                }
                return;
            }
            switch (status) {
                case FAILED:
                    exceptions.put(
                            testIdentifier.getUniqueId(),
                            testExecutionResult.getThrowable().orElseGet(() -> new Exception("Failed"))
                    );
                    break;
                case ABORTED:
                    exceptions.put(
                            testIdentifier.getUniqueId(),
                            testExecutionResult.getThrowable().orElseGet(() -> new TestAbortedException("Aborted"))
                    );
                    aborted.add(testIdentifier.getUniqueId());
                    break;
                case SUCCESSFUL:
                  break;
            }
        }

        private synchronized TestResult getTestResult() {
            // An aborted test, e.g. a failed assumption or a @Disabled method, is only reported as skipped if
            // nothing else went wrong. An abort combined with a failure elsewhere in the lifecycle, such as an
            // @AfterEach that threw, is reported by JUnit as a failure and remains one.
            boolean allAborted = aborted.containsAll(exceptions.keySet());
            if (fatalError != null) {
                return !containerFailed && allAborted ? TestResult.skipped(fatalError) : TestResult.failed(fatalError);
            }
            if (exceptions.isEmpty()) {
                return TestResult.passed();
            }
            IdentifiedTestException exception = new IdentifiedTestException(exceptions);
            return allAborted ? TestResult.skipped(exception) : TestResult.failed(exception);
        }
    }

}
