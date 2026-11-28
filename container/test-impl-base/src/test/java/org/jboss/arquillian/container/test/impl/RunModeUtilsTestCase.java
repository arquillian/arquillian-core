/*
 * JBoss, Home of Professional Open Source
 * Copyright 2026 Red Hat Inc. and/or its affiliates and other contributors
 * as indicated by the @authors tag. All rights reserved.
 * See the copyright.txt in the distribution for a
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
package org.jboss.arquillian.container.test.impl;

import java.util.logging.Handler;
import java.util.logging.Logger;
import org.jboss.arquillian.container.spi.client.deployment.DeploymentDescription;
import org.jboss.arquillian.container.spi.client.deployment.DeploymentScenario;
import org.jboss.arquillian.container.test.api.RunAsClient;
import org.jboss.arquillian.test.spi.event.suite.TestEvent;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.verification.VerificationMode;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

public class RunModeUtilsTestCase {
    private final Logger logger = Logger.getLogger(RunModeUtils.class.getName());
    private final Handler handler = mock(Handler.class);

    @Before
    public void captureLog() {
        logger.addHandler(handler);
    }

    @After
    public void releaseLog() {
        logger.removeHandler(handler);
    }

    @Test
    public void shouldWarnIfDefaultDeploymentIsAmbiguous() throws Exception {
        verifyAmbiguousWarning("inContainer", times(1));
    }

    @Test
    public void shouldNotWarnIfMethodRunsAsClient() throws Exception {
        verifyAmbiguousWarning("asClient", never());
    }

    private void verifyAmbiguousWarning(String method, VerificationMode mode) throws Exception {
        DeploymentScenario scenario = new DeploymentScenario();
        scenario.addDeployment(new DeploymentDescription("a", ShrinkWrap.create(JavaArchive.class, "a.jar")));
        scenario.addDeployment(new DeploymentDescription("b", ShrinkWrap.create(JavaArchive.class, "b.jar")));

        RunModeUtils.isRunAsClientAndCheck(null, scenario,
            new TestEvent(this, getClass().getDeclaredMethod(method)));

        // The logger is shared by the whole JVM, so ignore warnings of tests running in parallel
        verify(handler, mode).publish(argThat(log ->
            log.getMessage().contains(getClass().getCanonicalName() + "#" + method)));
    }

    @SuppressWarnings("unused")
    private void inContainer() {
    }

    @RunAsClient
    @SuppressWarnings("unused")
    private void asClient() {
    }
}
