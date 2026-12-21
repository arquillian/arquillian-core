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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.jboss.arquillian.integration.test.common.TestEnvironment;

/**
 * Asks a deployment what the container JVM sees, by calling {@link JvmStateResource} over HTTP.
 * <p>
 * This runs on the client, so it is the only way for a test whose body never reaches the container to make an
 * assertion about the container's state.
 */
public final class ContainerJvmState {

    private ContainerJvmState() {
    }

    /**
     * Returns the value of the environment variable in the container JVM, or {@link JvmStateResource#ABSENT} if the
     * container has no such variable.
     *
     * @param deploymentUrl the injected deployment URL
     * @param name          the name of the environment variable
     *
     * @return the value in the container, or {@link JvmStateResource#ABSENT}
     */
    public static String environmentVariable(URL deploymentUrl, String name) {
        return read(deploymentUrl, "environment-variable", name);
    }

    /**
     * Returns the value of the system property in the container JVM, or {@link JvmStateResource#ABSENT} if the
     * container has no such property.
     *
     * @param deploymentUrl the injected deployment URL
     * @param name          the name of the system property
     *
     * @return the value in the container, or {@link JvmStateResource#ABSENT}
     */
    public static String systemProperty(URL deploymentUrl, String name) {
        return read(deploymentUrl, "system-property", name);
    }

    private static String read(URL deploymentUrl, String kind, String name) {
        URI uri = URI.create(deploymentUrl.toExternalForm().replaceFirst("/$", "")
                + TestEnvironment.REST_PATH + "/jvm-state/" + kind + "/" + name);
        HttpRequest request = HttpRequest.newBuilder().uri(uri).GET().build();
        try {
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException(
                        "Expected 200 from " + uri + " but got " + response.statusCode() + ": " + response.body());
            }
            return response.body();
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to read the container state from " + uri, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while reading the container state from " + uri, ex);
        }
    }
}
