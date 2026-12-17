package org.jboss.arquillian.junit5;

import static org.jboss.arquillian.junit5.JUnitJupiterTestClassLifecycleManager.findRunningManager;
import static org.jboss.arquillian.junit5.JUnitJupiterTestClassLifecycleManager.getManager;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import org.jboss.arquillian.junit5.extension.RunModeEvent;
import org.jboss.arquillian.test.spi.LifecycleMethodExecutor;
import org.jboss.arquillian.test.spi.TestMethodExecutor;
import org.jboss.arquillian.test.spi.TestResult;
import org.jboss.arquillian.test.spi.TestRunnerAdaptor;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.BeforeTestExecutionCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.InvocationInterceptor;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolutionException;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.api.extension.ReflectiveInvocationContext;
import org.opentest4j.TestAbortedException;

/**
 * Implements several JUnit Jupiter extension API interfaces to adapt JUnit Jupiter tests for Arquillian.
 *
 * @author Radoslav Husar
 */
public class ArquillianExtension implements BeforeAllCallback, AfterAllCallback, BeforeEachCallback, AfterEachCallback, BeforeTestExecutionCallback, InvocationInterceptor, ParameterResolver {
    public static final String RUNNING_INSIDE_ARQUILLIAN = "insideArquillian";

    private static final Predicate<ExtensionContext> IS_INSIDE_ARQUILLIAN = (context -> Boolean.parseBoolean(context.getConfigurationParameter(RUNNING_INSIDE_ARQUILLIAN)
        .orElse("false")));

    /**
     * Called before all tests in the test class are executed.
     *
     * <p>{@code @Nested} inner classes are skipped because the outer test class already fired
     * {@code BeforeClass}, which generated the deployment and activated the class-scoped context.
     * Firing it again for the inner class would create a separate, empty deployment scenario.</p>
     *
     * @param context the current extension context
     * @throws Exception if any error occurs
     */
    @Override
    public void beforeAll(ExtensionContext context) throws Exception {
        if (isNestedTestClass(context)) {
            return;
        }
        getManager(context).getAdaptor().beforeClass(
            context.getRequiredTestClass(),
            LifecycleMethodExecutor.NO_OP);
    }

    /**
     * Called after all tests in the test class have been executed.
     *
     * <p>{@code @Nested} inner classes are skipped because the outer test class handles
     * undeployment and class-scoped context cleanup in its own {@code AfterClass} event. So is a class whose
     * Arquillian initialization failed: there is nothing to undeploy, and the failure was already reported to
     * {@code beforeAll}.</p>
     *
     * @param context the current extension context
     * @throws Exception if any error occurs
     */
    @Override
    public void afterAll(ExtensionContext context) throws Exception {
        if (isNestedTestClass(context)) {
            return;
        }
        Optional<JUnitJupiterTestClassLifecycleManager> manager = findRunningManager(context);
        if (manager.isEmpty()) {
            return;
        }
        manager.get().getAdaptor().afterClass(
            context.getRequiredTestClass(),
            LifecycleMethodExecutor.NO_OP);
    }

    /**
     * Called before each test method is executed.
     *
     * @param context the current extension context
     * @throws Exception if any error occurs
     */
    @Override
    public void beforeEach(ExtensionContext context) throws Exception {
        // Get the adapter, test instance and method
        final TestRunnerAdaptor adapter = getManager(context)
            .getAdaptor();
        final Object instance = context.getRequiredTestInstance();
        final Method method = context.getRequiredTestMethod();
        final ContextStore contextStore = ContextStore.getContextStore(context);
        // Create a new parameter holder
        final MethodParameters methodParameters = contextStore.createMethodParameters();
        // Fired to set the MethodParameters on the producer
        adapter.fireCustomLifecycle(new MethodParameterProducerEvent(instance, method, methodParameters));
        // Core enriches only the innermost instance of a @Nested test; hand over the enclosing ones to be enriched too
        final List<Object> enclosingInstances = context.getRequiredTestInstances().getEnclosingInstances();
        if (!enclosingInstances.isEmpty()) {
            adapter.fireCustomLifecycle(new EnclosingInstancesProducerEvent(instance, method,
                    new EnclosingInstances(instance, enclosingInstances)));
        }
        // Before must be fired exactly once per test, regardless of the number of @BeforeEach methods. The executor
        // does not run them itself; it only records whether core decided they should run in this JVM (it is not
        // invoked e.g. on a DONT_EXECUTE decision). JUnit runs the @BeforeEach methods right after this callback
        // and the interceptors proceed or skip them based on this record.
        final AtomicBoolean executorInvoked = new AtomicBoolean(false);
        adapter.before(instance, method, () -> executorInvoked.set(true));
        contextStore.setLifecycleMethodsSkipped(!executorInvoked.get());
    }

