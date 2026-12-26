package com.proofly.diff;

import java.util.ArrayList;
import java.util.List;

/**
 * Line-based text comparison, implemented here rather than pulled in as a
 * dependency.
 *
 * The algorithm is a longest-common-subsequence walk, which is the standard
 * basis for a line diff: the lines both versions share, in order, are the
 * unchanged ones, and everything else is an addition or a removal.
 *
 * Two practical concessions, both of which matter on real files:
 *
 *   - The common prefix and suffix are trimmed before the LCS runs. An edit
 *     to one paragraph of a long document otherwise builds a table over the
 *     whole file to discover that almost all of it matches.
 *
 *   - The LCS table is O(n*m) in memory. After trimming, a comparison whose
 *     differing middle still exceeds maxLines is declined rather than
 *     attempted, because a pair of large unrelated files would otherwise
 *     allocate a table big enough to threaten the heap.
 */
public final class LineDiff {

    private LineDiff() {}

    /** The comparison, or a refusal when the differing region is too large. */
    public record Result(
            boolean completed,
            List<DiffLine> lines,
            int added,
            int removed
    ) {
        static Result declined() {
            return new Result(false, List.of(), 0, 0);
        }
    }

    public static Result compare(List<String> from, List<String> to, int maxLines) {

        int prefix = 0;
        while (prefix < from.size() && prefix < to.size()
                && from.get(prefix).equals(to.get(prefix))) {
            prefix++;
        }

        int endFrom = from.size();
        int endTo = to.size();
        while (endFrom > prefix && endTo > prefix
                && from.get(endFrom - 1).equals(to.get(endTo - 1))) {
            endFrom--;
            endTo--;
        }

        List<String> middleFrom = from.subList(prefix, endFrom);
        List<String> middleTo = to.subList(prefix, endTo);

        if ((long) middleFrom.size() * middleTo.size() > (long) maxLines * maxLines) {
            return Result.declined();
        }

        List<DiffLine> lines = new ArrayList<>(from.size() + to.size());

        // The shared opening.
        for (int i = 0; i < prefix; i++) {
            lines.add(new DiffLine(DiffType.UNCHANGED, i + 1, i + 1, from.get(i)));
        }

        int[] counts = diffMiddle(middleFrom, middleTo, prefix, lines);

        // The shared ending. Its line numbers differ between versions whenever
        // the middle changed length, which is why both are tracked.
        for (int offset = 0; offset < from.size() - endFrom; offset++) {
            lines.add(new DiffLine(DiffType.UNCHANGED,
                    endFrom + offset + 1, endTo + offset + 1, from.get(endFrom + offset)));
        }

        return new Result(true, lines, counts[0], counts[1]);
    }

    /** Returns {added, removed}, appending to {@code lines}. */
    private static int[] diffMiddle(List<String> from, List<String> to,
                                    int offset, List<DiffLine> lines) {
        int n = from.size();
        int m = to.size();

        // lcs[i][j] = length of the longest common subsequence of from[i..]
        // and to[j..]. Built from the end so the walk below can go forward.
        int[][] lcs = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                lcs[i][j] = from.get(i).equals(to.get(j))
                        ? lcs[i + 1][j + 1] + 1
                        : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
            }
        }

        int added = 0;
        int removed = 0;
        int i = 0;
        int j = 0;

        while (i < n && j < m) {
            if (from.get(i).equals(to.get(j))) {
                lines.add(new DiffLine(DiffType.UNCHANGED,
                        offset + i + 1, offset + j + 1, from.get(i)));
                i++;
                j++;
            } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
                // Dropping from[i] keeps at least as much in common as
                // dropping to[j], so treat it as a removal.
                lines.add(new DiffLine(DiffType.REMOVED,
                        offset + i + 1, null, from.get(i)));
                removed++;
                i++;
            } else {
                lines.add(new DiffLine(DiffType.ADDED,
                        null, offset + j + 1, to.get(j)));
                added++;
                j++;
            }
        }

        while (i < n) {
            lines.add(new DiffLine(DiffType.REMOVED, offset + i + 1, null, from.get(i)));
            removed++;
            i++;
        }

        while (j < m) {
            lines.add(new DiffLine(DiffType.ADDED, null, offset + j + 1, to.get(j)));
            added++;
            j++;
        }

        return new int[] {added, removed};
    }
}
