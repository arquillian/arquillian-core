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
package org.jboss.arquillian.integration.test.lifecycle.api;

import static org.jboss.arquillian.integration.test.lifecycle.api.FileWriterExtension.appendToFile;

import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.integration.test.common.app.RestActivator;
import org.jboss.arquillian.integration.test.common.lifecycle.RunsWhere;
import org.jboss.arquillian.integration.test.common.lifecycle.TraceFileManager;
import org.jboss.arquillian.integration.test.common.lifecycle.TraceStep;
import org.jboss.arquillian.integration.test.common.lifecycle.TraceValidator;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junitpioneer.jupiter.SetEnvironmentVariable;

/**
 * Base class for lifecycle tests of JUnit Pioneer's {@link SetEnvironmentVariable}.
 * <p>
 * The annotation mutates the state of a JVM, so the question an in-container test answers is which JVM it mutates:
 * the one running the test body, or the client that drives it.
 * Pioneer has no API for this, so it writes to the environment map of {@code java.lang.ProcessEnvironment} by
 * reflection, which a modern JDK strongly encapsulates: the client JVM therefore needs
 * {@code --add-opens java.base/java.lang=ALL-UNNAMED} and {@code --add-opens java.base/java.util=ALL-UNNAMED},
 * which this module's Surefire configuration passes.
 * The container JVM needs no such configuration, because the managed containers already start the server with both
 * of those opens.
 * <p>
 * The deployment is a web archive, so that the deployment URL can be injected, and it bundles JUnit Pioneer, which
 * must be present in the container for the extension to run there.
 * It also carries {@link JvmStateResource}, so that a test whose body never reaches the container can still assert
 * what the container sees.
 */
public abstract class AbstractEnvironmentVariableTest {

    protected static final String VARIABLE_KEY = "ARQUILLIAN_PIONEER_VARIABLE";
    protected static final String VALUE = "set-by-pioneer";

    @Deployment
    protected static WebArchive deploy() {
        appendToFile("deployment");
        return ShrinkWrap.create(WebArchive.class, "environment-variable.war")
                .addClasses(AbstractEnvironmentVariableTest.class, FileWriterExtension.class,
                        ArquillianIntegrationTest.class,
                        TraceStep.class, RunsWhere.class,
                        TraceFileManager.class, TraceValidator.class)
                // Lets a @RunAsClient test ask the container which variables the container itself has
                .addClasses(RestActivator.class, JvmStateResource.class)
                // JUnit Pioneer is not part of the JUnit Jupiter archive Arquillian appends to the deployment
                .addPackages(true, "org.junitpioneer.jupiter", "org.junitpioneer.internal")
                .addAsResource(new StringAsset(TraceFileManager.getTmpFilePath().toString()),
                        TraceFileManager.TMP_FILE_ASSET_NAME);
    }
}