    /**
     * Called after each test method has been executed.
     *
     * <p>Skipped, like {@link #afterAll(ExtensionContext)}, when Arquillian failed to initialize: nothing fired
     * {@code Before}, so nothing needs {@code After}.</p>
     *
     * @param context the current extension context
     * @throws Exception if any error occurs
     */
    @Override
    public void afterEach(ExtensionContext context) throws Exception {
        try {
            Optional<JUnitJupiterTestClassLifecycleManager> manager = findRunningManager(context);
            if (manager.isEmpty()) {
                return;
            }
            manager.get().getAdaptor().after(
                context.getRequiredTestInstance(),
                context.getRequiredTestMethod(),
                LifecycleMethodExecutor.NO_OP);
        } finally {
            ContextStore.getContextStore(context).removeMethodParameters();
        }
    }

    /**
     * Called before the execution of a test method (but after beforeEach).
     *
     * @param context the current extension context
     * @throws Exception if any error occurs
     */
    @Override
    public void beforeTestExecution(final ExtensionContext context) throws Exception {
        // Get the adapter, test instance and method
        final TestRunnerAdaptor adapter = getManager(context)
            .getAdaptor();
        final Object instance = context.getRequiredTestInstance();
        final Method method = context.getRequiredTestMethod();
        adapter.fireCustomLifecycle(new BeforeTestExecutionEvent(instance, method));
    }

    /**
     * Intercepts the execution of a test template method (e.g., @RepeatedTest, @ParameterizedTest).
     *
     * @param invocation the invocation to proceed or skip
     * @param invocationContext the reflective invocation context
     * @param extensionContext the current extension context
     * @throws Throwable if any error occurs
     */
    @Override
    public void interceptTestTemplateMethod(Invocation<Void> invocation, ReflectiveInvocationContext<Method> invocationContext, ExtensionContext extensionContext) throws Throwable {
        if (IS_INSIDE_ARQUILLIAN.test(extensionContext)) {
            // run inside arquillian
            invocation.proceed();
        } else {
            ContextStore contextStore = ContextStore.getContextStore(extensionContext);
            TestResult result = null;
            if (isRunAsClient(extensionContext)) {
                // Run as client
                result = interceptInvocation(invocation, extensionContext);
            } else {
                // Run as container (but only once)
                if (!contextStore.isRegisteredTemplate(invocationContext.getExecutable())) {
                    // The result must be registered however the container round trip ends. If it throws instead of
                    // returning a TestResult - a container that is not reachable, for instance - leaving the template
                    // unregistered would make every remaining invocation dispatch to the container all over again.
                    TestResult serverResult;
                    try {
                        serverResult = interceptInvocation(invocation, extensionContext);
                    } catch (Throwable t) {
                        contextStore.registerTemplateResultMapper(invocationContext.getExecutable(),
                            TestResult.failed(t));
                        throw t;
                    }
                    contextStore.registerTemplateResultMapper(invocationContext.getExecutable(), serverResult);
                } else {
                    invocation.skip();
                }
                result = contextStore.getTemplateResultMapper(invocationContext.getExecutable())
                        .resultFor(extensionContext.getUniqueId());
            }
            throwError(result);
        }
    }

