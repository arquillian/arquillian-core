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
import org.junitpioneer.jupiter.SetSystemProperty;

/**
 * Base class for lifecycle tests of JUnit Pioneer's {@link SetSystemProperty}.
 * <p>
 * The annotation mutates the state of a JVM, so the question an in-container test answers is which JVM it mutates:
 * the one running the test body, or the client that drives it.
 * <p>
 * The deployment is a web archive, so that the deployment URL can be injected, and it bundles JUnit Pioneer, which
 * must be present in the container for the extension to run there.
 * It also carries {@link JvmStateResource}, so that a test whose body never reaches the container can still assert
 * what the container sees.
 */
public abstract class AbstractSystemPropertyTest {

    protected static final String PROPERTY_KEY = "arquillian.pioneer.property";
    protected static final String VALUE = "set-by-pioneer";

    @Deployment
    protected static WebArchive deploy() {
        appendToFile("deployment");
        return ShrinkWrap.create(WebArchive.class, "system-property.war")
                .addClasses(AbstractSystemPropertyTest.class, FileWriterExtension.class,
                        ArquillianIntegrationTest.class,
                        TraceStep.class, RunsWhere.class,
                        TraceFileManager.class, TraceValidator.class)
                // Lets a @RunAsClient test ask the container which properties the container itself has
                .addClasses(RestActivator.class, JvmStateResource.class)
                // JUnit Pioneer is not part of the JUnit Jupiter archive Arquillian appends to the deployment
                .addPackages(true, "org.junitpioneer.jupiter", "org.junitpioneer.internal")
                .addAsResource(new StringAsset(TraceFileManager.getTmpFilePath().toString()),
                        TraceFileManager.TMP_FILE_ASSET_NAME);
    }
}
