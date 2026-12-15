#!/bin/sh
# Local development only. Refuse to overwrite an existing key or follow an output symlink.
set -eu
umask 077
out=${1:?Usage: sh generate-tls.sh NEW_DIRECTORY}
mkdir -- "$out"
cd -- "$out"
# Git Bash must pass the OpenSSL subject verbatim on Windows.
export MSYS2_ARG_CONV_EXCL='*'
openssl req -x509 -newkey rsa:3072 -nodes -sha256 -days 90 \
  -subj '/CN=collection-service' -addext 'basicConstraints=critical,CA:FALSE' \
  -addext 'subjectAltName=DNS:collection-service,DNS:localhost,IP:127.0.0.1' \
  -addext 'keyUsage=critical,digitalSignature,keyEncipherment' -addext 'extendedKeyUsage=serverAuth' \
  -keyout collection.key -out collection.pem
openssl rand -hex 32 > collection.password
openssl pkcs12 -export -name collection-service -inkey collection.key -in collection.pem \
  -out collection.p12 -passout file:collection.password
openssl x509 -in collection.pem -noout -fingerprint -sha256 -dates
