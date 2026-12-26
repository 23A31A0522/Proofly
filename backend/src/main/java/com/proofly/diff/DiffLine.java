package com.proofly.diff;

/**
 * One line of a comparison.
 *
 * fromLine is the 1-based line number in the older version, toLine in the
 * newer one. An added line has no fromLine; a removed line has no toLine.
 */
public record DiffLine(
        DiffType type,
        Integer fromLine,
        Integer toLine,
        String text
) {}