    /**
     * Intercepts the execution of a test method.
     *
     * @param invocation the invocation to proceed or skip
     * @param invocationContext the reflective invocation context
     * @param extensionContext the current extension context
     * @throws Throwable if any error occurs
     */
    @Override
    public void interceptTestMethod(Invocation<Void> invocation, ReflectiveInvocationContext<Method> invocationContext, ExtensionContext extensionContext) throws Throwable {
        if (IS_INSIDE_ARQUILLIAN.test(extensionContext)) {
            invocation.proceed();
        } else {
            TestResult result = interceptInvocation(invocation, extensionContext);
            throwError(result);
        }
    }

    /**
     * Intercepts the execution of a @BeforeEach method.
     *
     * @param invocation the invocation to proceed or skip
     * @param invocationContext the reflective invocation context
     * @param extensionContext the current extension context
     * @throws Throwable if any error occurs
     */
    @Override
    public void interceptBeforeEachMethod(Invocation<Void> invocation, ReflectiveInvocationContext<Method> invocationContext, ExtensionContext extensionContext) throws Throwable {
        if ((IS_INSIDE_ARQUILLIAN.test(extensionContext) || isRunAsClient(extensionContext))
            && !ContextStore.getContextStore(extensionContext).isLifecycleMethodsSkipped()) {
            // The SPI before() was already fired from beforeEach(), so that the Before event is fired exactly once per
            // test. The invocation must still happen within the Arquillian contexts, e.g. so that a manual mode test
            // can start a container from a @BeforeEach method, which is what firing BeforeEachMethodEvent provides.
            final AtomicBoolean proceedInvoked = new AtomicBoolean(false);
            try {
                getManager(extensionContext).getAdaptor().fireCustomLifecycle(new BeforeEachMethodEvent(
                    extensionContext.getRequiredTestInstance(),
                    extensionContext.getRequiredTestMethod(),
                    () -> {
                        proceedInvoked.set(true);
                        invocation.proceed();
                    }));
            } catch (Throwable t) {
                // If the event failed before invoking the LifecycleMethodExecutor, the JUnit Jupiter invocation was
                // never consumed. Call skip() so JUnit does not generate "Chain of InvocationInterceptors never called
                // invocation".
                if (!proceedInvoked.get()) {
                    invocation.skip();
                }
                throw t;
            }
            // If the event did not invoke the LifecycleMethodExecutor, the invocation must still be consumed.
            if (!proceedInvoked.get()) {
                invocation.skip();
            }
        } else {
            invocation.skip();
        }
    }

    /**
     * Intercepts the execution of an @AfterEach method.
     *
     * @param invocation the invocation to proceed or skip
     * @param invocationContext the reflective invocation context
     * @param extensionContext the current extension context
     * @throws Throwable if any error occurs
     */
    @Override
    public void interceptAfterEachMethod(Invocation<Void> invocation, ReflectiveInvocationContext<Method> invocationContext, ExtensionContext extensionContext) throws Throwable {
        if ((IS_INSIDE_ARQUILLIAN.test(extensionContext) || isRunAsClient(extensionContext))
            && !ContextStore.getContextStore(extensionContext).isLifecycleMethodsSkipped()) {
            // The SPI after() is fired from afterEach(), so that the After event is fired exactly once per test.
            final AtomicBoolean proceedInvoked = new AtomicBoolean(false);
            try {
                getManager(extensionContext).getAdaptor().fireCustomLifecycle(new AfterEachMethodEvent(
                    extensionContext.getRequiredTestInstance(),
                    extensionContext.getRequiredTestMethod(),
                    () -> {
                        proceedInvoked.set(true);
                        invocation.proceed();
                    }));
            } catch (Throwable t) {
                if (!proceedInvoked.get()) {
                    invocation.skip();
                }
                throw t;
            }
            if (!proceedInvoked.get()) {
                invocation.skip();
            }
        } else {
            invocation.skip();
        }
    }

