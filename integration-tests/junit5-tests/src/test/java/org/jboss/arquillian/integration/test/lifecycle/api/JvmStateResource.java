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

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

/**
 * Reports the environment variables and system properties of the JVM it runs in.
 * <p>
 * Deployed with the lifecycle tests that mutate JVM state, so that a test whose body runs on the client can ask the
 * container what the container sees instead of only what the client sees. The client side of this is
 * {@link ContainerJvmState}.
 */
@Path("jvm-state")
public class JvmStateResource {

    /**
     * Returned in place of the value when the JVM has no such environment variable or system property.
     */
    public static final String ABSENT = "<absent>";

    @GET
    @Path("environment-variable/{name}")
    public String environmentVariable(@PathParam("name") String name) {
        return orAbsent(System.getenv(name));
    }

    @GET
    @Path("system-property/{name}")
    public String systemProperty(@PathParam("name") String name) {
        return orAbsent(System.getProperty(name));
    }

    private static String orAbsent(String value) {
        return value == null ? ABSENT : value;
    }
}
