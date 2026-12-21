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
import org.jboss.arquillian.integration.test.common.lifecycle.RunsWhere;
import org.jboss.arquillian.integration.test.common.lifecycle.TraceFileManager;
import org.jboss.arquillian.integration.test.common.lifecycle.TraceStep;
import org.jboss.arquillian.integration.test.common.lifecycle.TraceValidator;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junitpioneer.jupiter.cartesian.CartesianTest;

/**
 * Base class for lifecycle tests of JUnit Pioneer's {@link CartesianTest}.
 * <p>
 * The deployment is a web archive, so that the deployment URL can be injected, and it bundles JUnit Pioneer, which
 * must be present in the container for the invocations of the Cartesian product to run there.
 * Creating the deployment is traced, so that the tests can verify that the deployment is created only once per test
 * class, regardless of the number of invocations.
 */
public abstract class AbstractCartesianTest {

    @Deployment
    protected static WebArchive deploy() {
        appendToFile("deployment");
        return ShrinkWrap.create(WebArchive.class, "cartesian.war")
                .addClasses(AbstractCartesianTest.class, FileWriterExtension.class,
                        ArquillianIntegrationTest.class, TestOutcomeRecorder.class, TestOutcomeRecorder.Outcome.class,
                        TraceStep.class, RunsWhere.class,
                        TraceFileManager.class, TraceValidator.class)
                // JUnit Pioneer is not part of the JUnit Jupiter archive Arquillian appends to the deployment
                .addPackages(true, "org.junitpioneer.jupiter", "org.junitpioneer.internal")
                .addAsResource(new StringAsset(TraceFileManager.getTmpFilePath().toString()),
                        TraceFileManager.TMP_FILE_ASSET_NAME);
    }
}
