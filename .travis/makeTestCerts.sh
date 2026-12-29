#!/usr/bin/env bash

# Licensed to the Apache Software Foundation (ASF) under one or more
# contributor license agreements.  See the NOTICE file distributed with
# this work for additional information regarding copyright ownership.
# The ASF licenses this file to You under the Apache License, Version 2.0
# (the "License"); you may not use this file except in compliance with
# the License.  You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

# Regenerates the TLS test PKI in test/org/apache/tomcat/util/net.
# The committed localhost/user1 certificates expired in 2023 and the CA
# private key is not in the repository, so the whole chain (CA, localhost RSA,
# localhost EC, user1 client) is re-issued with the same subjects, aliases,
# SANs and passwords documented in keystore-info.txt.

set -euo pipefail

DIR="$(cd "$(dirname "$0")/.." && pwd)/test/org/apache/tomcat/util/net"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
cd "$WORK"

PASS=changeit
DAYS=3650
CA_SUBJ="/C=US/ST=MA/L=Wakefield/O=The Apache Software Foundation/OU=Apache Tomcat PMC/CN=Apache Tomcat Test CA"
LEAF_BASE="/C=US/ST=DE/L=Wilmington/O=The Apache Software Foundation/OU=Apache Tomcat PMC"

cat > ca.ext <<'EOF'
basicConstraints=critical,CA:TRUE
keyUsage=critical,keyCertSign,cRLSign
subjectKeyIdentifier=hash
EOF
cat > server.ext <<'EOF'
basicConstraints=CA:FALSE
keyUsage=digitalSignature,keyEncipherment,keyAgreement
extendedKeyUsage=serverAuth,clientAuth
subjectAltName=DNS:localhost,IP:127.0.0.1
subjectKeyIdentifier=hash
authorityKeyIdentifier=keyid,issuer
EOF
cat > client.ext <<'EOF'
basicConstraints=CA:FALSE
keyUsage=digitalSignature,keyEncipherment
extendedKeyUsage=clientAuth
subjectKeyIdentifier=hash
authorityKeyIdentifier=keyid,issuer
EOF

# CA
openssl genrsa -out ca-key.pem 4096
openssl req -new -key ca-key.pem -subj "$CA_SUBJ" -out ca.csr
openssl x509 -req -in ca.csr -signkey ca-key.pem -sha256 -days $DAYS \
    -extfile ca.ext -set_serial 0x1000 -out ca-cert.pem

issue() { # name keyfile subject extfile serial
    openssl req -new -key "$2" -subj "$3" -out "$1.csr"
    openssl x509 -req -in "$1.csr" -CA ca-cert.pem -CAkey ca-key.pem -sha256 \
        -days $DAYS -extfile "$4" -set_serial "$5" -out "$1-cert.pem"
}

# localhost RSA
openssl genrsa -out rsa.key 2048
openssl pkcs8 -topk8 -nocrypt -in rsa.key -out localhost-rsa-key.pem
issue localhost-rsa localhost-rsa-key.pem "$LEAF_BASE/CN=localhost" server.ext 0x1001

# localhost EC (same "EC PARAMETERS" + "EC PRIVATE KEY" layout as the original)
openssl ecparam -name prime256v1 -genkey -out localhost-ec-key.pem
issue localhost-ec localhost-ec-key.pem "$LEAF_BASE/CN=localhost" server.ext 0x1002

# user1 client
openssl genrsa -out user1-key.pem 2048
issue user1 user1-key.pem "$LEAF_BASE/CN=user1" client.ext 0x1003

to_jks() { # jks alias key cert keypass
    cat "$4" ca-cert.pem > chain.pem
    openssl pkcs12 -export -name "$2" -inkey "$3" -in chain.pem \
        -passout pass:"$5" -out "$1.p12"
    rm -f "$1"
    keytool -importkeystore -noprompt -srckeystore "$1.p12" -srcstoretype PKCS12 \
        -srcstorepass "$5" -srcalias "$2" -destkeystore "$1" -deststoretype JKS \
        -deststorepass $PASS -destkeypass "$5" -destalias "$2"
}

rm -f ca.jks
keytool -importcert -noprompt -alias ca -file ca-cert.pem -keystore ca.jks \
    -storetype JKS -storepass $PASS
to_jks localhost-rsa.jks tomcat localhost-rsa-key.pem localhost-rsa-cert.pem $PASS
to_jks localhost-rsa-copy1.jks tomcat localhost-rsa-key.pem localhost-rsa-cert.pem tomcatpass
to_jks localhost-ec.jks tomcat localhost-ec-key.pem localhost-ec-cert.pem $PASS
to_jks user1.jks user1 user1-key.pem user1-cert.pem $PASS

cp ca-cert.pem localhost-rsa-cert.pem localhost-rsa-key.pem \
   localhost-ec-cert.pem localhost-ec-key.pem \
   ca.jks localhost-rsa.jks localhost-rsa-copy1.jks localhost-ec.jks user1.jks \
   "$DIR/"

# CRL fixtures exist only once a later patch adds TestCrlSupport; they must be
# signed by the CA generated above. The populated CRL revokes user1.
if [ -f "$DIR/TestCrlSupport.java" ]; then
    mkdir -p ca-db
    : > ca-db/index.txt
    echo 1000 > ca-db/crlnumber
    cat > crl.cnf <<'EOF'
[ ca ]
default_ca = test_ca
[ test_ca ]
database = ca-db/index.txt
crlnumber = ca-db/crlnumber
default_md = sha256
default_crl_days = 3650
EOF
    openssl ca -config crl.cnf -gencrl -keyfile ca-key.pem -cert ca-cert.pem -out empty-crl.pem
    openssl ca -config crl.cnf -revoke user1-cert.pem -keyfile ca-key.pem -cert ca-cert.pem
    openssl ca -config crl.cnf -gencrl -keyfile ca-key.pem -cert ca-cert.pem -out populated-crl.pem
    cp empty-crl.pem populated-crl.pem "$DIR/"
fi

echo "Regenerated test PKI in $DIR:"
openssl x509 -in "$DIR/localhost-rsa-cert.pem" -noout -subject -enddate
