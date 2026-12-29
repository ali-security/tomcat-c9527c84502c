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
package org.apache.catalina.servlets;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import javax.servlet.http.HttpServletResponse;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;

import org.apache.catalina.Context;
import org.apache.catalina.Wrapper;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.startup.TomcatBaseTest;
import org.apache.tomcat.util.buf.ByteChunk;
import org.apache.tomcat.util.compat.JrePlatform;
import org.apache.tomcat.util.descriptor.web.SecurityCollection;
import org.apache.tomcat.util.descriptor.web.SecurityConstraint;

/*
 * The CGI servlet must only execute a script when the requested path is an
 * exact (case sensitive) match for the script. Otherwise, on a case
 * insensitive file system, a request for a case variant of the script name
 * bypasses any security constraint mapped to the script.
 *
 * On case sensitive file systems the case variant is emulated with a symbolic
 * link that, like the case variant on a case insensitive file system, resolves
 * to the same file as the script.
 */
public class TestCGIServletCaseSensitivity extends TomcatBaseTest {

    private static final String MARKER = "CGI-SCRIPT-EXECUTED";


    @Test
    public void testPathMappingWithPrefix() throws Exception {
        doTest("/cgi-bin/*", "WEB-INF/cgi", "WEB-INF/cgi", "/cgi-bin");
    }


    @Test
    public void testExtensionMapping() throws Exception {
        doTest("*.sh", null, "scripts", "/scripts");
    }


    @Test
    public void testExtensionMappingWithPrefix() throws Exception {
        doTest("*.sh", "WEB-INF/cgi", "WEB-INF/cgi/scripts", "/scripts");
    }


    private void doTest(String mapping, String cgiPathPrefix, String scriptDir, String uriDir) throws Exception {
        Assume.assumeFalse("The test uses a shell script", JrePlatform.IS_WINDOWS);

        File docBase = new File(getTemporaryDirectory(), "cgi-case-sensitivity");
        addDeleteOnTearDown(docBase);
        File dir = new File(docBase, scriptDir);
        Assert.assertTrue(dir.mkdirs());
        File script = new File(dir, "env.sh");
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(script), StandardCharsets.ISO_8859_1)) {
            writer.write("#!/bin/sh\nprintf 'Content-Type: text/plain\\r\\n\\r\\n" + MARKER + "'\n");
        }
        Assert.assertTrue(script.setExecutable(true));

        File variant = new File(dir, "Env.sh");
        if (!variant.exists()) {
            // Case sensitive file system - emulate the case insensitive alias
            Files.createSymbolicLink(variant.toPath(), script.toPath().getFileName());
        }
        Assert.assertTrue(variant.isFile());

        Tomcat tomcat = getTomcatInstance();
        Context ctx = tomcat.addContext("/test", docBase.getAbsolutePath());
        ctx.setPrivileged(true);
        Wrapper w = Tomcat.addServlet(ctx, "cgi", new CGIServlet());
        // Run the script directly
        w.addInitParameter("executable", "");
        if (cgiPathPrefix != null) {
            w.addInitParameter("cgiPathPrefix", cgiPathPrefix);
        }
        ctx.addServletMappingDecoded(mapping, "cgi");

        // Protect the script
        SecurityConstraint constraint = new SecurityConstraint();
        SecurityCollection collection = new SecurityCollection();
        collection.addPatternDecoded(uriDir + "/env.sh");
        constraint.addCollection(collection);
        constraint.addAuthRole("admin");
        ctx.addConstraint(constraint);

        tomcat.start();

        // The script is protected by the security constraint
        ByteChunk out = new ByteChunk();
        int rc = getUrl("http://localhost:" + getPort() + "/test" + uriDir + "/env.sh", out, null);
        Assert.assertEquals(HttpServletResponse.SC_FORBIDDEN, rc);
        Assert.assertFalse(out.toString().contains(MARKER));

        // A case variant of the script name must not execute the script
        out = new ByteChunk();
        rc = getUrl("http://localhost:" + getPort() + "/test" + uriDir + "/Env.sh", out, null);
        Assert.assertFalse(out.toString().contains(MARKER));
        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);
    }
}
