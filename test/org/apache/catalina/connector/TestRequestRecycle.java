/*
 *  Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  See the NOTICE file distributed with
 *  this work for additional information regarding copyright ownership.
 *  The ASF licenses this file to You under the Apache License, Version 2.0
 *  (the "License"); you may not use this file except in compliance with
 *  the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package org.apache.catalina.connector;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import javax.servlet.http.Part;

import org.junit.Assert;
import org.junit.Test;

/**
 * Recycling a request must complete even if cleaning up one of its components
 * fails.
 */
public class TestRequestRecycle {

    @Test
    public void testRecycleWithFailingPartDelete() {
        Request request = new Request(new Connector());
        request.setCoyoteRequest(new org.apache.coyote.Request());

        FailingPart part1 = new FailingPart();
        FailingPart part2 = new FailingPart();
        List<Part> parts = new ArrayList<>();
        parts.add(part1);
        parts.add(part2);
        request.parts = parts;
        request.setAttribute("test", "value");

        request.recycle();

        // Every part must have been deleted and the rest of the request
        // recycled
        Assert.assertTrue(part1.deleteCalled);
        Assert.assertTrue(part2.deleteCalled);
        Assert.assertNull(request.parts);
        Assert.assertNull(request.getAttribute("test"));
    }


    private static class FailingPart implements Part {

        private boolean deleteCalled = false;

        @Override
        public InputStream getInputStream() throws IOException {
            return null;
        }

        @Override
        public String getContentType() {
            return null;
        }

        @Override
        public String getName() {
            return "failing";
        }

        @Override
        public String getSubmittedFileName() {
            return null;
        }

        @Override
        public long getSize() {
            return 0;
        }

        @Override
        public void write(String fileName) throws IOException {
            // NO-OP
        }

        @Override
        public void delete() throws IOException {
            deleteCalled = true;
            throw new IllegalStateException("Simulated failure");
        }

        @Override
        public String getHeader(String name) {
            return null;
        }

        @Override
        public Collection<String> getHeaders(String name) {
            return Collections.emptyList();
        }

        @Override
        public Collection<String> getHeaderNames() {
            return Collections.emptyList();
        }
    }
}
