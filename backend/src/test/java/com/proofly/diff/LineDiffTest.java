package com.proofly.diff;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Plain unit tests: no Spring, no database, no files. */
class LineDiffTest {

    private static final int MAX = 2000;

    private static List<String> lines(String... values) {
        return List.of(values);
    }

    @Test
    @DisplayName("identical input produces no changes")
    void identicalInput() {
        LineDiff.Result result = LineDiff.compare(
                lines("a", "b", "c"), lines("a", "b", "c"), MAX);

        assertThat(result.completed()).isTrue();
        assertThat(result.added()).isZero();
        assertThat(result.removed()).isZero();
        assertThat(result.lines()).extracting(DiffLine::type)
                .containsOnly(DiffType.UNCHANGED);
    }

    @Test
    @DisplayName("an inserted line is reported as added, and nothing else changes")
    void singleInsertion() {
        LineDiff.Result result = LineDiff.compare(
                lines("a", "c"), lines("a", "b", "c"), MAX);

        assertThat(result.added()).isEqualTo(1);
        assertThat(result.removed()).isZero();

        DiffLine inserted = result.lines().stream()
                .filter(line -> line.type() == DiffType.ADDED)
                .findFirst().orElseThrow();

        assertThat(inserted.text()).isEqualTo("b");
        assertThat(inserted.toLine()).isEqualTo(2);
        assertThat(inserted.fromLine()).isNull();
    }

    @Test
    @DisplayName("a deleted line is reported as removed")
    void singleDeletion() {
        LineDiff.Result result = LineDiff.compare(
                lines("a", "b", "c"), lines("a", "c"), MAX);

        assertThat(result.removed()).isEqualTo(1);
        assertThat(result.added()).isZero();

        DiffLine deleted = result.lines().stream()
                .filter(line -> line.type() == DiffType.REMOVED)
                .findFirst().orElseThrow();

        assertThat(deleted.text()).isEqualTo("b");
        assertThat(deleted.fromLine()).isEqualTo(2);
        assertThat(deleted.toLine()).isNull();
    }

    @Test
    @DisplayName("a changed line reads as one removal plus one addition")
    void modification() {
        LineDiff.Result result = LineDiff.compare(
                lines("a", "old", "c"), lines("a", "new", "c"), MAX);

        assertThat(result.removed()).isEqualTo(1);
        assertThat(result.added()).isEqualTo(1);
        assertThat(result.lines()).hasSize(4);
    }

    @Test
    @DisplayName("line numbers after an insertion stay correct for both versions")
    void lineNumbersSurviveLengthChange() {
        LineDiff.Result result = LineDiff.compare(
                lines("a", "b"), lines("a", "x", "b"), MAX);

        DiffLine trailing = result.lines().get(result.lines().size() - 1);

        assertThat(trailing.text()).isEqualTo("b");
        assertThat(trailing.type()).isEqualTo(DiffType.UNCHANGED);
        // Line 2 before, line 3 after.
        assertThat(trailing.fromLine()).isEqualTo(2);
        assertThat(trailing.toLine()).isEqualTo(3);
    }

    @Test
    @DisplayName("an empty original means every line is an addition")
    void fromEmpty() {
        LineDiff.Result result = LineDiff.compare(
                List.of(), lines("a", "b"), MAX);

        assertThat(result.added()).isEqualTo(2);
        assertThat(result.removed()).isZero();
    }

    @Test
    @DisplayName("emptying a file means every line is a removal")
    void toEmpty() {
        LineDiff.Result result = LineDiff.compare(
                lines("a", "b"), List.of(), MAX);

        assertThat(result.removed()).isEqualTo(2);
        assertThat(result.added()).isZero();
    }

    @Test
    @DisplayName("reordering is reported as a move, not as unchanged")
    void reordering() {
        LineDiff.Result result = LineDiff.compare(
                lines("a", "b"), lines("b", "a"), MAX);

        assertThat(result.added()).isEqualTo(1);
        assertThat(result.removed()).isEqualTo(1);
    }

    @Test
    @DisplayName("a large file with one edit is handled via prefix and suffix trimming")
    void largeFileWithSmallEdit() {
        List<String> original = IntStream.range(0, 50_000)
                .mapToObj(index -> "line " + index).toList();

        List<String> edited = IntStream.range(0, 50_000)
                .mapToObj(index -> index == 25_000 ? "CHANGED" : "line " + index)
                .toList();

        // Far beyond any LCS table we would allocate, yet trimming reduces the
        // differing region to a single line, so this completes.
        LineDiff.Result result = LineDiff.compare(original, edited, MAX);

        assertThat(result.completed()).isTrue();
        assertThat(result.added()).isEqualTo(1);
        assertThat(result.removed()).isEqualTo(1);
        assertThat(result.lines()).hasSize(50_001);
    }

    @Test
    @DisplayName("two large unrelated files are declined rather than attempted")
    void oversizedDifferenceIsDeclined() {
        List<String> left = IntStream.range(0, 5_000)
                .mapToObj(index -> "left " + index).toList();
        List<String> right = IntStream.range(0, 5_000)
                .mapToObj(index -> "right " + index).toList();

        LineDiff.Result result = LineDiff.compare(left, right, 100);

        assertThat(result.completed()).isFalse();
        assertThat(result.lines()).isEmpty();
    }
}
