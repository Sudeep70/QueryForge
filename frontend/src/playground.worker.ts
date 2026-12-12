import { PGlite } from '@electric-sql/pglite'
import type { PlanNode } from './types'

const database = new PGlite()
const ready = database.exec(`
  CREATE TABLE customers (id integer PRIMARY KEY, name text, city text);
  INSERT INTO customers SELECT i, 'Customer ' || i,
    (ARRAY['Bengaluru','Chennai','Pune','Mumbai'])[1 + i%4] FROM generate_series(1,1000) AS i;
  CREATE TABLE orders (id integer PRIMARY KEY, customer_id integer REFERENCES customers,
    status text, total_amount numeric(10,2), created_at date);
  INSERT INTO orders SELECT i, 1 + (i-1)%1000,
    CASE WHEN i%37=0 THEN 'REVIEW' ELSE 'PAID' END, (i*17%50000)/100.0,
    DATE '2025-01-01' + i%365 FROM generate_series(1,20000) AS i;
  ANALYZE customers;
  ANALYZE orders;
  SET work_mem = '4MB';
  SET statement_timeout = '5s';
`)

type RawNode = Record<string, unknown> & { Plans?: RawNode[] }
function plan(n: RawNode): PlanNode {
  return {
    nodeType: String(n['Node Type']), relationName: n['Relation Name'] as string ?? null,
    indexName: n['Index Name'] as string ?? null, actualRows: Number(n['Actual Rows'] ?? 0),
    actualLoops: Number(n['Actual Loops'] ?? 0), estimatedRows: Number(n['Plan Rows'] ?? 0),
    rowsRemovedByFilter: Number(n['Rows Removed by Filter'] ?? 0),
    actualTotalTimeMs: Number(n['Actual Total Time'] ?? 0), children: (n.Plans ?? []).map(plan),
  }
}

async function execute(input: string, analyze: boolean) {
  const sql = input.trim().replace(/;$/, '').trim()
  if (!sql || sql.length > 8000 || sql.includes(';')) throw Error('Enter one statement of up to 8,000 characters.')
  const started = performance.now()
  if (/^select\s/i.test(sql)) {
    return database.transaction(async tx => {
      await tx.exec('SET TRANSACTION READ ONLY')
      if (analyze) {
        const data = await tx.query<{ 'QUERY PLAN': { Plan: RawNode; 'Execution Time': number }[] }>(
          'EXPLAIN (ANALYZE, FORMAT JSON) ' + sql)
        const root = data.rows[0]['QUERY PLAN'][0]
        return {tree: plan(root.Plan), ms: root['Execution Time'], message: 'Local execution plan'}
      }
      const data = await tx.query<unknown[]>('SELECT * FROM (' + sql + '\n) AS preview LIMIT 51', [], {rowMode:'array'})
      const rows = data.rows.slice(0,50).map(row => row.map(value =>
        value == null ? 'NULL' : String(typeof value === 'object' ? JSON.stringify(value) : value).slice(0,500)))
      return {fields: data.fields.map(f => f.name), rows, ms: performance.now()-started,
        message: data.rows.length > 50 ? 'First 50 rows' : rows.length + ' rows'}
    })
  }
  if (analyze) throw Error('Choose a SELECT statement to see its plan.')
  if (!/^create\s+index\s+(?:if\s+not\s+exists\s+)?[a-z_]\w*\s+on\s+(?:orders|customers)\s*\(/i.test(sql) &&
      !/^drop\s+index\s+(?:if\s+exists\s+)?[a-z_]\w*$/i.test(sql)) {
    throw Error('Use SELECT, CREATE INDEX on orders or customers, or DROP INDEX. Run one statement at a time.')
  }
  await database.query(sql)
  const indexes = await database.query<{indexname:string}>(
    "SELECT indexname FROM pg_indexes WHERE schemaname='public' ORDER BY indexname")
  return {message:'Local index statement completed', ms:performance.now()-started, indexes:indexes.rows.map(i=>i.indexname)}
}

function report(err: unknown) {
  self.postMessage({error: err instanceof Error ? err.message : 'Local database error'})
}
ready.then(() => self.postMessage({ready:true})).catch(report)
self.onmessage = async ({data}) => {
  try { await ready; self.postMessage(await execute(data.sql, data.analyze)) }
  catch (error) { report(error) }
}
