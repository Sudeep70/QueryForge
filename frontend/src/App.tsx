import { lazy, Suspense, useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import {
  Activity,
  ArrowDownRight,
  ArrowRight,
  ArrowUpRight,
  BookOpen,
  ChevronRight,
  Clock3,
  Code2,
  Database,
  Gauge,
  GitBranch,
  Layers3,
  LoaderCircle,
  Play,
  RefreshCw,
  ScanSearch,
  ShieldCheck,
  Sparkles,
  TerminalSquare,
  XCircle,
  Zap,
} from 'lucide-react'
import { PlanExplorer, IndexAdvice } from './PlanExplorer'
import { compareChallenge, getChallenges } from './api'
import type { ComparisonResult, PlanSnapshot, QueryChallenge } from './types'

import { Lab, views, type View } from './Lab'
import { History, PlanDiff, Trend, readHistory, recordRun } from './History'

import Arena from './Arena'

const Playground = lazy(() => import('./Playground'))
const modes = ['Performance lab', 'Optimization arena', 'SQL playground'] as const

function App() {
  const [mode, setMode] = useState<typeof modes[number]>('Performance lab')
  const [opened, open] = useState(false)
  const [view, setView] = useState<View>('Comparison')
  const [busy, setBusy] = useState(false)
  const [challenges, setChallenges] = useState<QueryChallenge[]>([])
  const [selectedId, setSelectedId] = useState('')
  const [comparison, setComparison] = useState<ComparisonResult | null>(null)
  const [loadingChallenges, setLoadingChallenges] = useState(true)
  const [running, setRunning] = useState(false)
  const [runningId, setRunningId] = useState('')
  const [pageError, setPageError] = useState('')
  const [runError, setRunError] = useState('')
  const [history, setHistory] = useState(readHistory)
  const sampleMax = comparison ? Math.max(0.001, ...comparison.before.sampleTimesMs, ...comparison.after.sampleTimesMs) : 1
  const [quizRevealed, setQuizRevealed] = useState(false)
  const requestSequence = useRef(0)
  const requestInFlight = useRef(false)

  const runChallenge = useCallback(async (id: string) => {
    if (requestInFlight.current) return
    requestInFlight.current = true
    const requestId = ++requestSequence.current
    setRunning(true)
    setRunningId(id)
    setRunError('')
    setComparison(null)
    try {
      const result = await compareChallenge(id)
      if (requestId === requestSequence.current) {
        setComparison(result)
        const run = recordRun(result)
        setHistory(items => [run, ...items].slice(0, 100))
      }
    } catch (error) {
      if (requestId === requestSequence.current) {
        setRunError(error instanceof Error ? error.message : 'The benchmark failed. Please retry.')
      }
    } finally {
      requestInFlight.current = false
      setRunning(false)
      setRunningId('')
    }
  }, [])

  useEffect(() => {
    try { localStorage.setItem('queryforge-history', JSON.stringify(history)) } catch { /* Storage is optional. */ }
  }, [history])

  useEffect(() => {
    let active = true
    getChallenges()
      .then((items) => {
        if (!active) return
        setChallenges(items)
        setLoadingChallenges(false)
        if (items.length > 0) {
          setSelectedId(items[0].id)
        }
      })
      .catch((error: unknown) => {
        if (!active) return
        setPageError(error instanceof Error ? error.message : 'Could not load the challenge library.')
        setLoadingChallenges(false)
      })
    return () => {
      active = false
      requestSequence.current += 1
    }
  }, [])

  const selected = useMemo(
    () => challenges.find((challenge) => challenge.id === selectedId),
    [challenges, selectedId],
  )

  const selectChallenge = (challenge: QueryChallenge) => {
    requestSequence.current += 1
    setSelectedId(challenge.id)
    setQuizRevealed(false)
    setView('Comparison')
    setComparison(null)
    setRunError('')
  }

  const readyCount = challenges.length

  return (
    <div className="app-shell">
      <header className="topbar">
        <a className="brand" href="#top" aria-label="QueryForge home">
          <span className="brand-mark"><Database size={19} strokeWidth={2.3} /></span>
          <span>query<span className="brand-accent">forge</span></span>
          <span className="brand-version">LAB / 07</span>
        </a>
        <div className="topbar-right">
          <span className="local-pill"><span className="status-dot" /> LIVE POSTGRESQL DEMO</span>
          <a className="github-link" href="https://github.com/Sudeep70/QueryForge" target="_blank" rel="noreferrer">
            <Code2 size={15} /> Source
          </a>
        </div>
      </header>

      <main id="top" className="page-wrap">
        <section className="hero">
          <div className="hero-copy">
            <div className="eyebrow"><Sparkles size={13} /> POSTGRESQL PERFORMANCE PLAYGROUND</div>
            <h1>Make slow SQL<br /><span>make sense.</span></h1>
            <p className="hero-lede">Explore query plans, compete on index choices or run your own SQL in a private browser database.</p>
            <div className="hero-actions">
              <a href="#challenges" className="primary-link">Explore QueryForge <ArrowRight size={16} /></a>
              <span className="hero-note"><ShieldCheck size={14} /> Curated, read-only demo queries</span>
            </div>
          </div>
          <div className="hero-art" aria-label="Query plan illustration" role="img">
            <div className="art-orbit orbit-one" />
            <div className="art-orbit orbit-two" />
            <div className="art-core"><Database size={39} /></div>
            <div className="art-node node-top"><span className="node-dot accent" /> Seq Scan</div>
            <div className="art-node node-left"><span className="node-dot orange" /> 300K rows</div>
            <div className="art-node node-right"><span className="node-dot blue" /> B-tree index</div>
            <div className="art-node node-bottom"><span className="node-dot accent" /> Index Scan</div>
            <div className="art-connector connector-a" />
            <div className="art-connector connector-b" />
          </div>
          <div className="hero-stats">
            <div><strong>{readyCount || '—'}</strong><span>CURATED CHALLENGES</span></div>
            <div><strong>732K</strong><span>SEEDED ROWS</span></div>
            <div><strong>3×</strong><span>MEDIAN SAMPLES / PHASE</span></div>
            <div><strong>₹0</strong><span>COST TO TRY</span></div>
          </div>
        </section>

        <nav id="challenges" className="mode-switch" aria-label="QueryForge modes">
          {modes.map((name,i) => <button key={name} disabled={busy || running} aria-pressed={mode === name}
            onClick={() => {setMode(name); if (i === 2) open(true)}}>
            <span>0{i+1}</span>{name}
          </button>)}
        </nav>
        {opened && <div hidden={mode !== 'SQL playground'}>
          <Suspense fallback={<p>Loading SQL editor…</p>}><Playground /></Suspense>
        </div>}
        {mode === 'Optimization arena' && (challenges.length ?
          <Arena challenges={challenges} busy={busy} setBusy={setBusy} /> :
          <p>{pageError || 'Loading challenges…'}</p>)}
        <section className="workspace" hidden={mode !== 'Performance lab'}>
          <aside className="challenge-rail">
            <div className="section-kicker">THE LAB <span>{readyCount ? `${readyCount} MODULES` : 'LOADING'}</span></div>
            <h2>Choose a challenge</h2>
            <p className="rail-description">Each lab explores one query pattern and the index that fits it.</p>
            {loadingChallenges ? (
              <div className="rail-loading"><LoaderCircle className="spin" size={18} /> Loading challenge library…</div>
            ) : pageError ? (
              <div className="error-card"><XCircle size={18} /><p>{pageError}</p><button onClick={() => window.location.reload()}>Retry connection</button></div>
            ) : (
              <nav className="challenge-list" aria-label="Query challenges">
                {challenges.map((challenge) => (
                  <button
                    className={`challenge-item ${selectedId === challenge.id ? 'active' : ''}`}
                    key={challenge.id}
                    disabled={busy} onClick={() => selectChallenge(challenge)}
                    aria-current={selectedId === challenge.id ? 'step' : undefined}
                  >
                    <span className="challenge-number">{String(challenge.order).padStart(2, '0')}</span>
                    <span className="challenge-item-copy">
                      <strong>{challenge.title}</strong>
                      <small>{challenge.category} <i /> {challenge.difficulty}</small>
                    </span>
                    <ChevronRight className="challenge-chevron" size={16} />
                  </button>
                ))}
              </nav>
            )}
            <div className="rail-footnote"><ShieldCheck size={15} /> Server benchmarks use fixed queries. Open SQL playground to write your own locally.</div>
          </aside>

          <div className="challenge-detail">
            {selected ? (
              <>
                <div className="detail-heading">
                  <div>
                    <div className="section-kicker">CHALLENGE {String(selected.order).padStart(2, '0')} <span className="kicker-separator">/</span> {selected.category.toUpperCase()}</div>
                    <h2>{selected.title}</h2>
                    <p>{selected.summary}</p>
                  </div>
                  <span className={`difficulty difficulty-${selected.difficulty.toLowerCase()}`}>{selected.difficulty}</span>
                </div>

                <div className="view-switch" role="group" aria-label="Lab views">
                  {views.map(item => <button key={item} disabled={busy} aria-pressed={view === item} onClick={() => setView(item)}>{item}</button>)}
                </div>
                {view === 'History' ? <History runs={history} id={selected.id} clear={() => setHistory([])} /> :
                 view !== 'Comparison' ? <Lab key={selected.id} view={view} challenge={selected} busy={busy || running} setBusy={setBusy} /> :
                 <>
                <div className="learning-callout">
                  <span className="callout-icon"><BookOpen size={17} /></span>
                  <div><strong>What you'll learn</strong><p>{selected.learningObjective}</p></div>
                </div>

                <div className="sql-card">
                  <div className="card-topline">
                    <div className="card-title"><TerminalSquare size={16} /><strong>THE QUERY</strong></div>
                    <span className="sql-language">SQL · PARAMETERIZED</span>
                  </div>
                  <pre className="sql-code"><code>{selected.querySql}</code></pre>
                  <div className="query-parameters">
                    <span>BOUND PARAMETERS</span>
                    {selected.parameters.map((parameter, index) => (
                      <code key={`${selected.id}-parameter-${index}`}>{formatParameter(parameter)}</code>
                    ))}
                  </div>
                </div>

                <div className="why-grid">
                  <article className="explain-card slow-card">
                    <div className="explain-label"><span className="explain-icon slow-icon"><ScanSearch size={15} /></span> WHY IT CAN BE SLOW</div>
                    <p>{selected.whySlow}</p>
                  </article>
                  <article className="explain-card index-card">
                    <div className="explain-label"><span className="explain-icon index-icon"><GitBranch size={15} /></span> THE INDEX STRATEGY</div>
                    <p>{selected.indexExplanation}</p>
                    <code className="index-definition">{selected.createIndexSql}</code>
                  </article>
                </div>

                <div className="results-heading">
                  <div><div className="section-kicker">LIVE EXPLAIN ANALYZE <span className="kicker-separator">/</span> POSTGRESQL</div><h3>Before &amp; after</h3></div>
                  <button className="run-button" onClick={() => runChallenge(selected.id)} disabled={running || loadingChallenges}>
                    {running ? <LoaderCircle className="spin" size={16} /> : comparison ? <RefreshCw size={15} /> : <Play size={15} />}
                    {running ? (runningId === selected.id ? 'Measuring…' : 'Finishing previous run…') : comparison ? 'Run again' : 'Run comparison'}
                  </button>
                </div>

                {runError && (
                  <div className="run-error"><XCircle size={17} /><div><strong>Benchmark unavailable</strong><p>{runError}</p></div><button onClick={() => runChallenge(selected.id)}>Retry</button></div>
                )}

                {running && runningId === selected.id && !comparison && <ComparisonSkeleton />}
                {running && runningId !== selected.id && <div className="measurement-note">The previous challenge is finishing. This challenge has not been benchmarked yet.</div>}
                {comparison && comparison.challenge.id === selected.id && (
                  <>
                    <IndexAdvice result={comparison} />
                    <Trend runs={history} id={selected.id} />
                    <PlanDiff before={comparison.before} after={comparison.after} />
                    <div className="comparison-grid">
                      <PlanCard sampleMax={sampleMax} label="BASELINE" accent="before" plan={comparison.before} />
                      <PlanCard sampleMax={sampleMax} label="INDEX ADDED" accent="after" plan={comparison.after} />
                    </div>
                    <div className="result-strip">
                      <div className="result-symbol"><Zap size={19} /></div>
                      <div className="result-copy"><strong>{comparison.interpretation}</strong><span>Median of {comparison.measuredRunsPerPhase} measured runs per phase, after one warm-up run. Index costs are measured separately.</span><small>Speedup: {comparison.speedupRatio.toFixed(2)}× · Time saved: {formatMs(comparison.executionTimeReductionMs)}</small></div>
                      <div className={`result-delta ${comparison.changePercent > 2 ? 'positive' : comparison.changePercent < -2 ? 'negative' : ''}`}>
                        {comparison.changePercent > 2 ? <ArrowDownRight size={17} /> : comparison.changePercent < -2 ? <ArrowUpRight size={17} /> : <Activity size={17} />}
                        <strong>{comparison.changePercent > 0 ? '+' : ''}{comparison.changePercent.toFixed(1)}%</strong>
                        <span>{comparison.changePercent > 2 ? 'FASTER' : comparison.changePercent < -2 ? 'SLOWER' : 'CHANGE'}</span>
                      </div>
                    </div>
                    <div className="tradeoff-grid"><article><strong>{comparison.indexBuildTimeMs} ms</strong><span>INDEX BUILD TIME</span></article><article><strong>{formatBytes(comparison.indexSizeBytes)}</strong><span>INDEX STORAGE</span></article></div>
                    <div className="measurement-note"><Clock3 size={14} /> Timings are real PostgreSQL measurements, not benchmark constants. Cache state, hardware, PostgreSQL version, and planner choices can change the outcome.</div>
                    <div className="report-actions"><button onClick={() => exportComparison(comparison, 'json')}>Export JSON</button><button onClick={() => exportComparison(comparison, 'csv')}>Export CSV</button></div>
                  </>
                )}

                {!running && !comparison && !runError && (
                  <div className="empty-result"><Gauge size={22} /><div><strong>Ready to inspect the plan?</strong><span>Run the benchmark to see PostgreSQL's measured execution plan before and after the index.</span></div><button onClick={() => runChallenge(selected.id)}>Start benchmark <ArrowRight size={15} /></button></div>
                )}

                <section className="learning-tools"><div className="section-kicker">PREDICTION QUIZ · EDUCATIONAL, NOT MEASURED</div><p>Does adding an index guarantee a faster query?</p><button onClick={() => setQuizRevealed(true)}>No — it depends on selectivity and planner cost</button>{quizRevealed && <p aria-live="polite">Correct. PostgreSQL may prefer a sequential scan for common values. Indexes also consume storage and add write overhead.</p>}</section>
                <section className="glossary-section">
                  <div className="glossary-heading"><div className="section-kicker">THE QUICK GLOSSARY</div><span>FOUR TERMS TO KNOW</span></div>
                  <div className="glossary-grid">
                    <GlossaryTerm icon={<Layers3 size={16} />} title="Sequential scan" description="Reads table rows one by one. Good for small tables or when most rows are needed; expensive for a tiny lookup in a huge table." />
                    <GlossaryTerm icon={<GitBranch size={16} />} title="Index scan" description="Uses an index to find matching row locations, then fetches those rows. Like using a book's index instead of reading every page." />
                    <GlossaryTerm icon={<Clock3 size={16} />} title="Execution time" description="How long PostgreSQL spent executing the statement in this run. It is measured, not predicted, and varies with cache and hardware." />
                    <GlossaryTerm icon={<ScanSearch size={16} />} title="Rows examined" description="An estimate from scan-node output plus rows filtered out. It helps explain work done, but is not a count of every internal page operation." />
                  </div>
                </section>
                </>}
              </>
            ) : !loadingChallenges && !pageError ? (
              <div className="empty-state">No challenges are available yet.</div>
            ) : (
              <DetailSkeleton />
            )}
          </div>
        </section>

        <footer className="footer">
          <span><Database size={14} /> QUERYFORGE <i /> JAVA 21 / POSTGRESQL / REACT</span>
          <span>BUILT FOR LEARNING QUERY PLANS, NOT PROMISING MAGIC.</span>
        </footer>
      </main>
    </div>
  )
}

function PlanCard({ label, accent, plan, sampleMax }: { sampleMax: number; label: string; accent: 'before' | 'after'; plan: PlanSnapshot }) {
  const usesIndex = plan.indexNames.length > 0 || plan.scanTypes.some((type) => type.includes('Index'))
  return (
    <article className={`plan-card plan-${accent}`}>
      <div className="plan-card-top"><span className={`phase-dot ${accent}`} />{label}<span className={`plan-pill ${usesIndex ? 'pill-index' : 'pill-seq'}`}>{usesIndex ? 'INDEX PATH' : 'TABLE SCAN'}</span></div>
      <div className="plan-time"><strong>{formatMs(plan.executionTimeMs)}</strong><span>EXECUTION TIME</span></div>
      <div className="plan-metrics">
        <div><strong>{formatInteger(plan.rowsExamined)}</strong><span>ROWS EXAMINED</span></div>
        <div><strong>{formatInteger(plan.rowsReturned)}</strong><span>ROWS RETURNED</span></div>
        <div><strong>{formatMs(plan.planningTimeMs)}</strong><span>PLANNING TIME</span></div>
        <div><strong>{formatInteger(plan.sharedHitBlocks)}</strong><span>BUFFER HITS</span></div>
        <div><strong>{formatInteger(plan.sharedReadBlocks)}</strong><span>BUFFER READS</span></div>
      </div>
      <div className="plan-tree-head"><span>EXECUTION PLAN</span><span>{plan.rootNodeType}</span></div>
      <PlanExplorer root={plan.planTree} label={label} />
      <div className="plan-meta">
        <span><b>Scan nodes</b> {plan.scanTypes.length ? plan.scanTypes.join(', ') : 'No scan node reported'}</span>
        <span><b>Index</b> {plan.indexNames.length ? plan.indexNames.join(', ') : 'None used'}</span>
      </div>
      <div className="samples-row"><span>RUN SAMPLES</span>{plan.sampleTimesMs.map((time, index) => <code key={index}>{formatMs(time)}</code>)}</div>
      <div className="sample-chart" role="img" aria-label="Measured execution time samples on a shared scale">{plan.sampleTimesMs.map((time,index) => <div key={index} title={'Sample ' + (index + 1) + ': ' + formatMs(time)} style={{height: Math.max(1, time / sampleMax * 42) + 'px'}} />)}</div>
    </article>
  )
}

function GlossaryTerm({ icon, title, description }: { icon: ReactNode; title: string; description: string }) {
  return <article className="glossary-term"><span className="glossary-icon">{icon}</span><div><strong>{title}</strong><p>{description}</p></div></article>
}

function ComparisonSkeleton() {
  return (
    <div className="comparison-grid loading-grid" aria-live="polite" aria-label="Running query comparison">
      {[0, 1].map((item) => <div className="plan-card skeleton-card" key={item}><div className="skeleton skeleton-label" /><div className="skeleton skeleton-time" /><div className="skeleton skeleton-metrics" /><div className="skeleton skeleton-tree" /><span className="skeleton-caption"><LoaderCircle className="spin" size={14} /> Running EXPLAIN ANALYZE…</span></div>)}
    </div>
  )
}

function DetailSkeleton() {
  return <div className="detail-skeleton"><div className="skeleton skeleton-title" /><div className="skeleton skeleton-copy" /><div className="skeleton skeleton-panel" /></div>
}

function exportComparison(result: ComparisonResult, format: 'json' | 'csv') {
  const body = format === 'json' ? JSON.stringify(result, null, 2) : [
    'challenge,before_ms,after_ms,change_percent,speedup_ratio,index_build_ms,index_size_bytes',
    [result.challenge.id,result.before.executionTimeMs,result.after.executionTimeMs,result.changePercent,result.speedupRatio,result.indexBuildTimeMs,result.indexSizeBytes].join(','),
  ].join('\n')
  const blob = new Blob([body], {type: format === 'json' ? 'application/json' : 'text/csv'})
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = 'queryforge-' + result.challenge.id + '.' + format
  anchor.click()
  URL.revokeObjectURL(url)
}

function formatMs(value: number) {
  if (!Number.isFinite(value)) return '—'
  return `${value < 0.01 ? value.toFixed(3) : value.toFixed(2)} ms`
}

function formatBytes(value: number) {
  if (value < 1024) return value + ' B'
  if (value < 1048576) return (value / 1024).toFixed(1) + ' KB'
  return (value / 1048576).toFixed(2) + ' MB'
}

function formatInteger(value: number) {
  return new Intl.NumberFormat('en-IN', { maximumFractionDigits: 0 }).format(value)
}

function formatParameter(value: unknown) {
  if (typeof value === 'string' && value.includes('T')) return value.replace('T', ' ')
  return String(value)
}

export default App