    /**
     * Intercepts the execution of a @BeforeAll method.
     *
     * @param invocation the invocation to proceed or skip
     * @param invocationContext the reflective invocation context
     * @param extensionContext the current extension context
     * @throws Throwable if any error occurs
     */
    @Override
    public void interceptBeforeAllMethod(Invocation<Void> invocation,
                                         ReflectiveInvocationContext<Method> invocationContext, ExtensionContext extensionContext) throws Throwable {
        if (IS_INSIDE_ARQUILLIAN.test(extensionContext)) {
            invocation.skip();
        } else {
            invocation.proceed();
        }
    }

    /**
     * Intercepts the execution of an @AfterAll method.
     *
     * @param invocation the invocation to proceed or skip
     * @param invocationContext the reflective invocation context
     * @param extensionContext the current extension context
     * @throws Throwable if any error occurs
     */
    @Override
    public void interceptAfterAllMethod(Invocation<Void> invocation,
                                        ReflectiveInvocationContext<Method> invocationContext, ExtensionContext extensionContext) throws Throwable {
        if (IS_INSIDE_ARQUILLIAN.test(extensionContext)) {
            invocation.skip();
        } else {
            invocation.proceed();
        }
    }

    /**
     * Intercepts the invocation of a test method, running it through the Arquillian TestRunnerAdaptor.
     *
     * @param invocation the reflective invocation context
     * @param extensionContext the current extension context
     * @throws Throwable if any error occurs
     */
    private TestResult interceptInvocation(Invocation<?> invocation, ExtensionContext extensionContext) throws Throwable {
        final AtomicBoolean proceedInvoked = new AtomicBoolean(false);
        TestRunnerAdaptor adaptor = getManager(extensionContext).getAdaptor();
        TestResult result = adaptor.test(new TestMethodExecutor() {
            @Override
            public String getMethodName() {
                return extensionContext.getRequiredTestMethod().getName();
            }

            @Override
            public Method getMethod() {
                return extensionContext.getRequiredTestMethod();
            }

            @Override
            public Object getInstance() {
                return extensionContext.getRequiredTestInstance();
            }

            @Override
            public void invoke(Object... parameters) throws Throwable {
                proceedInvoked.set(true);
                invocation.proceed();
            }
        });
        // Check if Invocation.proceed() was invoked. If it was, we don't need to execute any further. If it wasn't,
        // we will skip the rest of the interceptors as the interceptors should have been run in the container.
        if (!proceedInvoked.get()) {
            invocation.skip();
        }
        return result;
    }

    /**
     * Determines if the current test should be run as client.
     *
     * @param extensionContext the current extension context
     * @return true if the test should be run as client, false otherwise
     * @throws Exception if any error occurs
     */
    private boolean isRunAsClient(ExtensionContext extensionContext) throws Exception {
        RunModeEvent runModeEvent = new RunModeEvent(extensionContext.getRequiredTestInstance(), extensionContext.getRequiredTestMethod());
        final JUnitJupiterTestClassLifecycleManager manager = getManager(extensionContext);
        manager.getAdaptor().fireCustomLifecycle(runModeEvent);
        return runModeEvent.isRunAsClient();
    }

    /**
     * Determines if the given parameter is supported for injection.
     *
     * @param parameterContext the parameter context
     * @param extensionContext the current extension context
     * @return true if the parameter is supported, false otherwise
     * @throws ParameterResolutionException if parameter resolution fails
     */
    @Override
    public boolean supportsParameter(final ParameterContext parameterContext, final ExtensionContext extensionContext) throws ParameterResolutionException {
        try {
            // Get the parameter holder
            final MethodParameters holder = ContextStore.getContextStore(extensionContext).getMethodParameters();
            if (holder == null) {
                throw createParameterResolutionException(parameterContext, null);
            }
            return holder.get(parameterContext.getIndex()) != null;
        } catch (Exception e) {
            throw createParameterResolutionException(parameterContext, e);
        }
    }

