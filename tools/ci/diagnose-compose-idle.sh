#!/usr/bin/env bash
# Diagnostic only: the original full-suite test outcome remains authoritative.
set -euo pipefail
: "${NDK_VERSION:?NDK version required}"
out=app/build/compose-idle-diagnostics
script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
# An interrupted prior invocation must not appear to have executed a later probe.
rm -rf "$out"
mkdir -p "$out"
tests=(
    'com.droiddeck.launcher.ui.ComponentDownloadsDrawerTest.controllerPicksNightlyOnItsTabThenDownloadsItFromTheRow'
    'com.droiddeck.launcher.ui.ComponentsPageProfileTest.aNewNavigationTargetReplacesThePreviousProfile'
    'com.droiddeck.launcher.ui.FlathubFocusTest.openingAnAppReleasesTheCoveredNativeSearchField'
    'com.droiddeck.launcher.ui.FocusGlideWindowsTest.dropdownItemsShareTheirOwnWindowGlide'
    'com.droiddeck.launcher.ui.GameEnvironmentEditorTest.backgroundSelectionCannotRetargetAnOpenVariableEdit'
    'com.droiddeck.launcher.ui.GlassesCalibrationControlsTest.startRequiresInstructionsAndDoneRecentersAfterSuccessfulCapture'
    'com.droiddeck.launcher.ui.GlassesPanelTest.ultraControlsDisappearOnDisconnectAndForOtherGlassesWithSavedPreferences'
    'com.droiddeck.launcher.ui.GlassesPanelTest.spatialSteamVrIncludesHeadTrackingAndRestoresTheSavedVirtualScreenSwitch'
    'com.droiddeck.launcher.ui.HeadingLocaleTest.headingsFollowTheAppLanguageAndRecomposeWhenItChanges'
    'com.droiddeck.launcher.ui.ModeHeaderFocusTest.clickingSearchIconFocusesField'
    'com.droiddeck.launcher.ui.ModeHeaderFocusTest.reenteringCompositionWithNonEmptyQueryDoesNotStealFocus'
)
run_case() {
    local test="$1" dest="$2" summary="$3" expected="$4" code=0
    shift 4
    local filters=()
    for selector in "$@"; do
        filters+=(--tests "$selector")
    done
    mkdir -p "$dest"
    # A previous diagnostic invocation must not supply this case's XML.
    rm -rf "$dest/results"
    # Full suite artifacts have already been uploaded. Do not mistake an old
    # XML report for the result of this isolated invocation.
    rm -rf app/build/test-results/testReleaseUnitTest app/build/reports/tests/testReleaseUnitTest
    ./gradlew testReleaseUnitTest "${filters[@]}" --console=plain --info --stacktrace \
        -Drobolectric.logging=stderr -PndkVersion="$NDK_VERSION" 2>&1 | tee "$dest/run.log" || code=$?
    printf '%s\t%s\n' "$test" "$code" >> "$summary"
    if [ -d app/build/test-results/testReleaseUnitTest ]; then
        cp -a app/build/test-results/testReleaseUnitTest "$dest/results"
    fi
    # An exit status is not evidence that the requested cases actually ran.
    # Keep diagnostics going even when a report cannot be summarized.
    if ! python3 "$script_dir/compose_probe_summary.py" "$dest" "$code" "$@" --expected-count "$expected" > "$dest/evidence.json"; then
        rm -f "$dest/evidence.json"
        printf '%s\n' 'Unable to summarize probe XML' > "$dest/evidence-error.txt"
    fi
    last_case_exit=$code
}

# Run the five classes observed before and through the second timeout in
# build 67's worker 52 together. Gradle controls their execution order.
prefix=com.droiddeck.launcher.ui
printf 'test\texit_code\n' > "$out/group-summary.tsv"
run_case component-navigation "$out/component-navigation" "$out/group-summary.tsv" 23 \
    "$prefix.BottomScreenBarTest" "$prefix.BottomScreenTypingTest" "$prefix.CloudMessageTest" \
    "$prefix.ComponentDownloadsDrawerTest" "$prefix.ComponentsPageProfileTest"
cat "$out/group-summary.tsv"

# A failure only in a shared worker warrants smaller, independent probes.
# Gradle controls class order; these are subsets, not ordered reproductions.
group_exit=$last_case_exit
printf 'test\texit_code\n' > "$out/subset-summary.tsv"
for name in target-pair predecessors-drawer predecessors-profile; do
    rm -rf "$out/$name"
done
if (( group_exit != 0 )) || ! python3 -c 'import json, sys; sys.exit(0 if json.load(open(sys.argv[1]))["all_selectors_observed_passing"] else 1)' "$out/component-navigation/evidence.json"; then
    predecessors=("$prefix.BottomScreenBarTest" "$prefix.BottomScreenTypingTest" "$prefix.CloudMessageTest")
    run_case target-pair "$out/target-pair" "$out/subset-summary.tsv" 13 \
        "$prefix.ComponentDownloadsDrawerTest" "$prefix.ComponentsPageProfileTest"
    run_case predecessors-drawer "$out/predecessors-drawer" "$out/subset-summary.tsv" 15 \
        "${predecessors[@]}" "$prefix.ComponentDownloadsDrawerTest"
    run_case predecessors-profile "$out/predecessors-profile" "$out/subset-summary.tsv" 18 \
        "${predecessors[@]}" "$prefix.ComponentsPageProfileTest"
fi
cat "$out/subset-summary.tsv"

printf 'test\texit_code\n' > "$out/summary.tsv"
for test in "${tests[@]}"; do
    run_case "$test" "$out/${test##*.}" "$out/summary.tsv" 1 "$test"
done
cat "$out/summary.tsv"

# Separate whole-class diagnostics distinguish intra-class interactions from
# failures that only appear when unrelated classes share a JVM. They do not
# change the mandatory full-suite result or the method-level summary.
classes=(
    'com.droiddeck.launcher.ui.ComponentDownloadsDrawerTest'
    'com.droiddeck.launcher.ui.ComponentsPageProfileTest'
)
printf 'test\texit_code\n' > "$out/class-summary.tsv"
for test in "${classes[@]}"; do
    case "$test" in
        *.ComponentDownloadsDrawerTest) expected=5 ;;
        *.ComponentsPageProfileTest) expected=8 ;;
        *) printf 'Unknown diagnostic class: %s\n' "$test" >&2; exit 1 ;;
    esac
    run_case "$test" "$out/class-${test##*.}" "$out/class-summary.tsv" "$expected" "$test"
done
cat "$out/class-summary.tsv"
