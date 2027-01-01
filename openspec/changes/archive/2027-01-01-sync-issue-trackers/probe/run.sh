#!/bin/sh
# Task 1.1. Give the GitHub App "Issues: read and write" on a test repository, accept it, then:
#   APP_ID=123 APP_KEY_FILE=/path/key.pem REPOSITORY=owner/name openspec/changes/sync-issue-trackers/probe/run.sh
# It writes what it sees to issue-probe.log beside this script; the token is never printed.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
cd "$here/../../../.."
: "${APP_ID:?}" "${APP_KEY_FILE:?}" "${REPOSITORY:?}"
./mvnw -q package -Dmaven.test.skip=true -pl asf-platform/asf-platform-github -am
./mvnw -q dependency:build-classpath -pl asf-platform/asf-platform-github -am -Dmdep.outputFile=target/probe.classpath
classpath="asf-platform/asf-platform-github/target/classes:$(cat asf-platform/asf-platform-github/target/probe.classpath)"
java -cp "$classpath" "$here/IssueProbe.java" 2>&1 | tee "$here/issue-probe.log"