    /**
     * Resolves the value for the given parameter.
     *
     * @param parameterContext the parameter context
     * @param extensionContext the current extension context
     * @return the resolved parameter value
     * @throws ParameterResolutionException if parameter resolution fails
     */
    @Override
    public Object resolveParameter(final ParameterContext parameterContext, final ExtensionContext extensionContext) throws ParameterResolutionException {
        try {
            // Get the parameter holder
            final MethodParameters holder = ContextStore.getContextStore(extensionContext).getMethodParameters();
            if (holder == null) {
                throw createParameterResolutionException(parameterContext, null);
            }
            return holder.get(parameterContext.getIndex());
        } catch (Exception e) {
            throw createParameterResolutionException(parameterContext, e);
        }
    }

    /**
     * Creates a ParameterResolutionException with a detailed message and optional cause.
     *
     * @param parameterContext the parameter context
     * @param cause the cause of the exception, may be null
     * @return a new ParameterResolutionException
     */
    private static ParameterResolutionException createParameterResolutionException(final ParameterContext parameterContext, final Throwable cause) {
        final String msg = String.format("Failed to resolve parameter %s", parameterContext.getParameter().getName());
        if (cause == null) {
            return new ParameterResolutionException(msg);
        }
        return new ParameterResolutionException(msg, cause);
    }

    private static void throwError(final TestResult result) throws Throwable {
        if (result == null || result.getStatus() == TestResult.Status.PASSED) {
            return;
        }
        if (result.getStatus() == TestResult.Status.SKIPPED) {
            // Only a TestAbortedException is reliably reported as aborted by JUnit, so wrap any other abort, such as
            // a JUnit 4 AssumptionViolatedException, in one
            final Throwable abort = collectedOfType(result.getThrowable(), Throwable.class).orElse(null);
            if (abort instanceof TestAbortedException) {
                throw abort;
            }
            if (abort != null) {
                throw new TestAbortedException(abort.getMessage(), abort);
            }
            throw new TestAbortedException(result.getDescription());
        }
        if (result.getStatus() == TestResult.Status.FAILED) {
            throw collectedOfType(result.getThrowable(), AssertionError.class).orElseGet(() -> {
                if (result.getThrowable() != null) {
                    return result.getThrowable();
                }
                return new AssertionError(result.getDescription());
            });
        }
        // We should not reach this, but it's a safeguard in case a new status is ever added and missed here
        throw new AssertionError(result.getDescription());
    }

    /**
     * Returns {@code true} if the test class in the given context is a JUnit Jupiter
     * {@link org.junit.jupiter.api.Nested} inner class. Nested classes share the deployment and lifecycle
     * of their enclosing test class, so Arquillian must not fire class-level events
     * ({@code BeforeClass}/{@code AfterClass}) for them independently.
     */
    private static boolean isNestedTestClass(ExtensionContext context) {
        return context.getRequiredTestClass().isAnnotationPresent(Nested.class);
    }

    /**
     * Unwraps the exception collected in the container from an {@link IdentifiedTestException}, but only when every
     * collected exception is of the given type. A mixed result, such as an aborted test whose {@code @AfterEach}
     * threw, keeps the wrapper so no information is lost.
     *
     * @param exception the throwable reported by the container, can be null
     * @param type the type every collected exception must have
     * @return the first collected exception of that type, the exception itself if it is not wrapped but of that type, or empty otherwise
     */
    private static Optional<Throwable> collectedOfType(Throwable exception, Class<? extends Throwable> type) {
        if (exception instanceof IdentifiedTestException) {
            IdentifiedTestException identified = (IdentifiedTestException) exception;
            Collection<Throwable> exceptions = identified.getCollectedExceptions().values();
            if (exceptions.stream().allMatch(type::isInstance)) {
                return exceptions.stream().findFirst();
            }
        }
        if (type.isInstance(exception)) {
            return Optional.of(exception);
        }
        return Optional.empty();
    }
}
