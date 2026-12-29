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
package org.apache.tomcat.util.buf;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.StandardCharsets;

/**
 * Character set whose decoders and encoders always fail when reset.
 */
public class TesterFailingResetCharset extends Charset {

    public TesterFailingResetCharset() {
        super("x-tester-failing-reset", null);
    }

    @Override
    public boolean contains(Charset cs) {
        return false;
    }

    @Override
    public CharsetDecoder newDecoder() {
        final CharsetDecoder delegate = StandardCharsets.ISO_8859_1.newDecoder();
        return new CharsetDecoder(this, 1, 1) {
            @Override
            protected CoderResult decodeLoop(ByteBuffer in, CharBuffer out) {
                delegate.reset();
                return delegate.decode(in, out, false);
            }

            @Override
            protected void implReset() {
                throw new IllegalStateException("Simulated decoder reset failure");
            }
        };
    }

    @Override
    public CharsetEncoder newEncoder() {
        final CharsetEncoder delegate = StandardCharsets.ISO_8859_1.newEncoder();
        return new CharsetEncoder(this, 1, 1) {
            @Override
            protected CoderResult encodeLoop(CharBuffer in, ByteBuffer out) {
                delegate.reset();
                return delegate.encode(in, out, false);
            }

            @Override
            protected void implReset() {
                throw new IllegalStateException("Simulated encoder reset failure");
            }
        };
    }
}
