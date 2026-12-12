import { useState } from 'react'
import type { ComparisonResult, PlanNode } from './types'

const explanations: Record<string, string> = {
  'Seq Scan': 'Reads the table in sequence. This can be efficient when many rows match.',
  'Index Scan': 'Looks up keys in the index and visits matching table rows.',
  'Index Only Scan': 'Finds the required columns in the index. Some visibility checks may still visit the table.',
  'Bitmap Index Scan': 'Collects matching row locations in a bitmap.',
  'Bitmap Heap Scan': 'Visits table pages identified by a bitmap and rechecks matches as needed.',
  Sort: 'Orders rows from the input below. An ordered index can sometimes avoid this step.',
  'Incremental Sort': 'Sorts within groups that already share a common ordering prefix.',
  'Hash Join': 'Probes a hash table built from one input using keys from the other.',
  Hash: 'Builds a lookup table for a hash join.',
  'Nested Loop': 'Runs the inner input for each outer row. Check its loop count.',
  'Merge Join': 'Walks two sorted inputs to find matching keys.',
  Gather: 'Combines rows from parallel workers.',
  'Gather Merge': 'Merges sorted streams from parallel workers.',
  Aggregate: 'Combines rows to calculate a summary.',
  Limit: 'Stops requesting rows once the requested limit is reached.',
}

const number = new Intl.NumberFormat('en-IN', { maximumFractionDigits: 2 })

export function PlanExplorer({ root, label }: { root: PlanNode; label: string }) {
  const [active, select] = useState(root)

  function branch(node: PlanNode, path: string) {
    const relative = root.actualTotalTimeMs > 0
      ? Math.min(100, 100 * node.actualTotalTimeMs / root.actualTotalTimeMs) : 0
    return (
      <li key={path}>
        <button type="button" aria-pressed={active === node} onClick={() => select(node)}>
          <strong>{node.nodeType}</strong>
          <span>{node.actualTotalTimeMs.toFixed(3)} ms</span>
          <small>{node.indexName ?? node.relationName ?? number.format(node.actualRows) + ' rows'}</small>
          <i aria-hidden="true" style={{width: relative + '%'}} />
        </button>
        {node.children.length > 0 && <ul>{node.children.map((child, i) => branch(child, path + '.' + i))}</ul>}
      </li>
    )
  }

  return (
    <section className="explorer" aria-label={label + ' plan'}>
      <ul>{branch(root, '0')}</ul>
      <div className="inspector" aria-live="polite">
        <strong>{active.nodeType} · {number.format(active.actualLoops ?? 1)} {(active.actualLoops ?? 1) === 1 ? 'loop' : 'loops'}</strong>
        <p>{explanations[active.nodeType] ?? 'Inspect this operation’s output and compare it with the planner estimate.'}</p>
        <dl>
          <div><dt>Estimated</dt><dd>{number.format(active.estimatedRows)}</dd></div>
          <div><dt>Actual</dt><dd>{number.format(active.actualRows)}</dd></div>
          <div><dt>Filtered</dt><dd>{number.format(active.rowsRemovedByFilter)}</dd></div>
        </dl>
        <small>Rows and times per loop. Bars compare inclusive times with this root. Child times overlap.</small>
      </div>
    </section>
  )
}

const titles = {
  CONSIDER: 'Consider this index',
  SLOWER: 'Slower with this index',
  UNUSED: 'Planner skipped this index',
  RETEST: 'Run again before deciding',
}

export function IndexAdvice({ result }: { result: ComparisonResult }) {
  const { advice, challenge } = result
  if (!advice) return null
  return (
    <section className="advisor" aria-label="Index advisor" data-verdict={advice.verdict}>
      <div className="section-kicker">INDEX ADVISOR · {advice.candidateUsed ? 'USED' : 'UNUSED'} IN MEDIAN PLAN</div>
      <h3>{titles[advice.verdict]}</h3>
      <code>{challenge.createIndexSql}</code>
      <p>{advice.reason}</p>
      {advice.readsToOffsetBuild != null && <p>About <b>{number.format(advice.readsToOffsetBuild)} similar reads</b> would offset the build time at this median saving, excluding write costs.</p>}
      {advice.alternativeSql && (
        <details>
          <summary>Explore an untested alternative</summary>
          <p>The plan still sorts rows. Putting the equality key first and the time key second could return matches in order.</p>
          <code>{advice.alternativeSql}</code>
        </details>
      )}
    </section>
  )
}
