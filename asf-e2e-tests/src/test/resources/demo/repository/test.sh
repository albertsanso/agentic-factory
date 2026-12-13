#!/bin/sh
set -e
classes=$(mktemp -d)
javac -d "$classes" Iban.java IbanTest.java
java -cp "$classes" IbanTest
