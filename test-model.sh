#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
mkdir -p build/model-tests
java com.sun.tools.javac.Main -d build/model-tests app/src/main/java/com/caique/energy/EnergyModel.java tests/EnergyModelTest.java
java -cp build/model-tests EnergyModelTest
