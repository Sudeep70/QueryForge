import { useState } from 'react'
import type { ComparisonResult, PlanNode, PlanSnapshot } from './types'

export type Run = {
  id: string; title: string; before: number; after: number; at: string
  signature?: string; path?: string; bytes?: number; build?: number
}

export function readHistory(): Run[] {
  try {
    const data = JSON.parse(localStorage.getItem('queryforge-history') ?? '[]')
    return Array.isArray(data) ? data.filter(r => r && typeof r.id === 'string' &&
      typeof r.title === 'string' && typeof r.at === 'string' && Number.isFinite(Date.parse(r.at)) &&
      Number.isFinite(r.before) && Number.isFinite(r.after) && typeof (r.path ?? '') === 'string' &&
      Number.isFinite(r.bytes ?? 0) && Number.isFinite(r.build ?? 0)).slice(0,100) : []
  } catch { return [] }
}

export function recordRun(r: ComparisonResult): Run {
  const c = r.challenge
  return {
    id: c.id, title: c.title, before: r.before.executionTimeMs, after: r.after.executionTimeMs,
    at: new Date().toISOString(), path: r.after.scanTypes.join(', '),
    bytes: r.indexSizeBytes, build: r.indexBuildTimeMs,
    signature: JSON.stringify([c.querySql, c.parameters, c.createIndexSql, r.measuredRunsPerPhase, r.after.rowsReturned]),
  }
}

export function Trend({ runs, id }: { runs: Run[]; id: string }) {
  const [latest, ...rest] = runs.filter(r => r.id === id)
  const prior = rest.filter(r => latest?.signature && r.signature === latest.signature).slice(0, 3)
  if (!latest?.signature) return null
  if (prior.length < 3) return <p className="trend">Regression check · {prior.length + 1}/4 comparable runs saved. Repeat this challenge to establish a trend.</p>
  const median = prior.map(r => r.after).sort((a,b) => a-b)[1]
  if (median <= 0) return <p className="trend">Earlier timings were below measurement resolution.</p>
  const change = 100 * (latest.after - median) / median
  const warning = change >= 25 && latest.after - median >= 0.1
  return <div className={'trend' + (warning ? ' warning' : '')} role="status">
    <strong>{warning ? 'Possible regression' : 'Indexed query trend'} · {change > 0 ? '+' : ''}{change.toFixed(1)}%</strong>
    <p>Prior three-run median {median.toFixed(3)} ms → {latest.after.toFixed(3)} ms. {warning && 'Repeat under similar load to check for cache or server effects.'}</p>
  </div>
}

export function History({ runs, id, clear }: { runs: Run[]; id: string; clear: () => void }) {
  const [all, showAll] = useState(false)
  const [confirm, ask] = useState(false)
  const rows = runs.filter(r => all || r.id === id)
  function download() {
    const url = URL.createObjectURL(new Blob([JSON.stringify(rows, null, 2)], {type:'application/json'}))
    const link = document.createElement('a')
    link.href = url
    link.download = 'queryforge-history.json'
    link.click()
    URL.revokeObjectURL(url)
  }
  return <section className="lab">
    <h3>Benchmark history</h3>
    <p>Last 100 comparisons in this browser · {new Set(runs.map(r => r.id)).size} challenges explored. Alerts require both a 25% slowdown and at least 0.1 ms above the previous three comparable indexed medians.</p>
    <Trend runs={runs} id={id} />
    <div className="lab-actions">
      <button aria-pressed={all} onClick={() => showAll(!all)}>{all ? 'Show current challenge' : 'Show all challenges'}</button>
      <button disabled={!rows.length} onClick={download}>Export history JSON</button>
      {confirm ? <><button onClick={() => { clear(); ask(false) }}>Confirm clear all</button><button onClick={() => ask(false)}>Cancel</button></> :
        <button disabled={!runs.length} onClick={() => ask(true)}>Clear all history</button>}
    </div>
    {!rows.length ? <p>Run a comparison to save a result here.</p> :
      <div className="lab-scroll"><table><thead><tr><th>Challenge · newest first</th><th>Baseline</th><th>Indexed</th><th>Build</th><th>Size</th></tr></thead>
        <tbody>{rows.map((r,i) => <tr key={i}><td>{r.title}<small>{new Date(r.at).toLocaleString()} · {r.path}</small></td>
          <td>{r.before.toFixed(3)} ms</td><td>{r.after.toFixed(3)} ms</td><td>{r.build == null ? '—' : r.build + ' ms'}</td>
          <td>{r.bytes == null ? '—' : (r.bytes / 1024).toFixed(1) + ' KiB'}</td></tr>)}</tbody></table></div>}
  </section>
}

function operations(root: PlanNode) {
  const counts = new Map<string, number>()
  function visit(n: PlanNode) {
    const label = [n.nodeType, n.relationName, n.indexName].filter(Boolean).join(' · ')
    counts.set(label, (counts.get(label) ?? 0) + 1)
    n.children.forEach(visit)
  }
  visit(root)
  return counts
}

export function PlanDiff({ before, after }: { before: PlanSnapshot; after: PlanSnapshot }) {
  const a = operations(before.planTree), b = operations(after.planTree)
  const diff = [...new Set([...a.keys(), ...b.keys()])].map(name => ({
    name, count: (b.get(name) ?? 0) - (a.get(name) ?? 0)
  })).filter(item => item.count)
  return <section className="plan-diff">
    <h4>Plan changes</h4>
    {diff.length ? diff.map(({name,count}) => <span key={name} className={count < 0 ? 'removed' : ''}>
      {count < 0 ? 'Removed' : 'Added'} {Math.abs(count)} × {name}</span>) : <p>Same operation counts by table and index.</p>}
    <p>Estimated rows examined {before.rowsExamined.toLocaleString()} → {after.rowsExamined.toLocaleString()} · Shared reads {before.sharedReadBlocks} → {after.sharedReadBlocks} · Median {before.executionTimeMs.toFixed(3)} → {after.executionTimeMs.toFixed(3)} ms</p>
  </section>
}
