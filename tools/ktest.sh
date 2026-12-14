#!/data/data/com.termux/files/usr/bin/bash
# Local quick check: compiles the pure-Kotlin files named in tools/ktest-src.txt plus all unit
# tests and runs them with JUnit. CI (gradle testReleaseUnitTest) stays the real gate.
set -e
cd "$(dirname "$0")/.."
L=~/glyphsmith-research/local-test-harness/libs
CP="$L/junit-4.13.2.jar:$L/hamcrest-core-1.3.jar:$L/json-20240303.jar${EXTRA_CP:+:$EXTRA_CP}"
O=$(mktemp -d)
SRC=$(sed 's#^#app/src/main/java/org/phioster/rootd/#' tools/ktest-src.txt)
kotlinc -nowarn -cp "$CP" -d "$O" $SRC app/src/test/java/org/phioster/rootd/core/*.kt > "$O/log" 2>&1 || true
grep -v "^warning:\|jansi\|UnsatisfiedLink" "$O/log" || true
if grep -q "error:" "$O/log"; then echo "*** did not compile — no tests run ***"; exit 1; fi
TESTS=$(cd "$O" && find org -name "*Test.class" | sed 's#/#.#g; s#\.class$##')
java -cp "$O:$CP:$(dirname $(readlink -f $(which kotlinc)))/../lib/kotlin-stdlib.jar" org.junit.runner.JUnitCore $TESTS
