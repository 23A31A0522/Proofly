import type { DocumentComparisonResponse } from '../../services/types'

interface Props {
  comparison: DocumentComparisonResponse
}

/**
 * Renders a line comparison.
 *
 * Added and removed lines are marked three ways over: a gutter glyph, a left
 * rule and a tint. The glyph is the one that matters -- colour alone would
 * leave the diff unreadable to anyone who cannot separate the two hues.
 */
export function DiffView({ comparison }: Props) {
  // The server distinguishes "no differences" from "no diff was produced".
  // Collapsing them would let a declined comparison read as an identical one.
  if (!comparison.completed) {
    return (
      <div className="diff-notice">
        <p className="diff-notice-title">
          {comparison.identical ? 'No differences' : 'Not compared'}
        </p>
        <p>{comparison.note}</p>
        {!comparison.identical && (
          <dl className="checksum-pair">
            <div>
              <dt className="micro">v{comparison.from.versionNumber} checksum</dt>
              <dd>{comparison.from.checksumSha256.slice(0, 16)}…</dd>
            </div>
            <div>
              <dt className="micro">v{comparison.to.versionNumber} checksum</dt>
              <dd>{comparison.to.checksumSha256.slice(0, 16)}…</dd>
            </div>
          </dl>
        )}
      </div>
    )
  }

  if (comparison.identical) {
    return (
      <div className="diff-notice">
        <p className="diff-notice-title">No differences</p>
        <p>{comparison.note}</p>
      </div>
    )
  }

  return (
    <div className="diff">
      <div className="diff-summary">
        <span className="diff-count diff-count-added">
          +{comparison.linesAdded}
        </span>
        <span className="diff-count diff-count-removed">
          −{comparison.linesRemoved}
        </span>
        <span className="micro">
          v{comparison.from.versionNumber} → v{comparison.to.versionNumber}
        </span>
      </div>

      <div className="diff-body">
        {comparison.lines.map((line, index) => (
          <div
            key={`${line.type}-${index}`}
            className={`diff-line diff-${line.type.toLowerCase()}`}
          >
            <span className="diff-gutter">{line.fromLine ?? ''}</span>
            <span className="diff-gutter">{line.toLine ?? ''}</span>
            <span className="diff-mark" aria-hidden="true">
              {line.type === 'ADDED' ? '+' : line.type === 'REMOVED' ? '−' : ' '}
            </span>
            {/* Screen readers get the word; sighted users get the glyph. */}
            {line.type !== 'UNCHANGED' && (
              <span className="sr-only">
                {line.type === 'ADDED' ? 'Added:' : 'Removed:'}
              </span>
            )}
            <span className="diff-text">{line.text || '\u00a0'}</span>
          </div>
        ))}
      </div>
    </div>
  )
}
