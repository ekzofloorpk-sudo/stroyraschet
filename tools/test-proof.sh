#!/usr/bin/env bash
set -eu
mkdir -p build/proof
javac -d build/proof app/src/main/java/app/stroyraschet/UpdateProof.java tools/ProofTest.java
java -cp build/proof ProofTest signed/StroyRaschet.apk signed/StroyRaschet-android8.apk
java -cp build/proof ProofTest signed/StroyRaschet-android8.apk signed/StroyRaschet.apk
