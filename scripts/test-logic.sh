#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
javac -encoding UTF-8 -d "$classes" \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/GhostPolicy.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/StreamerPolicy.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/MetadataStripperLogic.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/RegDateEstimator.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/MogramJson.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/MogramSettingsRegistry.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/MogramPresetCodec.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/InlineEvaluator.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/QuickCommandsParser.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/MediaFingerprint.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/RegexMessageFilter.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/ScamGuard.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/AvatarShapes.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/FancyFontTransform.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/LrcParser.java \
  tests/GhostPolicyTest.java \
  tests/StreamerPolicyTest.java \
  tests/MetadataStripperTest.java \
  tests/RegDateEstimatorTest.java \
  tests/MogramPresetTest.java \
  tests/InlineEvaluatorTest.java \
  tests/QuickCommandsTest.java \
  tests/MediaFingerprintTest.java \
  tests/RegexMessageFilterTest.java \
  tests/ScamGuardTest.java \
  tests/AvatarShapesTest.java \
  tests/FancyFontTransformTest.java \
  TMessagesProj/src/main/java/org/telegram/messenger/FourierTransform.java \
  TMessagesProj/src/main/java/org/telegram/messenger/mogram/SongSpectrum.java \
  tests/SongSpectrumTest.java \
  tests/LrcParserTest.java
java -cp "$classes" GhostPolicyTest
java -cp "$classes" StreamerPolicyTest
java -cp "$classes" MetadataStripperTest
java -cp "$classes" RegDateEstimatorTest
java -cp "$classes" MogramPresetTest
java -cp "$classes" InlineEvaluatorTest
java -cp "$classes" QuickCommandsTest
java -cp "$classes" MediaFingerprintTest
java -cp "$classes" RegexMessageFilterTest
java -cp "$classes" ScamGuardTest
java -cp "$classes" AvatarShapesTest
java -cp "$classes" FancyFontTransformTest
java -cp "$classes" LrcParserTest

java -cp "$classes" SongSpectrumTest
