import { useState } from 'react'
import { request } from './api'
import { PlanDiff } from './History'
import { PlanExplorer } from './PlanExplorer'
import type { PlanSnapshot, QueryChallenge } from './types'

type Strategy = { name: string; definition: string; used: boolean; buildMs: number; bytes: number; plan: PlanSnapshot }
type Point = { rows: number; baseline: number; indexed: number; used: boolean }
type Table = {
  name: string; estimatedRows: number; indexes: string[]
  columns: {name: string; type: string; primaryKey: boolean; referencesColumn: string | null}[]
}

export const views = ['Comparison', 'Index strategies', 'Schema', 'Scaling', 'History'] as const
export type View = typeof views[number]

export function Lab({ view, challenge, busy, setBusy }: {
  view: View; challenge: QueryChallenge; busy: boolean; setBusy: (value: boolean) => void
}) {
  const [strategies, setStrategies] = useState<Strategy[]>([])
  const [tables, setTables] = useState<Table[]>([])
  const [points, setPoints] = useState<Point[]>([])
  const [error, setError] = useState<{view: View; message: string} | null>(null)
  const [version, refresh] = useState(0)
  const schema = view === 'Schema', scaling = view === 'Scaling'
  const label = schema ? 'Load schema' : scaling ? 'Run scaling test' : 'Compare strategies'
  async function run() {
    setBusy(true)
    setError(null)
    try {
      if (schema) setTables(await request<Table[]>('/api/lab/schema'))
      else if (scaling) setPoints(await request<Point[]>('/api/lab/scale', { method: 'POST' }))
      else setStrategies(await request<Strategy[]>('/api/lab/strategies/' + encodeURIComponent(challenge.id), { method: 'POST' }))
      refresh(v => v + 1)
    } catch (err) {
      setError({view, message: err instanceof Error ? err.message : 'Please retry.'})
    } finally { setBusy(false) }
  }
  return <section className="lab">
    <div className="lab-intro">
      <div><h3>{schema ? 'Database schema' : scaling ? 'How does the lookup scale?' : 'One query, four strategies'}</h3>
        <p>{schema ? 'Inspect live column types, keys, PostgreSQL row estimates and indexes. Tables marked “In query” belong to this challenge.' :
          scaling ? 'Independent experiment · Find the same ten orders for customer 42 in temporary tables of 1K to 100K rows.' :
          'Test the selected query with each index separately. PostgreSQL restores the original indexes afterwards.'}</p></div>
      <button disabled={busy} onClick={run}>{busy ? 'Working…' : label}</button>
    </div>
    {!schema && <code className="lab-sql">{scaling ? 'SELECT id, total FROM qf_scale_orders WHERE customer_id = 42' : challenge.querySql}</code>}
    {error?.view === view && <p role="alert">{error.message}</p>}
    {!busy && error?.view !== view && <div key={version}>
      {schema && tables.length > 0 && <Schema tables={tables} challenge={challenge} />}
      {scaling && points.length > 0 && <Scale points={points} />}
      {!schema && !scaling && strategies.length > 0 && <Strategies rows={strategies} />}
    </div>}
  </section>
}

function Strategies({ rows }: { rows: Strategy[] }) {
  const fastest = Math.min(...rows.map(r => r.plan.executionTimeMs))
  const [active, pick] = useState(1)
  const current = rows[active]
  return <>
    <p>Median of three runs after warm-up. Select a strategy to inspect it. Small gaps can reflect measurement noise.</p>
    <div className="lab-scroll"><table className="strategies"><thead><tr><th>Strategy</th><th>Median</th><th>Build</th><th>Storage</th><th>Used</th></tr></thead>
      <tbody>{rows.map((r,i) => <tr key={r.name}>
        <td><button aria-pressed={active === i} onClick={() => pick(i)}>{r.name}</button>{r.plan.executionTimeMs === fastest && <small>Fastest median</small>}</td>
        <td data-label="Median">{r.plan.executionTimeMs.toFixed(3)} ms</td><td data-label="Build">{i ? r.buildMs + ' ms' : '—'}</td>
        <td data-label="Storage">{(r.bytes / 1024).toFixed(1)} KiB</td><td data-label="Used">{i ? r.used ? 'Yes' : 'No' : '—'}</td>
      </tr>)}</tbody></table></div>
    <code className="lab-sql">{current.definition || 'Baseline · catalog indexes removed, primary keys retained'}</code>
    {active !== 0 && <PlanDiff before={rows[0].plan} after={current.plan} />}
    <PlanExplorer key={active} label={current.name} root={current.plan.planTree} />
  </>
}

