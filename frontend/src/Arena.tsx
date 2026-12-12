import { useEffect, useState } from 'react'
import { Award, Lock, Trophy } from 'lucide-react'
import { request } from './api'
import type { QueryChallenge } from './types'

type Option = { label: string; sql: string }
type Score = {
  name: string; selected: boolean; ms: number; bytes: number; buildMs: number
  used: boolean; speed: number; storage: number; build: number; total: number
}
type Progress = Record<string, number>
const key = 'queryforge-arena-v1'
const levels = ['Beginner', 'Intermediate', 'Advanced']

function load(): Progress {
  try {
    const data = JSON.parse(localStorage.getItem(key) ?? '{}')
    return Object.fromEntries(Object.entries(data).filter(([,v]) =>
      typeof v === 'number' && Number.isInteger(v) && v >= 0 && v <= 100)) as Progress
  } catch { return {} }
}

export default function Arena({ challenges, busy, setBusy }: {
  challenges: QueryChallenge[]; busy: boolean; setBusy: (b:boolean) => void
}) {
  const [best, save] = useState(load)
  const [id, pick] = useState(challenges[0].id)
  const [options, setOptions] = useState<Option[]>([])
  const [selected, select] = useState(-1)
  const [results, show] = useState<Score[]>([])
  const [error, fail] = useState('')
  const [retry, refresh] = useState(0)
  const [persistent, stored] = useState(true)
  const current = challenges.find(c => c.id === id)!
  const done = challenges.filter(c => best[c.id] !== undefined)
  const passed = (level: string) => done.filter(c => c.difficulty === level).length
  const unlocked = [true, passed('Beginner') >= 2, passed('Intermediate') >= 2]
  const medals = [
    ['First run', done.length > 0], ['Index ace', done.some(c => best[c.id] >= 85)],
    ['All levels', levels.every(level => passed(level) > 0)], ['Full catalog', done.length === challenges.length],
  ] as const

  useEffect(() => {
    let active = true
    const controller = new AbortController()
    request<Option[]>('/api/lab/arena/' + encodeURIComponent(id), {signal: controller.signal})
      .then(rows => { if (active) setOptions(rows) })
      .catch(e => { if (active) fail(e.message) })
    return () => { active = false; controller.abort() }
  }, [id, retry])

  function change(next: string) {
    if (next === id) return
    pick(next); select(-1); show([]); setOptions([]); fail('')
  }

  async function submit() {
    if (busy || selected < 0) return
    setBusy(true); fail(''); show([])
    try {
      const rows = await request<Score[]>('/api/lab/arena/' + encodeURIComponent(id) + '/' + selected, {method:'POST'})
      const score = rows.find(r => r.selected)!
      const progress = {...best, [id]: Math.max(best[id] ?? 0, score.total)}
      save(progress); show(rows)
      try { localStorage.setItem(key, JSON.stringify(progress)) } catch { stored(false) }
    } catch (e) { fail(e instanceof Error ? e.message : 'Try again.') }
    finally { setBusy(false) }
  }

  const score = results.find(row => row.selected)
  const winner = [...results].sort((a,b) => b.total - a.total)[0]
  return <section className="arena">
    <header className="arena-head">
      <div><div className="section-kicker">OPTIMIZATION ARENA · SERVER POSTGRESQL</div>
        <h2>Pick an index. Test your intuition.</h2>
        <p>Complete two beginner rounds to unlock intermediate, then two intermediate rounds to unlock advanced.</p>
      </div>
      <div className="progress-block"><Trophy size={21} /> <strong>{done.length} / {challenges.length} completed</strong>
        <progress value={done.length} max={challenges.length} />
        <small>{done.reduce((sum,c) => sum + best[c.id],0)} best points · {persistent ? 'Saved in this browser' : 'Session only'}</small>
      </div>
    </header>
    <div className="medals">{medals.map(([label,earned]) =>
      <span key={label} className={earned ? 'earned' : ''}>{earned ? <Award size={15}/> : <Lock size={13}/>}{label}</span>)}</div>
    <div className="studio-grid">
      <aside className="lab rounds">
        {levels.map((level,i) => <details key={level} open={level === current.difficulty || unlocked[i]}>
          <summary>{level} · {unlocked[i] ? passed(level) + ' completed' : 'Locked'}</summary>
          {challenges.filter(c => c.difficulty === level).map(c => <button key={c.id} disabled={busy || !unlocked[i]}
            aria-pressed={id === c.id} onClick={() => change(c.id)}>{c.title}<small>{best[c.id] != null ? best[c.id] + '/100' : ''}</small></button>)}
        </details>)}
      </aside>
      <div className="lab">
        <div className="section-kicker">{current.difficulty} · {current.category}</div>
        <h3>{current.title}</h3>
        <code className="lab-sql">{current.querySql}</code>
        <p>Parameters · {current.parameters.join(' · ') || 'None'}</p>
        <div className="choices">{options.map((option,i) =>
          <button key={i} disabled={busy} aria-pressed={selected === i} onClick={() => {select(i);show([])}}>
            <strong>{'ABCD'[i]} · {option.label}</strong>
            <code>{option.sql || 'Keep the primary keys only'}</code>
          </button>)}</div>
        {!options.length && !error && <p>Loading strategies…</p>}
        {error && <p role="alert">{error} {!options.length && <button onClick={() => {fail('');refresh(n=>n+1)}}>Retry</button>}</p>}
        <div className="lab-actions"><button className="action" disabled={busy || selected < 0} onClick={submit}>
          {busy ? 'Measuring four strategies…' : 'Submit strategy'}</button></div>
        {score && <section className="round-result" aria-live="polite">
          <strong>{score.total}/100</strong>
          <p>Speed {score.speed}/50 · Storage {score.storage}/25 · Build {score.build}/25</p>
          <p>{score.total === winner.total ? 'Top score this round.' : winner.name + ' scored highest this round.'}
            {' '}{selected !== 0 && !score.used && 'PostgreSQL skipped your candidate index.'}</p>
          <div className="lab-scroll"><table className="strategies arena-scores"><thead><tr><th>Strategy</th><th>Median</th><th>Storage</th><th>Build</th><th>Points</th></tr></thead>
            <tbody>{results.map(r => <tr key={r.name}><td>{r.name}{r.selected && ' · You'}</td>
              <td data-label="Median">{r.ms.toFixed(3)} ms</td><td data-label="Storage">{(r.bytes/1024).toFixed(1)} KiB</td>
              <td data-label="Build">{r.buildMs} ms</td><td data-label="Points">{r.total}</td></tr>)}</tbody></table></div>
          <p>{current.indexExplanation}</p>
        </section>}
        <details><summary>How scoring works</summary><p>Speed compares your median with the fastest median. Storage and build compare your costs with the smallest and quickest new indexes. Each category awards its maximum times the best-to-chosen ratio, rounded and capped. No added index earns full cost points. Timing noise can change rankings.</p></details>
      </div>
    </div>
  </section>
}
