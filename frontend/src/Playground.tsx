import { useEffect, useRef, useState } from 'react'
import { EditorView, basicSetup } from 'codemirror'
import { EditorState } from '@codemirror/state'
import { sql, PostgreSQL } from '@codemirror/lang-sql'
import { oneDark } from '@codemirror/theme-one-dark'
import { PlanExplorer } from './PlanExplorer'
import type { PlanNode } from './types'

const schema = {
  orders: ['id','customer_id','status','total_amount','created_at'],
  customers: ['id','name','city'],
}
const examples = {
  'Customer orders': 'SELECT id, status, total_amount, created_at\nFROM orders\nWHERE customer_id = 42\nORDER BY created_at DESC;',
  'Create index': 'CREATE INDEX idx_customer_date\nON orders (customer_id, created_at DESC);',
  'Drop index': 'DROP INDEX IF EXISTS idx_customer_date;',
  'Join tables': 'SELECT c.city, count(*) AS orders, sum(o.total_amount) AS revenue\nFROM customers c JOIN orders o ON c.id = o.customer_id\nGROUP BY c.city ORDER BY revenue DESC;',
}
type Result = {message: string; ms: number; tree?: PlanNode; fields?: string[]; rows?: string[][]; indexes?: string[]}
type Entry = {sql:string; label:string}
const primary = ['customers_pkey','orders_pkey']

export default function Playground() {
  const host = useRef<HTMLDivElement>(null)
  const editor = useRef<EditorView | null>(null)
  const worker = useRef<Worker | null>(null)
  const timer = useRef(0)
  const pending = useRef('')
  const [generation, reset] = useState(0)
  const [phase, status] = useState<'starting'|'ready'|'running'|'stopped'>('starting')
  const [result, show] = useState<Result | null>(null)
  const [error, fail] = useState('')
  const [indexes, setIndexes] = useState(primary)
  const [history, save] = useState<Entry[]>([])
  const [confirm, ask] = useState(false)
  const [last, setLast] = useState('')
  const [version, refresh] = useState(0)

  useEffect(() => {
    const view = new EditorView({
      parent: host.current!,
      state: EditorState.create({
        doc: examples['Customer orders'],
        extensions: [basicSetup, oneDark, sql({dialect: PostgreSQL, schema}),
          EditorView.lineWrapping, EditorView.contentAttributes.of({'aria-label':'SQL editor'})],
      }),
    })
    editor.current = view
    return () => { view.destroy(); editor.current = null }
  }, [])

  function stop(message:string) {
    window.clearTimeout(timer.current)
    worker.current?.terminate()
    worker.current = null
    status('stopped'); fail(message); setIndexes([]); show(null)
  }

  useEffect(() => {
    status('starting'); show(null); fail(''); setIndexes(primary)
    const db = new Worker(new URL('./playground.worker.ts', import.meta.url), {type:'module'})
    worker.current = db
    timer.current = window.setTimeout(() => stop('Database startup timed out. Retry when the connection is stable.'), 60000)
    db.onerror = () => { if (worker.current === db) stop('Local database stopped. Restart to reload the sample data.') }
    db.onmessage = ({data}) => {
      if (worker.current !== db) return
      window.clearTimeout(timer.current)
      if (data.ready) { status('ready'); return }
      if (data.error && !pending.current) { stop(data.error); return }
      status('ready')
      if (data.error) fail(data.error)
      else {
        const statement = pending.current
        setLast(statement)
        show(data); refresh(n=>n+1)
        if (data.indexes) setIndexes(data.indexes)
        save(entries => [{sql:statement,label:data.message}, ...entries].slice(0,20))
      }
      pending.current = ''
    }
    return () => { window.clearTimeout(timer.current); db.terminate(); worker.current = null; pending.current = '' }
  }, [generation])

  function insert(text:string) {
    const view = editor.current!
    view.dispatch({changes:{from:0,to:view.state.doc.length,insert:text}})
    view.focus()
  }
  function run(analyze:boolean) {
    if (phase !== 'ready' || !worker.current) return
    const statement = editor.current!.state.doc.toString().trim()
    if (!statement || statement.length > 8000) {fail('Enter 1–8,000 characters.');return}
    pending.current = statement
    status('running'); show(null); fail(''); ask(false)
    timer.current = window.setTimeout(() => stop('Eight-second limit reached. Restart for a fresh database.'), 8000)
    worker.current.postMessage({sql:statement,analyze})
  }

  return <section className="playground">
    <div className="section-kicker">SQL PLAYGROUND · PGLITE / WEBASSEMBLY</div>
    <h2>Experiment in your browser</h2>
    <p>One SELECT, CREATE INDEX or DROP INDEX at a time. Local timings depend on your device. Refreshing this page clears the database and SQL history.</p>
    <div className="studio-grid">
      <aside className="lab">
        <h3>Local schema</h3>
        {Object.entries(schema).map(([name,columns]) => <div key={name} className="schema-list">
          <strong>{name}</strong><small>{name === 'orders' ? '20,000' : '1,000'} rows</small>
          <code>{columns.join(' · ')}</code>
        </div>)}
        <h4>Indexes</h4>
        {indexes.map(i=><code key={i} className="local-index">{i}</code>)}
        <details className="sql-history"><summary>SQL history ({history.length})</summary>
          {history.map((h,i)=><button key={i} onClick={()=>insert(h.sql)}>{h.label}<small>{h.sql.slice(0,70)}</small></button>)}
          {history.length > 0 && <button onClick={()=>save([])}>Clear SQL history</button>}
        </details>
      </aside>
      <div className="lab editor-panel">
        <div className="lab-actions">{Object.entries(examples).map(([name,text])=>
          <button key={name} onClick={()=>insert(text)}>{name}</button>)}</div>
        <div ref={host} className="sql-editor" />
        <small>Ctrl + Space for suggestions · Up to 50 preview rows · Analyze runs the full SELECT</small>
        <div className="lab-actions">
          <button className="action" disabled={phase !== 'ready'} onClick={()=>run(false)}>Run SQL</button>
          <button disabled={phase !== 'ready'} onClick={()=>run(true)}>Analyze plan</button>
          {phase === 'running' ? <button onClick={()=>stop('Stopped. Restart to reload the local database.')}>Stop and discard database</button> :
            phase === 'stopped' ? <button onClick={()=>reset(n=>n+1)}>Restart database</button> :
            confirm ? <><button onClick={()=>{ask(false);reset(n=>n+1)}}>Confirm reset</button><button onClick={()=>ask(false)}>Cancel</button></> :
            <button disabled={phase === 'starting'} onClick={()=>ask(true)}>Reset database</button>}
        </div>
        <div role="status">{phase === 'starting' ? 'Loading local PostgreSQL…' : phase === 'running' ? 'Running locally…' :
          phase === 'ready' ? 'Local database ready' : 'Database stopped'}</div>
        {error && <p role="alert">{error}</p>}
        {result && <div className="local-result">
          <h3>{result.message} · {result.ms.toFixed(3)} ms</h3>
          <details><summary>Executed SQL</summary><code className="lab-sql">{last}</code></details>
          {result.tree && <PlanExplorer key={version} root={result.tree} label="Local" />}
          {result.fields && <div className="lab-scroll"><table><thead><tr>{result.fields.map((f,i)=><th key={i}>{f}</th>)}</tr></thead>
            <tbody>{result.rows?.map((r,i)=><tr key={i}>{r.map((v,j)=><td key={j}>{v}</td>)}</tr>)}</tbody></table></div>}
        </div>}
      </div>
    </div>
  </section>
}
