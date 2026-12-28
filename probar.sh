#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"; J=/usr/share/java/com.android.json.jar; T=$(mktemp -d)
javac -encoding UTF-8 -nowarn -source 8 -target 8 -cp $J -d "$T" app/src/es/emiliomazuecos/rato/Core.java test/CoreTest.java
java -Dstdout.encoding=UTF-8 -cp "$T:$J" es.emiliomazuecos.rato.CoreTest "$T/demo.json"