function Schema({ tables, challenge }: {tables: Table[]; challenge: QueryChallenge}) {
  const related = challenge.tableNames ?? [challenge.tableName]
  const [active, select] = useState(challenge.tableName)
  const table = tables.find(t => t.name === active) ?? tables[0]
  return <>
    <div className="schema-grid">{tables.map(t => <button key={t.name} aria-pressed={t.name === active} onClick={() => select(t.name)}>
      <strong>{t.name}</strong><small>{t.estimatedRows < 0 ? 'No estimate' : '≈ ' + t.estimatedRows.toLocaleString() + ' rows'} {related.includes(t.name) && ' · In query'}</small>
    </button>)}</div>
    <h4>{table.name}</h4>
    <div className="lab-scroll"><table><thead><tr><th>Column</th><th>Type</th><th>Key / relationship</th></tr></thead>
      <tbody>{table.columns.map(c => {
        const logical = !c.referencesColumn && c.name === 'customer_id'
        return <tr key={c.name}><td>{c.name}</td><td>{c.type}</td><td>{c.primaryKey && 'PK '}
          {c.referencesColumn || logical ? <button onClick={() => select(c.referencesColumn?.split('.')[0] ?? 'customers')}>
            {logical ? 'Logical → customers.id' : 'FK → ' + c.referencesColumn}</button> : !c.primaryKey && '—'}</td></tr>
      })}</tbody></table></div>
    <p>Indexes · {table.indexes.join(', ') || 'None'}</p>
    <small>Logical links describe a join without a declared foreign key. Reload to refresh this snapshot.</small>
  </>
}

function Scale({ points }: {points: Point[]}) {
  const [active, select] = useState(points.length - 1)
  const max = Math.max(0.001, ...points.flatMap(p => [p.baseline, p.indexed]))
  const x = (i: number) => 58 + i * 147
  const y = (ms: number) => 190 - 165 * ms / max
  const current = points[active]
  return <>
    <p>Median execution time in ms · three samples per phase · equally spaced dataset sizes</p>
    <svg className="scale-chart" viewBox="0 0 540 225" role="img" aria-label="Baseline and indexed execution times by row count">
      {[0,0.5,1].map(f => <g key={f}><path d={'M54 ' + y(f * max) + 'h450'} stroke="var(--line)" />
        <text x="48" y={y(f * max) + 4} textAnchor="end">{(f*max).toFixed(2)}</text></g>)}
      <path d={'M' + x(active) + ' 20V190'} stroke="var(--muted)" strokeDasharray="4 4" />
      {(['baseline','indexed'] as const).map(key => <g key={key} color={key === 'baseline' ? 'var(--blue)' : 'var(--accent)'}>
        <polyline fill="none" stroke="currentColor" strokeWidth="3" points={points.map((p,i) => x(i) + ',' + y(p[key])).join(' ')} />
        {points.map((p,i) => <circle key={i} cx={x(i)} cy={y(p[key])} r={active === i ? 6 : 4} fill="currentColor" />)}
      </g>)}
      {points.map((p,i) => <g key={p.rows} onClick={() => select(i)} style={{cursor:'pointer'}}>
        <text x={x(i)} y="215" textAnchor="middle">{p.rows/1000}K</text>
        <rect x={x(i)-40} width="80" height="220" fill="transparent" />
      </g>)}
    </svg>
    <div className="lab-actions">{points.map((p,i) => <button key={p.rows} aria-pressed={i === active} onClick={() => select(i)}>{p.rows.toLocaleString()} rows</button>)}</div>
    <p aria-live="polite"><b style={{color:'var(--blue)'}}>Baseline {current.baseline.toFixed(3)} ms</b> · <b style={{color:'var(--accent)'}}>Indexed {current.indexed.toFixed(3)} ms</b> · {current.used ? 'Index used' : 'Index skipped'}</p>
    <small>Temporary tables use local buffers. Results illustrate this dataset and exclude index creation time.</small>
  </>
}
